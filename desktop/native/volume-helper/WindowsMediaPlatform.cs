using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using Windows.Foundation;
using Windows.Media.Control;
using Windows.Storage.Streams;

namespace UsbDeck.VolumeHelper
{
    internal sealed class WindowsMediaPlatform : IMediaPlatform
    {
        private readonly object gate = new object();
        private GlobalSystemMediaTransportControlsSessionManager manager;
        private IAsyncOperation<GlobalSystemMediaTransportControlsSessionManager> pendingOperation;
        private Task<bool> refresh;
        private DateTime refreshStarted;
        private Exception failure;
        private List<Session> sessions = new List<Session>();
        private Session current;
        private DateTime lastNativeEvent;
        private int managerRequests;
        internal int ManagerRequests { get { return Volatile.Read(ref managerRequests); } }
        private bool disposed;
        private bool renewAfterControl;
        private long controlRefreshVersion;
        public event Action Changed;

        public async Task Initialize()
        {
            if (!await Reconcile(true).ConfigureAwait(false)) throw new InvalidOperationException("Không khởi tạo được media Windows.", failure);
        }
        private void Notify() { var notify = Changed; if (notify != null) notify(); }
        private void CurrentChanged(GlobalSystemMediaTransportControlsSessionManager sender, CurrentSessionChangedEventArgs args) { Reconcile(true); }
        private void SessionsChanged(GlobalSystemMediaTransportControlsSessionManager sender, SessionsChangedEventArgs args) { Reconcile(true); }
        private static bool BrokerDisconnected(Exception error)
        {
            uint code = unchecked((uint)error.GetBaseException().HResult);
            return code == 0x80010108u || code == 0x800706BAu || code == 0x800706BEu ||
                code == 0x800401FDu || code == 0x80010007u || code == 0x80010012u;
        }

