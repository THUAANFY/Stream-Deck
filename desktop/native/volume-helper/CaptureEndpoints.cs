using System;
using System.Collections.Generic;
using System.Linq;
using System.Runtime.InteropServices;

namespace UsbDeck.VolumeHelper
{
    // No audio samples: Core Audio mute on every active recording endpoint, physical or virtual.
    internal sealed class CaptureEndpoints : IDisposable
    {
        private readonly List<Endpoint> endpoints = new List<Endpoint>();

        private CaptureEndpoints()
        {
            object enumerator = null;
            IMMDeviceCollection collection = null;
            try {
                enumerator = Activator.CreateInstance(Type.GetTypeFromCLSID(new Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")));
                Marshal.ThrowExceptionForHR(((IMMDeviceEnumerator)enumerator).EnumAudioEndpoints(1, 1, out collection));
                uint count;
                Marshal.ThrowExceptionForHR(collection.GetCount(out count));
                for (uint index = 0; index < count; index++) {
                    IMMDevice device;
                    Marshal.ThrowExceptionForHR(collection.Item(index, out device));
                    endpoints.Add(new Endpoint(device)); // Endpoint takes ownership, including on error.
                }
                if (endpoints.Count == 0) throw new InvalidOperationException("Không có mic hoạt động trên Windows.");
            } catch { Dispose(); throw; }
            finally {
                if (collection != null) Marshal.FinalReleaseComObject(collection);
                if (enumerator != null) Marshal.FinalReleaseComObject(enumerator);
            }
        }

        private VolumeState Snapshot()
        {
            var states = endpoints.Select(endpoint => endpoint.Read()).OrderBy(state => state.deviceId).ToArray();
            return new VolumeState {
                level = states.Max(state => state.level),
                muted = states.All(state => state.muted),
                deviceId = String.Join("|", states.Select(state => state.deviceId + ":" + state.muted))
            };
        }

        public static VolumeState Read()
        {
            using (var captures = new CaptureEndpoints()) return captures.Snapshot();
        }

        public static void SetMuted(bool muted)
        {
            using (var captures = new CaptureEndpoints()) {
                var previous = captures.endpoints.Select(endpoint => endpoint.Read().muted).ToArray();
                try {
                    foreach (var endpoint in captures.endpoints) {
                        endpoint.SetMute(muted);
                        if (endpoint.Read().muted != muted)
                            throw new InvalidOperationException("Một mic chưa đổi trạng thái. Hãy thử lại.");
                    }
                } catch {
                    for (int i = 0; i < captures.endpoints.Count; i++) {
                        try { captures.endpoints[i].SetMute(previous[i]); } catch { }
                    }
                    throw;
                }
            }
        }

        public void Dispose()
        {
            foreach (var endpoint in endpoints) endpoint.Dispose();
            endpoints.Clear();
        }
    }
}
