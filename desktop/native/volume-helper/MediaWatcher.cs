using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.IO;
using System.Threading;
using System.Threading.Tasks;

namespace UsbDeck.VolumeHelper
{
    internal sealed class MediaState
    {
        public string status { get; set; }
        public bool hasSession { get; set; }
        public string title { get; set; }
        public string artist { get; set; }
        public string source { get; set; }
        public string playback { get; set; }
        public string error { get; set; }
        public string sessionId { get; set; }
        public string thumbnail { get; set; }
        public bool canPlay { get; set; }
        public bool canPause { get; set; }
        public bool canPrevious { get; set; }
        public bool canNext { get; set; }
        public long sequence { get; set; }
        public MediaState Copy() { return (MediaState)MemberwiseClone(); }
    }
    internal sealed class MediaPlayback { public string Status; public bool Play, Pause, Previous, Next; }
    internal sealed class MediaMetadata { public string Title, Artist; public Func<Task<string>> ReadThumbnail; }
    internal interface IMediaSession
    {
        object Identity { get; }
        string Source { get; }
        MediaPlayback Playback();
        Task<MediaMetadata> Metadata();
        Task<bool> Control(string action);
        event Action MetadataChanged;
        event Action PlaybackChanged;
        void Listen(bool enabled);
    }
    internal interface IMediaPlatform : IDisposable
    {
        Task Initialize();
        IMediaSession Current();
        IList<IMediaSession> Sessions();
        event Action Changed;
    }

    // One MTA worker owns sessions. WinRT awaits never block its queue or the JSON reader.
    internal sealed class MediaWatcher : IDisposable
    {
        private readonly IMediaPlatform platform;
        private readonly Action<MediaState> publish;
        private readonly BlockingCollection<Action> work = new BlockingCollection<Action>();
        private readonly Thread worker;
        private readonly Timer tick;
        private volatile MediaState snapshot = Empty("loading");
        private volatile bool disposed;
        private bool watching, initialized, initializing, metadataPending, metadataDirty;
        private int metadataInFlight;
        private DateTime initStarted, retryAt, metadataStarted;
        private DateTime nextMetadataPoll;
        private IMediaSession session;
        private long generation, metadataVersion;
        private int sessionCount = -1;
        private readonly Dictionary<string, long> controls = new Dictionary<string, long>();
        private long nextControl;
        private long thumbnailVersion;
        private int thumbnailsInFlight;
        private bool thumbnailDirty = true;
        private Action pendingThumbnail;