        // Reuse the manager while polling. Some broker connections keep an old playback snapshot
        // even after a successful command; renew that connection once after dispatch, not per tick.
        private Task<bool> Reconcile(bool force)
        {
            lock (gate)
            {
                if (disposed) return Task.FromResult(false);
                if (refresh != null && !refresh.IsCompleted) return refresh;
                if (!force && !renewAfterControl && (DateTime.UtcNow - lastNativeEvent < TimeSpan.FromSeconds(1) ||
                    DateTime.UtcNow - refreshStarted < TimeSpan.FromMilliseconds(200))) return Task.FromResult(failure == null);
                if (renewAfterControl)
                {
                    renewAfterControl = false;
                    if (manager != null) {
                        try { manager.CurrentSessionChanged -= CurrentChanged; manager.SessionsChanged -= SessionsChanged; } catch { }
                        manager = null;
                    }
                    Console.Error.WriteLine("[media manager] renew after accepted control");
                }
                refreshStarted = DateTime.UtcNow;
                var completion = new TaskCompletionSource<bool>();
                refresh = completion.Task;
                Capture(completion);
                return completion.Task;
            }
        }
        private async void Capture(TaskCompletionSource<bool> completion)
        {
            IAsyncOperation<GlobalSystemMediaTransportControlsSessionManager> operation = null;
            try
            {
                GlobalSystemMediaTransportControlsSessionManager next;
                lock (gate) { next = manager; }
                if (next == null)
                {
                    var request = Interlocked.Increment(ref managerRequests);
                    Console.Error.WriteLine("[media manager] create request=" + request);
                    operation = GlobalSystemMediaTransportControlsSessionManager.RequestAsync();
                    lock (gate) { if (disposed) { operation.Cancel(); operation.Close(); completion.TrySetResult(false); return; } pendingOperation = operation; }
                    next = await Complete(operation).ConfigureAwait(false);
                }
                bool changed;
                lock (gate)
                {
                    if (disposed) { completion.TrySetResult(false); return; }
                    var previousCurrent = current;
                    var nativeSessions = next.GetSessions().ToList();
                    var nativeCurrent = next.GetCurrentSession();
                    var counts = nativeSessions.GroupBy(value => value.SourceAppUserModelId).ToDictionary(group => group.Key, group => group.Count());
                    var updated = new List<Session>();
                    foreach (var native in nativeSessions)
                    {
                        string source = native.SourceAppUserModelId;
                        // Match exact objects first. Rebind a unique raw application identity to
                        // fresh snapshots without changing the opaque UI token on every refresh.
                        var existing = sessions.FirstOrDefault(item => item.Active && Object.ReferenceEquals(item.Value, native));
                        if (existing == null && counts[source] == 1)
                        {
                            var matches = sessions.Where(item => item.Active && item.Source == source).ToList();
                            if (matches.Count == 1) existing = matches[0];
                        }
                        if (existing == null) existing = new Session(this, source, native);
                        else existing.Rebind(native);
                        updated.Add(existing);
                    }
                    foreach (var previous in sessions) if (!updated.Contains(previous)) previous.Invalidate();
                    current = updated.FirstOrDefault(item => Object.ReferenceEquals(item.Value, nativeCurrent));
                    if (current == null && nativeCurrent != null && counts.ContainsKey(nativeCurrent.SourceAppUserModelId) && counts[nativeCurrent.SourceAppUserModelId] == 1)
                        current = updated.FirstOrDefault(item => item.Source == nativeCurrent.SourceAppUserModelId);
                    changed = failure != null || manager == null || !Object.ReferenceEquals(previousCurrent, current) || !sessions.SequenceEqual(updated);
                    sessions = updated;
                    if (manager == null)
                    {
                        manager = next;
                        manager.CurrentSessionChanged += CurrentChanged; manager.SessionsChanged += SessionsChanged;
                    }
                    failure = null;
                }
                if (changed) Notify();
                completion.TrySetResult(true);
            }
            catch (Exception error)
            {
                lock (gate)
                {
                    if (!disposed)
                    {
                        failure = error.GetBaseException();
                        // A broken broker connection is the only reason to acquire a replacement.
                        if (manager != null && BrokerDisconnected(error))
                        {
                            try { manager.CurrentSessionChanged -= CurrentChanged; manager.SessionsChanged -= SessionsChanged; } catch { }
                            manager = null;
                        }
                    }
                }
                Console.Error.WriteLine("[media reconcile] " + error.GetBaseException().GetType().Name + " 0x" + error.GetBaseException().HResult.ToString("X8"));
                if (!disposed) Notify();
                completion.TrySetResult(false);
            }
            finally { lock (gate) { if (Object.ReferenceEquals(pendingOperation, operation)) pendingOperation = null; } }
        }
        public IMediaSession Current()
        {
            Reconcile(false);
            bool timedOut = false;
            lock (gate)
            {
                if (refresh != null && !refresh.IsCompleted && DateTime.UtcNow - refreshStarted > TimeSpan.FromSeconds(3) && failure == null)
                { failure = new TimeoutException("Media snapshot timeout"); timedOut = true; }
            }
            if (timedOut) Notify();
            lock (gate) { Check(); return current; }
        }
        public IList<IMediaSession> Sessions() { lock (gate) { Check(); return sessions.Cast<IMediaSession>().ToList(); } }
        private void Check()
        {
            if (disposed) throw new ObjectDisposedException("WindowsMediaPlatform");
            if (failure != null) throw new InvalidOperationException("Không đọc được snapshot media Windows.", failure);
        }
        private async Task Fresh(int timeout)
        {
            var pending = Reconcile(true);
            if (await Task.WhenAny(pending, Task.Delay(timeout)).ConfigureAwait(false) != pending) throw new TimeoutException("Windows media snapshot timeout");
            if (!await pending.ConfigureAwait(false)) { lock (gate) { Check(); } throw new InvalidOperationException("Không đọc được media Windows."); }
        }
        internal void RefreshAfterControl(string expectedPlayback = null, object identity = null)
        {
            long version;
            lock (gate) { if (disposed) return; version = ++controlRefreshVersion; }
            // Chrome can acknowledge before its broker snapshot commits. Re-read, never replay the
            // command, with a bounded confirmation window. A later control cancels older retries.
            Task.Run(async () => {
                foreach (int delay in new[] { 150, 350, 650 }) {
                    await Task.Delay(delay).ConfigureAwait(false);
                    lock (gate) {
                        if (disposed || version != controlRefreshVersion) return;
                        if (identity != null && !sessions.Any(item => item.Active && Object.ReferenceEquals(item.Identity, identity))) return;
                        renewAfterControl = true;
                    }
                    var pending = Reconcile(true);
                    if (await Task.WhenAny(pending, Task.Delay(2000)).ConfigureAwait(false) != pending) return;
                    bool queued;
                    lock (gate) { if (disposed || version != controlRefreshVersion) return; queued = renewAfterControl; }
                    if (queued) {
                        pending = Reconcile(true);
                        if (await Task.WhenAny(pending, Task.Delay(2000)).ConfigureAwait(false) != pending) return;
                    }
                    if (expectedPlayback == null) return;
                    Session target;
                    lock (gate) {
                        if (disposed || version != controlRefreshVersion) return;
                        target = sessions.FirstOrDefault(item => item.Active && Object.ReferenceEquals(item.Identity, identity));
                    }
                    if (target == null || target.Playback().Status == expectedPlayback) return;
                }
            }).ContinueWith(done => {
                if (done.IsFaulted) Console.Error.WriteLine("[media confirmation] " + done.Exception.GetBaseException().GetType().Name);
            });
        }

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
            private readonly WindowsMediaPlatform owner;
            public GlobalSystemMediaTransportControlsSession Value;
            private bool listening;
            private long version;
            public bool Active = true;
            public Session(WindowsMediaPlatform owner, string source, GlobalSystemMediaTransportControlsSession value) { this.owner = owner; Source = source; Value = value; }
            public object Identity { get { return this; } }
            public string Source { get; private set; }
            public event Action MetadataChanged;
            public event Action PlaybackChanged;
            public void Rebind(GlobalSystemMediaTransportControlsSession next)
            {
                if (Object.ReferenceEquals(Value, next)) return;
                bool enabled = listening; Listen(false); Value = next; Listen(enabled);
            }
            public void Invalidate() { Listen(false); Active = false; ++version; }
            private GlobalSystemMediaTransportControlsSession Target()
            {
                owner.Check();
                if (!Active) throw new InvalidOperationException("Phiên media đã đổi. Hãy thử lại.");
                return Value;
            }
            public MediaPlayback Playback()
            {
                lock (owner.gate)
                {
                    var info = Target().GetPlaybackInfo(); var state = info.PlaybackStatus;
                    return new MediaPlayback {
                        Status = state == GlobalSystemMediaTransportControlsSessionPlaybackStatus.Playing ? "playing"
                            : state == GlobalSystemMediaTransportControlsSessionPlaybackStatus.Paused ? "paused"
                            : state == GlobalSystemMediaTransportControlsSessionPlaybackStatus.Closed ? "closed"
                            : state == GlobalSystemMediaTransportControlsSessionPlaybackStatus.Stopped ? "stopped" : "unknown",
                        Play = info.Controls.IsPlayEnabled, Pause = info.Controls.IsPauseEnabled,
                        Previous = info.Controls.IsPreviousEnabled, Next = info.Controls.IsNextEnabled
                    };
                }
            }
            public async Task<MediaMetadata> Metadata()
            {
                for (int attempt = 0; attempt < 2; attempt++)
                {
                    GlobalSystemMediaTransportControlsSession target; long observed;
                    lock (owner.gate) { target = Target(); observed = version; }
                    var metadata = await Complete(target.TryGetMediaPropertiesAsync(), 4000).ConfigureAwait(false);
                    lock (owner.gate)
                    {
                        if (!Active) throw new InvalidOperationException("Phiên media đã đổi.");
                        if (observed != version) continue; // Late metadata from an older content event is not published.
                        return new MediaMetadata { Title = metadata.Title,
                            Artist = String.IsNullOrWhiteSpace(metadata.Artist) ? metadata.AlbumArtist : metadata.Artist,
                            ReadThumbnail = () => ReadThumbnail(metadata.Thumbnail) };
                    }
                }
                throw new InvalidOperationException("Media đang thay đổi. Hãy thử lại.");
            }
            private static async Task<string> ReadThumbnail(IRandomAccessStreamReference reference)
            {
                if (reference == null) return null;
                using (var stream = await Complete(reference.OpenReadAsync(), 2500).ConfigureAwait(false))
                {
                    if (stream.Size == 0 || stream.Size > MediaArtwork.MaxBytes) return null;
                    using (var reader = new DataReader(stream.GetInputStreamAt(0)))
                    {
                        uint length = (uint)stream.Size;
                        if (await Complete<uint>(reader.LoadAsync(length), 2500).ConfigureAwait(false) != length) return null;
                        var bytes = new byte[length]; reader.ReadBytes(bytes);
                        return MediaArtwork.Encode(bytes);
                    }
                }
            }
            public async Task<bool> Control(string action)
            {
                await owner.Fresh(1000).ConfigureAwait(false);
                GlobalSystemMediaTransportControlsSession target;
                lock (owner.gate)
                {
                    target = Target();
                    if (!Object.ReferenceEquals(MediaWatcher.ChooseSession(owner.current, owner.sessions.Cast<IMediaSession>().ToList()), this))
                        throw new InvalidOperationException("Phiên media đã đổi. Hãy thử lại.");
                    var info = Playback();
                    bool supported = action == "play" ? info.Play : action == "pause" ? info.Pause : action == "previous" ? info.Previous : action == "next" && info.Next;
                    if (!supported) throw new InvalidOperationException("Phiên media không hỗ trợ thao tác này.");
                }
                bool accepted = await Complete(action == "play" ? target.TryPlayAsync() : action == "pause" ? target.TryPauseAsync()
                    : action == "previous" ? target.TrySkipPreviousAsync() : target.TrySkipNextAsync(), 2000).ConfigureAwait(false);
                // Dispatch acknowledgement must not wait for metadata or the publisher transition.
                if (accepted) owner.RefreshAfterControl(action == "play" ? "playing" : action == "pause" ? "paused" : null, Identity);
                return accepted;
            }
            private void Properties(GlobalSystemMediaTransportControlsSession sender, MediaPropertiesChangedEventArgs args)
            {
                lock (owner.gate) {
                    if (!Object.ReferenceEquals(sender, Value) || !Active) return;
                    ++version; owner.lastNativeEvent = DateTime.UtcNow;
                }
                MediaWatcher.Trace("native metadata event source=" + Source);
                var notify = MetadataChanged; if (notify != null) notify();
                owner.Reconcile(true);
            }
            private void PlaybackInfo(GlobalSystemMediaTransportControlsSession sender, PlaybackInfoChangedEventArgs args)
            {
                lock (owner.gate) {
                    if (!Object.ReferenceEquals(sender, Value) || !Active) return;
                    owner.lastNativeEvent = DateTime.UtcNow;
                }
                MediaWatcher.Trace("native playback event source=" + Source);
                var notify = PlaybackChanged; if (notify != null) notify();
                owner.Reconcile(true);
            }
            public void Listen(bool enabled)
            {
                lock (owner.gate)
                {
                    if (enabled == listening) return; listening = enabled;
                    if (enabled) { Value.MediaPropertiesChanged += Properties; Value.PlaybackInfoChanged += PlaybackInfo; }
                    else { Value.MediaPropertiesChanged -= Properties; Value.PlaybackInfoChanged -= PlaybackInfo; }
                }
            }
        }
        public void Dispose()
        {
            lock (gate)
            {
                disposed = true;
                foreach (var session in sessions) session.Invalidate();
                if (manager != null) { manager.CurrentSessionChanged -= CurrentChanged; manager.SessionsChanged -= SessionsChanged; manager = null; }
                if (pendingOperation != null) { try { pendingOperation.Cancel(); pendingOperation.Close(); } catch { } pendingOperation = null; }
                sessions.Clear(); current = null;
            }
        }
    }
}
