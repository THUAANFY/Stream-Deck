using System;
using System.Collections.Generic;
using System.Threading;
using System.Threading.Tasks;
using Windows.Foundation;
using Windows.Media.Control;

namespace UsbDeck.VolumeHelper
{
    internal sealed class WindowsMediaPlatform : IMediaPlatform
    {
        private GlobalSystemMediaTransportControlsSessionManager manager;
        private readonly object gate = new object();
        private bool disposed;
        public event Action Changed;
        public async Task Initialize()
        {
            var result = await Complete(GlobalSystemMediaTransportControlsSessionManager.RequestAsync()).ConfigureAwait(false);
            lock (gate)
            {
                if (disposed) return;
                manager = result;
                manager.CurrentSessionChanged += CurrentChanged; manager.SessionsChanged += SessionsChanged;
            }
        }
        private void CurrentChanged(GlobalSystemMediaTransportControlsSessionManager sender, CurrentSessionChangedEventArgs args) { var notify = Changed; if (notify != null) notify(); }
        private void SessionsChanged(GlobalSystemMediaTransportControlsSessionManager sender, SessionsChangedEventArgs args) { var notify = Changed; if (notify != null) notify(); }
        public IMediaSession Current() { var current = manager.GetCurrentSession(); return current == null ? null : new Session(current); }
        public IList<IMediaSession> Sessions()
        {
            var result = new List<IMediaSession>();
            foreach (var session in manager.GetSessions()) result.Add(new Session(session));
            return result;
        }
        // Keep each operation alive until completion, including a slow initial RequestAsync.
        private static Task<T> Complete<T>(IAsyncOperation<T> operation, int timeoutMs = 0)
        {
            var completion = new TaskCompletionSource<T>();
            Timer deadline = null;
            if (timeoutMs > 0) deadline = new Timer(_ => {
                if (!completion.TrySetException(new TimeoutException())) return;
                try { operation.Cancel(); } catch { }
                try { operation.Close(); } catch { }
            }, null, timeoutMs, Timeout.Infinite);
            operation.Completed = (result, status) => {
                try { completion.TrySetResult(result.GetResults()); }
                catch (Exception error) { completion.TrySetException(error); }
                finally { if (deadline != null) deadline.Dispose(); try { result.Close(); } catch { } }
            };
            return completion.Task;
        }
        private sealed class Session : IMediaSession
        {
            private readonly GlobalSystemMediaTransportControlsSession value;
            private bool listening;
            public Session(GlobalSystemMediaTransportControlsSession value) { this.value = value; }
            public object Identity { get { return value; } }
            public string Source { get { return value.SourceAppUserModelId; } }
            public event Action MetadataChanged;
            public event Action PlaybackChanged;
            public MediaPlayback Playback()
            {
                var info = value.GetPlaybackInfo(); var state = info.PlaybackStatus;
                return new MediaPlayback {
                    Status = state == GlobalSystemMediaTransportControlsSessionPlaybackStatus.Playing ? "playing"
                        : state == GlobalSystemMediaTransportControlsSessionPlaybackStatus.Paused ? "paused"
                        : state == GlobalSystemMediaTransportControlsSessionPlaybackStatus.Closed ? "closed"
                        : state == GlobalSystemMediaTransportControlsSessionPlaybackStatus.Stopped ? "stopped" : "unknown",
                    Play = info.Controls.IsPlayEnabled, Pause = info.Controls.IsPauseEnabled,
                    Previous = info.Controls.IsPreviousEnabled, Next = info.Controls.IsNextEnabled
                };
            }
            public async Task<MediaMetadata> Metadata()
            {
                var metadata = await Complete(value.TryGetMediaPropertiesAsync(), 4000).ConfigureAwait(false);
                return new MediaMetadata { Title = metadata.Title,
                    Artist = String.IsNullOrWhiteSpace(metadata.Artist) ? metadata.AlbumArtist : metadata.Artist };
            }
            public Task<bool> Control(string action)
            { return Complete(action == "play" ? value.TryPlayAsync() : action == "pause" ? value.TryPauseAsync()
                : action == "previous" ? value.TrySkipPreviousAsync() : value.TrySkipNextAsync(), 4000); }
            private void Properties(GlobalSystemMediaTransportControlsSession sender, MediaPropertiesChangedEventArgs args) { var notify = MetadataChanged; if (notify != null) notify(); }
            private void PlaybackInfo(GlobalSystemMediaTransportControlsSession sender, PlaybackInfoChangedEventArgs args) { var notify = PlaybackChanged; if (notify != null) notify(); }
            public void Listen(bool enabled)
            {
                if (enabled == listening) return;
                listening = enabled;
                if (enabled) { value.MediaPropertiesChanged += Properties; value.PlaybackInfoChanged += PlaybackInfo; }
                else { value.MediaPropertiesChanged -= Properties; value.PlaybackInfoChanged -= PlaybackInfo; }
            }
        }
        public void Dispose()
        {
            lock (gate)
            {
                disposed = true;
                if (manager == null) return;
                manager.CurrentSessionChanged -= CurrentChanged; manager.SessionsChanged -= SessionsChanged;
                manager = null;
            }
        }
    }
}