        public MediaWatcher(Action<MediaState> publish) : this(new WindowsMediaPlatform(), publish) { }
        internal MediaWatcher(IMediaPlatform platform, Action<MediaState> publish)
        {
            this.platform = platform; this.publish = publish;
            platform.Changed += SessionsChanged;
            worker = new Thread(Loop) { IsBackground = true, Name = "USB Deck Media" };
            worker.SetApartmentState(ApartmentState.MTA); worker.Start();
            tick = new Timer(_ => Post(Pulse), null, 250, 250);
            Post(Initialize);
        }
        private static void Log(string stage, string detail) { Console.Error.WriteLine("[media " + stage + "] " + detail); }
        internal static void Trace(string detail) {
            if (Environment.GetEnvironmentVariable("USB_DECK_MEDIA_TRACE") == "1")
                Console.Error.WriteLine("[media timing] " + DateTime.UtcNow.ToString("O") + " " + detail);
        }
        private void Post(Action action) { if (!disposed) { try { work.Add(action); } catch (InvalidOperationException) { } } }
        private void Loop()
        {
            try
            {
                foreach (var action in work.GetConsumingEnumerable())
                {
                    if (disposed) break;
                    try { action(); } catch (Exception error) { Report("state", error); }
                }
            }
            finally { Detach(); platform.Changed -= SessionsChanged; platform.Dispose(); }
        }
        private void Store(MediaState state)
        {
            if (disposed) return;
            var previous = snapshot;
            if (previous.status == state.status && previous.hasSession == state.hasSession &&
                previous.sessionId == state.sessionId && previous.title == state.title && previous.artist == state.artist &&
                previous.source == state.source && previous.playback == state.playback && previous.error == state.error &&
                previous.thumbnail == state.thumbnail &&
                previous.canPlay == state.canPlay && previous.canPause == state.canPause &&
                previous.canPrevious == state.canPrevious && previous.canNext == state.canNext) return;
            state.sequence = previous.sequence + 1;
            if (snapshot.playback != state.playback || snapshot.title != state.title || snapshot.sessionId != state.sessionId)
                Trace("publish playback=" + state.playback + " titleLength=" + state.title.Length + " session=" + state.sessionId);
            snapshot = state;
            if (watching) publish(state.Copy());
        }
        private void Report(string stage, Exception error)
        {
            var actual = error.GetBaseException();
            Log(stage, actual.GetType().Name + " 0x" + actual.HResult.ToString("X8"));
            var state = snapshot.Copy(); state.status = "error";
            if (stage != "metadata") state.canPlay = state.canPause = state.canPrevious = state.canNext = false;
            state.error = actual is TimeoutException ? "Media Windows không phản hồi (" + stage + ")."
                : "Lỗi đọc media Windows (" + stage + ").";
            Store(state);
        }
        private void Initialize()
        {
            if (initialized || initializing) return;
            initializing = true; initStarted = DateTime.UtcNow;
            Store(Empty("loading")); Log("init", "RequestAsync started");
            Task task;
            try { task = platform.Initialize(); }
            catch (Exception error) { initializing = false; retryAt = DateTime.UtcNow.AddSeconds(5); Report("init", error); return; }
            task.ContinueWith(done => Post(() => {
                initializing = false;
                if (done.IsFaulted || done.IsCanceled)
                {
                    retryAt = DateTime.UtcNow.AddSeconds(5);
                    Report("init", done.Exception == null ? (Exception)new OperationCanceledException() : done.Exception); return;
                }
                initialized = true; Log("init", "ready"); Refresh(true);
            }));
        }
        private void Pulse()
        {
            if (initializing && DateTime.UtcNow - initStarted > TimeSpan.FromSeconds(5) && snapshot.status != "error")
                Report("init", new TimeoutException()); // Keep the single pending request alive for broker recovery.
            if (!initialized && !initializing && DateTime.UtcNow >= retryAt) Initialize();
            if (!initialized || !watching) return;
            if (metadataPending && DateTime.UtcNow - metadataStarted > TimeSpan.FromSeconds(4))
            {
                metadataPending = false; ++metadataVersion; retryAt = DateTime.UtcNow.AddSeconds(5);
                Report("metadata", new TimeoutException());
            }
            // Events update immediately. A slow fallback covers publishers that omit metadata
            // events without asking the broker to read properties on every 250ms playback tick.
            bool metadata = snapshot.status == "error" ? !metadataPending && DateTime.UtcNow >= retryAt
                : DateTime.UtcNow >= nextMetadataPoll;
            if (metadata) nextMetadataPoll = DateTime.UtcNow.AddSeconds(2);
            Refresh(metadata);
        }
        private void SessionsChanged() { Post(() => Refresh(true)); }
        private void PlaybackChanged() { Post(() => Refresh(false)); }
        private void MetadataChanged() { Post(() => {
            // A new content event supersedes the old read immediately, without waiting for it.
            ++thumbnailVersion; thumbnailDirty = true; pendingThumbnail = null;
            ++metadataVersion; metadataPending = false; metadataDirty = true; Refresh(true);
        }); }
        private static bool Same(IMediaSession a, IMediaSession b) { return a == null ? b == null : b != null && Object.Equals(a.Identity, b.Identity); }
        private IMediaSession Select()
        {
            var current = platform.Current(); var sessions = platform.Sessions();
            if (sessionCount != sessions.Count) { sessionCount = sessions.Count; Log("sessions", "count=" + sessionCount); }
            return ChooseSession(current, sessions);
        }
        internal static IMediaSession ChooseSession(IMediaSession current, IList<IMediaSession> sessions)
        {
            IMediaSession playing = null, fallback = null;
            int readable = 0;
            Exception unreadable = null;
            foreach (var candidate in sessions)
            {
                try
                {
                    var playback = candidate.Playback();
                    ++readable;
                    if (playback.Status == "playing")
                    {
                        if (Same(candidate, current)) return candidate;
                        if (playing == null) playing = candidate;
                    }
                    if (fallback == null && playback.Status != "closed") fallback = candidate;
                }
                catch (Exception error) { unreadable = error; Log("candidate", error.GetType().Name); }
            }
            if (playing != null) return playing;
            if (current != null)
            {
                try { if (current.Playback().Status != "closed") return current; }
                catch (Exception error) { Log("current", error.GetType().Name); }
            }
            if (sessions.Count > 0 && readable == 0) throw new InvalidOperationException("Không đọc được trạng thái các phiên media.", unreadable);
            return fallback;
        }
        private void Detach()
        {
            ++generation; ++metadataVersion; metadataPending = false; metadataDirty = false;
            ++thumbnailVersion; thumbnailDirty = true; pendingThumbnail = null;
            if (session == null) return;
            session.MetadataChanged -= MetadataChanged; session.PlaybackChanged -= PlaybackChanged;
            try { session.Listen(false); } catch (Exception error) { Log("detach", error.GetType().Name); }
            session = null;
        }
        private void Refresh(bool metadata)
        {
            if (!initialized) return;
            var next = Select();
            if (!Same(session, next))
            {
                Detach(); session = next;
                if (session == null) { Log("select", "no session"); Store(Empty("empty")); return; }
                session.MetadataChanged += MetadataChanged; session.PlaybackChanged += PlaybackChanged;
                session.Listen(true);
                var selected = Empty("loading"); selected.hasSession = true;
                selected.sessionId = Guid.NewGuid().ToString("N"); selected.source = SourceName(session.Source);
                Store(selected); Log("select", "source=" + selected.source + " token=" + selected.sessionId);
                metadata = true;
            }
            if (session == null) { if (snapshot.status != "empty") Store(Empty("empty")); return; }
            var playback = session.Playback(); var state = snapshot.Copy();
            state.playback = playback.Status == "closed" ? "stopped" : playback.Status;
            state.canPlay = playback.Play; state.canPause = playback.Pause;
            state.canPrevious = playback.Previous; state.canNext = playback.Next;
            Store(state);
            if (metadata) ReadMetadata();
        }
        private void ReadMetadata()
        {
            if (session == null) return;
            if (metadataPending) return; // A fallback snapshot must not invalidate a newer event read.
            if (metadataInFlight >= 2) { metadataDirty = true; return; }
            ++metadataInFlight;
            metadataPending = true; metadataDirty = false; metadataStarted = DateTime.UtcNow;
            nextMetadataPoll = metadataStarted.AddSeconds(2);
            long selected = generation, version = ++metadataVersion;
            Task<MediaMetadata> task;
            try { task = session.Metadata(); }
            catch (Exception error) { --metadataInFlight; metadataPending = false; retryAt = DateTime.UtcNow.AddSeconds(5); Report("metadata", error); return; }
            task.ContinueWith(done => Post(() => {
                --metadataInFlight;
                if (selected != generation || version != metadataVersion) {
                    if (metadataDirty) ReadMetadata();
                    return;
                }
                metadataPending = false;
                if (!Same(session, Select())) { Refresh(true); return; }
                if (metadataDirty) { ReadMetadata(); return; }
                if (done.IsFaulted || done.IsCanceled)
                {
                    retryAt = DateTime.UtcNow.AddSeconds(5);
                    Report("metadata", done.Exception == null ? (Exception)new OperationCanceledException() : done.Exception); return;
                }
                var previous = snapshot;
                var state = previous.Copy();
                state.title = Clean(done.Result.Title, 512); state.artist = Clean(done.Result.Artist, 256);
                state.status = state.title.Length == 0 ? "missing_metadata" : "ready"; state.error = null;
                if (previous.title != state.title || previous.artist != state.artist) {
                    ++thumbnailVersion; thumbnailDirty = true; pendingThumbnail = null; state.thumbnail = null;
                }
                Store(state);
                // Publish text/playback first. Artwork has a separate bounded asynchronous path.
                if (thumbnailDirty) {
                    thumbnailDirty = false;
                    ReadThumbnail(done.Result.ReadThumbnail, generation, thumbnailVersion);
                }
                if (previous.title != state.title || previous.artist != state.artist || previous.status != state.status)
                    Log("metadata", "status=" + state.status + " playback=" + state.playback + " titleLength=" + state.title.Length);
            }));
        }
        private void ReadThumbnail(Func<Task<string>> read, long selected, long version)
        {
            if (disposed || selected != generation || version != thumbnailVersion) return;
            if (read == null) return;
            if (thumbnailsInFlight >= 2) { pendingThumbnail = () => ReadThumbnail(read, selected, version); return; }
            ++thumbnailsInFlight;
            // Stream/decode work never runs on the coordinator or the JSON command reader.
            Task.Run(read).ContinueWith(done => Post(() => {
                --thumbnailsInFlight;
                if (selected == generation && version == thumbnailVersion) {
                    if (done.IsFaulted || done.IsCanceled) {
                        if (done.Exception != null) Log("thumbnail", done.Exception.GetBaseException().GetType().Name);
                    } else {
                        var state = snapshot.Copy(); state.thumbnail = done.Result; Store(state);
                    }
                } else if (done.IsFaulted) { var observed = done.Exception; }
                var next = pendingThumbnail; pendingThumbnail = null;
                if (next != null) next();
            }));
        }
        public void Watch(bool enabled) { Post(() => { watching = enabled; if (enabled) { publish(snapshot.Copy()); Refresh(true); } }); }
        public MediaState Read() { Post(() => Refresh(false)); return snapshot.Copy(); }
        public MediaState Execute(string expectedSessionId, string action)
        {
            var completion = new TaskCompletionSource<MediaState>();
            Post(() => {
                try
                {
                    Refresh(false);
                    var state = snapshot;
                    if (session == null || state.sessionId != expectedSessionId)
                        throw new InvalidOperationException("Phiên media đã đổi. Hãy thử lại.");
                    bool supported = action == "play" ? state.canPlay : action == "pause" ? state.canPause
                        : action == "previous" ? state.canPrevious : action == "next" && state.canNext;
                    if (!supported) throw new InvalidOperationException("Phiên media không hỗ trợ thao tác này.");
                    string key = action == "play" || action == "pause" ? "play_pause" : action;
                    if (controls.ContainsKey(key)) throw new InvalidOperationException("Thao tác media đang chờ Windows.");
                    long request = ++nextControl; controls[key] = request;
                    long selected = generation; Task<bool> task;
                    Trace("dispatch action=" + action + " session=" + expectedSessionId);
                    try { task = session.Control(action); } catch { controls.Remove(key); throw; }
                    task.ContinueWith(done => Post(() => {
                        long active;
                        if (controls.TryGetValue(key, out active) && active == request) controls.Remove(key);
                        try
                        {
                            Refresh(false);
                            if (selected != generation) throw new InvalidOperationException("Phiên media đã đổi. Hãy thử lại.");
                            if (done.IsFaulted) throw done.Exception.GetBaseException();
                            if (done.IsCanceled || !done.Result) throw new InvalidOperationException("Windows từ chối thao tác media.");
                            if (action == "previous" || action == "next") MetadataChanged();
                            completion.TrySetResult(snapshot.Copy()); Log("control", action + " accepted");
                        }
                        catch (Exception error) { completion.TrySetException(error); }
                    }));
                }
                catch (Exception error) { completion.TrySetException(error); }
            });
            // This wait only occupies the media command reader, never the state/event worker.
            try
            {
                if (!completion.Task.Wait(4500))
                {
                    Post(() => controls.Remove(action == "play" || action == "pause" ? "play_pause" : action));
                    throw new InvalidOperationException("Quá thời gian chờ media. Hãy thử lại.");
                }
                return completion.Task.GetAwaiter().GetResult();
            }
            catch (AggregateException error) { throw error.GetBaseException(); }
        }
        private static MediaState Empty(string status)
        { return new MediaState { status = status, title = "", artist = "", source = "", playback = "unknown" }; }
        private static string Clean(string value, int limit)
        {
            value = (value ?? "").Replace('\r', ' ').Replace('\n', ' ').Replace('\0', ' ').Trim();
            return value.Length <= limit ? value : value.Substring(0, limit);
        }
        private static string SourceName(string source)
        {
            string id = (source ?? "").ToLowerInvariant();
            if (id.Contains("chrome")) return "Google Chrome";
            if (id.Contains("msedge") || id.Contains("microsoftedge")) return "Microsoft Edge";
            if (id.Contains("firefox")) return "Firefox";
            if (id.Contains("spotify")) return "Spotify";
            if (id.Contains("vlc")) return "VLC";
            return Clean(Path.GetFileNameWithoutExtension((source ?? "").Split('!')[0]), 160);
        }
        public void Dispose()
        {
            if (disposed) return;
            disposed = true; tick.Dispose(); work.CompleteAdding(); worker.Join(1000);
        }
    }
}
