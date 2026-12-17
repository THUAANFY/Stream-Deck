using System;
using System.Collections.Generic;
using System.Threading;
using System.Threading.Tasks;
using UsbDeck.VolumeHelper;

namespace UsbDeck.VolumeHelper
{
    // Compile only the coordinator against a deterministic backend, without WinRT hardware.
    internal sealed class WindowsMediaPlatform : FakePlatform { }
    internal class FakePlatform : IMediaPlatform
    {
        public int Starts;
        public bool Disposed;
        public TaskCompletionSource<bool> Init = new TaskCompletionSource<bool>();
        public IMediaSession Selected;
        public IList<IMediaSession> Items = new List<IMediaSession>();
        public event Action Changed;
        public Task Initialize() { Starts++; return Init.Task; }
        public IMediaSession Current() { return Selected; }
        public IList<IMediaSession> Sessions() { return Items; }
        public void Notify() { if (Changed != null) Changed(); }
        public void Dispose() { Disposed = true; }
    }
    internal sealed class FakeSession : IMediaSession
    {
        public object Identity { get { return this; } }
        public string Source { get; set; }
        public MediaPlayback Info = new MediaPlayback { Status = "paused", Play = true, Pause = true, Previous = true };
        public TaskCompletionSource<MediaMetadata> Data = new TaskCompletionSource<MediaMetadata>();
        public int Calls, Listeners, MetadataCalls;
        public event Action MetadataChanged;
        public event Action PlaybackChanged;
        public MediaPlayback Playback() { return Info; }
        public Task<MediaMetadata> Metadata() { MetadataCalls++; return Data.Task; }
        public Task<bool> Control(string action) { Calls++; Info.Status = action == "play" ? "playing" : action == "pause" ? "paused" : Info.Status; NotifyPlayback(); return Task.FromResult(true); }
        public void Listen(bool enabled) { Listeners += enabled ? 1 : -1; }
        public void NotifyMetadata() { if (MetadataChanged != null) MetadataChanged(); }
        public void NotifyPlayback() { if (PlaybackChanged != null) PlaybackChanged(); }
    }
}
class MediaWatcherTests
{
    static void Check(bool ok, string reason) { if (!ok) throw new Exception(reason); }
    static void Wait(Func<bool> condition, string reason, int ms = 2500)
    {
        var limit = DateTime.UtcNow.AddMilliseconds(ms);
        while (!condition() && DateTime.UtcNow < limit) Thread.Sleep(10);
        Check(condition(), reason);
    }
    static void Main()
    {
        var backend = new FakePlatform();
        var a = new FakeSession { Source = "Chrome.exe" };
        var b = new FakeSession { Source = "Spotify.exe" };
        b.Info.Status = "playing";
        backend.Selected = a; backend.Items = new List<IMediaSession> { a, b };
        var watcher = new MediaWatcher(backend, _ => { }); watcher.Watch(true);
        try
        {
            Wait(() => backend.Starts == 1, "single init started");
            for (int i = 0; i < 20; i++) Check(watcher.Read().status == "loading", "initial loading is not empty");
            // Slow broker: preserve exactly one pending initialization through the timeout.
            Wait(() => watcher.Read().status == "error", "init timeout visible", 7000);
            Check(backend.Starts == 1, "timeout must not recreate manager");
            backend.Init.SetResult(true);
            Wait(() => watcher.Read().source == "Spotify", "playing wins over paused Windows current");
            a.Info.Status = "playing"; backend.Notify();
            a.Data.SetResult(new MediaMetadata { Title = "Only title", Artist = "" });
            Wait(() => watcher.Read().title == "Only title", "Windows current wins among playing sessions");
            string token = watcher.Read().sessionId;
            b.Data.SetResult(new MediaMetadata { Title = "STALE", Artist = "Old app" });
            Thread.Sleep(100);
            Check(watcher.Read().title == "Only title", "late old metadata ignored");
            Check(b.Listeners == 0 && a.Listeners == 1, "listeners follow selected session");
            int idleReads = a.MetadataCalls;
            Wait(() => a.MetadataCalls > idleReads, "metadata fallback covers a missing provider event", 2600);
            Check(a.MetadataCalls <= idleReads + 2, "idle playback polling must not flood metadata reads");
            var oldImage = new TaskCompletionSource<string>();
            int oldImageStarted = 0;
            a.Data = new TaskCompletionSource<MediaMetadata>(); a.NotifyMetadata();
            a.Data.SetResult(new MediaMetadata { Title = "Artwork A", Artist = "", ReadThumbnail = () => {
                Interlocked.Increment(ref oldImageStarted); return oldImage.Task;
            } });
            Wait(() => watcher.Read().title == "Artwork A" && oldImageStarted == 1, "title does not wait for artwork", 500);
            Check(watcher.Read().thumbnail == null, "no placeholder artwork");
            var newestImage = new TaskCompletionSource<string>();
            a.Data = new TaskCompletionSource<MediaMetadata>(); a.NotifyMetadata();
            a.Data.SetResult(new MediaMetadata { Title = "Artwork B", Artist = "", ReadThumbnail = () => newestImage.Task });
            Wait(() => watcher.Read().title == "Artwork B", "new title overtakes pending old artwork", 500);
            newestImage.SetResult("new artwork");
            Wait(() => watcher.Read().thumbnail == "new artwork", "new artwork delivered independently", 500);
            oldImage.SetResult("obsolete artwork"); Thread.Sleep(100);
            Check(watcher.Read().thumbnail == "new artwork", "late artwork cannot replace current content");
            a.Data = new TaskCompletionSource<MediaMetadata>(); a.NotifyMetadata();
            a.Data.SetResult(new MediaMetadata { Title = "No image", Artist = "" });
            Wait(() => watcher.Read().title == "No image", "metadata without image delivered", 500);
            Check(watcher.Read().thumbnail == null, "old artwork removed when next item has none");
            a.Data = new TaskCompletionSource<MediaMetadata>(); a.NotifyMetadata();
            a.Data.SetResult(new MediaMetadata { Title = "Broken image", Artist = "", ReadThumbnail = () => {
                throw new Exception("image error");
            } });
            Wait(() => watcher.Read().title == "Broken image", "image failure cannot block title", 500);
            Thread.Sleep(100);
            Check(watcher.Read().status == "ready" && watcher.Read().error == null && watcher.Read().canPause,
                "optional artwork errors preserve ready state and playback controls");
            var oldRead = new TaskCompletionSource<MediaMetadata>();
            int reads = a.MetadataCalls;
            a.Data = oldRead; a.NotifyMetadata();
            Wait(() => a.MetadataCalls > reads, "old metadata read has started");
            a.Info.Status = "paused"; b.Info.Status = "paused"; a.NotifyPlayback();
            Wait(() => watcher.Read().playback == "paused", "playback event must not wait for slow metadata", 500);
            a.Data = new TaskCompletionSource<MediaMetadata>(); a.NotifyMetadata();
            a.Data.SetResult(new MediaMetadata { Title = "Newest title", Artist = "" });
            Wait(() => watcher.Read().title == "Newest title", "new content must overtake an older pending read", 500);
            oldRead.SetResult(new MediaMetadata { Title = "Late old title", Artist = "" });
            Thread.Sleep(100);
            Check(watcher.Read().title == "Newest title", "late same-session metadata cannot roll back title");
            a.Info.Status = "paused"; b.Info.Status = "paused"; a.NotifyPlayback();
            Wait(() => watcher.Read().playback == "paused", "external pause updates");
            Check(watcher.Read().sessionId == token, "token survives pause");
            a.Data = new TaskCompletionSource<MediaMetadata>(); a.NotifyMetadata();
            a.Data.SetException(new Exception("metadata failed"));
            Wait(() => watcher.Read().status == "error", "metadata failure explicit");
            Check(watcher.Read().hasSession && watcher.Read().canPlay && watcher.Read().playback == "paused", "metadata error preserves controls/playback");
            var controlled = watcher.Execute(token, "play");
            Check(controlled.playback == "playing" && a.Calls == 1, "control acts on displayed session despite metadata error");
            try { watcher.Execute(token, "next"); throw new Exception("unsupported accepted"); }
            catch (InvalidOperationException) { }
            Check(a.Calls == 1, "unsupported next never reaches provider");
            a.Data = new TaskCompletionSource<MediaMetadata>(); a.NotifyMetadata();
            a.Data.SetResult(new MediaMetadata { Title = "", Artist = "Artist" });
            Wait(() => watcher.Read().status == "missing_metadata", "missing title separate from empty");
            Check(watcher.Read().hasSession && watcher.Read().canPause, "missing title keeps controls");
            backend.Items = new List<IMediaSession>(); backend.Selected = null; backend.Notify();
            Wait(() => watcher.Read().status == "empty", "confirmed no session");
            try { watcher.Execute(token, "pause"); throw new Exception("stale accepted"); }
            catch (InvalidOperationException) { }
            Check(a.Calls == 1, "stale token never controls another app");
        }
        finally { watcher.Dispose(); }
        Check(backend.Disposed && a.Listeners == 0 && b.Listeners == 0, "dispose cleans all listeners");
        Console.WriteLine("PASS: initialization, selection, stale metadata, capabilities, controls, errors, disposal");
    }
}
