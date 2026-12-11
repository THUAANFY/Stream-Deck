using System;
using System.IO;
using System.Threading;
using System.Threading.Tasks;
using Windows.Foundation;
using Windows.Media.Control;

namespace UsbDeck.VolumeHelper
{
    internal sealed class MediaState
    {
        public bool hasSession { get; set; }
        public string title { get; set; }
        public string artist { get; set; }
        public string source { get; set; }
        public string playback { get; set; }
        public string error { get; set; }
    }

    internal sealed class MediaWatcher : IDisposable
    {
        private readonly object gate = new object();
        private readonly AutoResetEvent changed = new AutoResetEvent(false);
        private readonly Action<MediaState> publish;
        private readonly Thread worker;
        private GlobalSystemMediaTransportControlsSessionManager manager;
        private GlobalSystemMediaTransportControlsSession session;
        private volatile bool watching;
        private volatile bool disposed;

        public MediaWatcher(Action<MediaState> publish)
        {
            this.publish = publish;
            worker = new Thread(WatchLoop) { IsBackground = true };
            worker.SetApartmentState(ApartmentState.MTA);
            worker.Start();
        }

        public void Watch(bool enabled) { watching = enabled; changed.Set(); }
        private void ManagerChanged(GlobalSystemMediaTransportControlsSessionManager sender, CurrentSessionChangedEventArgs args) { changed.Set(); }
        private void SessionsChanged(GlobalSystemMediaTransportControlsSessionManager sender, SessionsChangedEventArgs args) { changed.Set(); }
        private void PropertiesChanged(GlobalSystemMediaTransportControlsSession sender, MediaPropertiesChangedEventArgs args) { changed.Set(); }
        private void PlaybackChanged(GlobalSystemMediaTransportControlsSession sender, PlaybackInfoChangedEventArgs args) { changed.Set(); }

        private void Attach(GlobalSystemMediaTransportControlsSession next)
        {
            if (Object.ReferenceEquals(session, next)) return;
            if (session != null)
            {
                session.MediaPropertiesChanged -= PropertiesChanged;
                session.PlaybackInfoChanged -= PlaybackChanged;
            }
            session = next;
            if (session != null)
            {
                session.MediaPropertiesChanged += PropertiesChanged;
                session.PlaybackInfoChanged += PlaybackChanged;
            }
        }

        public MediaState Read()
        {
            lock (gate)
            {
                try
                {
                    if (manager == null)
                    {
                        manager = Await(GlobalSystemMediaTransportControlsSessionManager.RequestAsync());
                        manager.CurrentSessionChanged += ManagerChanged;
                        manager.SessionsChanged += SessionsChanged;
                    }
                    var current = manager.GetCurrentSession();
                    Attach(current);
                    if (current == null) return Empty(null);
                    var properties = Await(current.TryGetMediaPropertiesAsync());
                    var playback = current.GetPlaybackInfo().PlaybackStatus;
                    // A session switch while reading metadata schedules a fresh snapshot.
                    if (!Object.ReferenceEquals(current, manager.GetCurrentSession())) changed.Set();
                    string status = playback == GlobalSystemMediaTransportControlsSessionPlaybackStatus.Playing ? "playing"
                        : playback == GlobalSystemMediaTransportControlsSessionPlaybackStatus.Paused ? "paused"
                        : playback == GlobalSystemMediaTransportControlsSessionPlaybackStatus.Stopped || playback == GlobalSystemMediaTransportControlsSessionPlaybackStatus.Closed ? "stopped" : "unknown";
                    return new MediaState {
                        hasSession = true, title = Clean(properties.Title, 512),
                        artist = Clean(String.IsNullOrWhiteSpace(properties.Artist) ? properties.AlbumArtist : properties.Artist, 256),
                        source = SourceName(current.SourceAppUserModelId), playback = status
                    };
                }
                catch
                {
                    Detach();
                    return Empty("Không đọc được phiên media Windows.");
                }
            }
        }

        private void WatchLoop()
        {
            try
            {
                while (!disposed)
                {
                    // Events drive normal updates; retry an unavailable WinRT service every 5s.
                    changed.WaitOne(manager == null && watching ? 5000 : Timeout.Infinite);
                    if (disposed) break;
                    if (watching) publish(Read());
                }
            }
            finally { lock (gate) { Detach(); } }
        }

        private void Detach()
        {
            try { Attach(null); } catch { session = null; }
            if (manager != null)
            {
                try { manager.CurrentSessionChanged -= ManagerChanged; manager.SessionsChanged -= SessionsChanged; } catch { }
                manager = null;
            }
        }

        private static T Await<T>(IAsyncOperation<T> operation)
        {
            // WinRT projections shipped with Windows/.NET Framework; no Windows SDK or login required.
            var completion = new TaskCompletionSource<T>();
            operation.Completed = (result, status) => {
                try { completion.TrySetResult(result.GetResults()); }
                catch (Exception error) { completion.TrySetException(error); }
            };
            if (!completion.Task.Wait(5000)) { operation.Cancel(); throw new TimeoutException(); }
            return completion.Task.Result;
        }

        private static MediaState Empty(string error)
        {
            return new MediaState { hasSession = false, title = "", artist = "", source = "", playback = "unknown", error = error };
        }

        private static string Clean(string value, int limit)
        {
            if (value == null) return "";
            value = value.Replace('\r', ' ').Replace('\n', ' ').Replace('\0', ' ').Trim();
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

        public void Dispose() { disposed = true; watching = false; changed.Set(); }
    }
}
