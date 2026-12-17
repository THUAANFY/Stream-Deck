using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.Runtime.InteropServices;
using System.Text;
using System.Threading;
using System.Web.Script.Serialization;

namespace UsbDeck.VolumeHelper
{
    internal static class Program
    {
        private static readonly JavaScriptSerializer Json = new JavaScriptSerializer { MaxJsonLength = 8192 };

        private static void Write(object value) { Console.WriteLine(Json.Serialize(value)); }

        [MTAThread]
        private static void Main(string[] args)
        {
            Console.InputEncoding = new UTF8Encoding(false);
            Console.OutputEncoding = new UTF8Encoding(false);
            // Monitor drivers and WinRT metadata run in a separate instance, never on the audio pipe.
            if (args.Length == 1 && args[0] == "--system") { SystemFeatures.Run(); return; }
            if (args.Length == 1 && args[0] == "--system-media") { SystemFeatures.Run("media"); return; }
            if (args.Length == 1 && args[0] == "--system-brightness") { SystemFeatures.Run("brightness"); return; }
            if (args.Length == 1 && args[0] == "--spectrum") { SpectrumLoopback.Run(); return; }
            if (args.Length == 1 && args[0] == "--performance") { PerformanceMetrics.Run(); return; }
            if (args.Length > 0 && !(args.Length == 1 && args[0] == "--microphone")) {
                Console.Error.WriteLine("Chế độ helper không được hỗ trợ.");
                Environment.ExitCode = 1;
                return;
            }
            bool microphone = args.Length == 1 && args[0] == "--microphone";
            var input = new BlockingCollection<string>(128);
            var reader = new Thread(() => {
                try { string line; while ((line = Console.ReadLine()) != null) input.Add(line); }
                finally { input.CompleteAdding(); }
            });
            reader.IsBackground = true;
            reader.Start();

            bool watching = false;
            string lastSnapshot = null;
            DateTime nextPoll = DateTime.UtcNow;
            while (!input.IsCompleted)
            {
                string line;
                int wait = watching ? Math.Max(0, (int)(nextPoll - DateTime.UtcNow).TotalMilliseconds) : Timeout.Infinite;
                if (input.TryTake(out line, wait))
                {
                    string id = null;
                    try
                    {
                        var command = Json.DeserializeObject(line) as Dictionary<string, object>;
                        if (command == null || !command.ContainsKey("type") || !(command["type"] is string))
                            throw new ArgumentException("Thông điệp helper không hợp lệ.");
                        string type = (string)command["type"];
                        if (type == "shutdown") return;
                        if (type == "watch")
                        {
                            if (!command.ContainsKey("enabled") || !(command["enabled"] is bool))
                                throw new ArgumentException("Trạng thái theo dõi không hợp lệ.");
                            watching = (bool)command["enabled"];
                            nextPoll = DateTime.UtcNow;
                        }
                        else
                        {
                            id = command.ContainsKey("id") ? command["id"] as string : null;
                            if (String.IsNullOrWhiteSpace(id)) throw new ArgumentException("Thiếu ID helper.");
                            if (type == "send_shortcut")
                            {
                                object key, modifiers;
                                if (!command.TryGetValue("key", out key) || !command.TryGetValue("modifiers", out modifiers))
                                    throw new ArgumentException("Thiếu tổ hợp phím.");
                                KeyboardInput.Send(key, modifiers);
                                Write(new { id = id, ok = true });
                            }
                            else
                            {
                            if (type == "set_volume")
                            {
                                if (microphone) throw new ArgumentException("Mic chỉ hỗ trợ bật/tắt tiếng.");
                                if (!command.ContainsKey("level") || !(command["level"] is int) || (int)command["level"] < 0 || (int)command["level"] > 100)
                                    throw new ArgumentException("Âm lượng phải là số nguyên từ 0 đến 100.");
                                using (var endpoint = new Endpoint(microphone ? 1 : 0)) endpoint.SetVolume((int)command["level"]);
                            }
                            else if (type == "set_mute")
                            {
                                if (!command.ContainsKey("muted") || !(command["muted"] is bool))
                                    throw new ArgumentException("muted phải là boolean.");
                                if (microphone) CaptureEndpoints.SetMuted((bool)command["muted"]);
                                else using (var endpoint = new Endpoint()) endpoint.SetMute((bool)command["muted"]);
                            }
                            else if (type != "get_volume") throw new ArgumentException("Lệnh helper không được hỗ trợ.");

                            // Reacquire the current default endpoint and read back actual Core Audio values.
                            VolumeState state;
                            if (microphone) state = CaptureEndpoints.Read();
                            else using (var endpoint = new Endpoint()) state = endpoint.Read();
                            lastSnapshot = state.Snapshot;
                            Write(new { id = id, ok = true, state = state });
                            }
                        }
                    }
                    catch (Exception error)
                    {
                        Write(new { id = id, ok = false, error = Describe(error, microphone) });
                    }
                }
                if (watching && DateTime.UtcNow >= nextPoll)
                {
                    nextPoll = DateTime.UtcNow.AddMilliseconds(500);
                    try
                    {
                        VolumeState state;
                        // All active capture endpoints include virtual mics and app-selected inputs.
                        if (microphone) state = CaptureEndpoints.Read();
                        else using (var endpoint = new Endpoint()) state = endpoint.Read();
                        if (state.Snapshot != lastSnapshot)
                            Write(new { type = "state", level = state.level, muted = state.muted });
                        lastSnapshot = state.Snapshot;
                    }
                    catch (Exception error)
                    {
                        string message = Describe(error, microphone);
                        if (lastSnapshot != "error:" + message) Write(new { type = "error", error = message });
                        lastSnapshot = "error:" + message;
                    }
                }
            }
        }

        private static string Describe(Exception error, bool microphone)
        {
            var com = error as COMException;
            if (com != null)
            {
                if (com.ErrorCode == unchecked((int)0x80070490) || com.ErrorCode == unchecked((int)0x88890004))
                    return microphone ? "Không có mic mặc định khả dụng trên Windows." : "Không có thiết bị phát mặc định khả dụng trên Windows.";
                return "Không truy cập được Core Audio (0x" + com.ErrorCode.ToString("X8") + ").";
            }
            return error is ArgumentException || error is InvalidOperationException ? error.Message : "Helper Windows gặp lỗi. Hãy mở lại USB Deck.";
        }
    }

    internal sealed class VolumeState
    {
        public int level { get; set; }
        public bool muted { get; set; }
        public string deviceId { get; set; }
        [ScriptIgnore]
        public string Snapshot { get { return deviceId + ":" + level + ":" + muted; } }
    }

    internal sealed class Endpoint : IDisposable
    {
        private object enumerator;
        private IMMDevice device;
        private IAudioEndpointVolume volume;

        public Endpoint(int flow = 0)
        {
            try
            {
                enumerator = Activator.CreateInstance(Type.GetTypeFromCLSID(new Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")));
                Marshal.ThrowExceptionForHR(((IMMDeviceEnumerator)enumerator).GetDefaultAudioEndpoint(flow, 1, out device));
                Guid iid = typeof(IAudioEndpointVolume).GUID;
                object activated;
                Marshal.ThrowExceptionForHR(device.Activate(ref iid, 23, IntPtr.Zero, out activated));
                volume = (IAudioEndpointVolume)activated;
            }
            catch { Dispose(); throw; }
        }

        internal Endpoint(IMMDevice ownedDevice)
        {
            device = ownedDevice;
            try {
                Guid iid = typeof(IAudioEndpointVolume).GUID;
                object activated;
                Marshal.ThrowExceptionForHR(device.Activate(ref iid, 23, IntPtr.Zero, out activated));
                volume = (IAudioEndpointVolume)activated;
            } catch { Dispose(); throw; }
        }

        public VolumeState Read()
        {
            float scalar; bool muted; string id;
            Marshal.ThrowExceptionForHR(volume.GetMasterVolumeLevelScalar(out scalar));
            Marshal.ThrowExceptionForHR(volume.GetMute(out muted));
            Marshal.ThrowExceptionForHR(device.GetId(out id));
            return new VolumeState { level = Math.Max(0, Math.Min(100, (int)Math.Round(scalar * 100))), muted = muted, deviceId = id };
        }

        public void SetVolume(int level)
        {
            Guid context = Guid.Empty;
            Marshal.ThrowExceptionForHR(volume.SetMasterVolumeLevelScalar(level / 100f, ref context));
        }

        public void SetMute(bool muted)
        {
            Guid context = Guid.Empty;
            Marshal.ThrowExceptionForHR(volume.SetMute(muted, ref context));
        }

        public void Dispose()
        {
            if (volume != null) { Marshal.FinalReleaseComObject(volume); volume = null; }
            if (device != null) { Marshal.FinalReleaseComObject(device); device = null; }
            if (enumerator != null) { Marshal.FinalReleaseComObject(enumerator); enumerator = null; }
        }
    }

    // COM method order is the native vtable order, including unused methods.
    [ComImport, Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    internal interface IMMDeviceEnumerator
    {
        [PreserveSig] int EnumAudioEndpoints(int flow, uint mask, out IMMDeviceCollection devices);
        [PreserveSig] int GetDefaultAudioEndpoint(int flow, int role, out IMMDevice device);
        [PreserveSig] int GetDevice([MarshalAs(UnmanagedType.LPWStr)] string id, out IMMDevice device);
        [PreserveSig] int RegisterEndpointNotificationCallback(IntPtr callback);
        [PreserveSig] int UnregisterEndpointNotificationCallback(IntPtr callback);
    }

    [ComImport, Guid("0BD7A1BE-7A1A-44DB-8397-CC5392387B5E"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    internal interface IMMDeviceCollection
    {
        [PreserveSig] int GetCount(out uint count);
        [PreserveSig] int Item(uint index, out IMMDevice device);
    }

    [ComImport, Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    internal interface IMMDevice
    {
        [PreserveSig] int Activate(ref Guid iid, uint context, IntPtr parameters, [MarshalAs(UnmanagedType.IUnknown)] out object value);
        [PreserveSig] int OpenPropertyStore(uint access, out IntPtr properties);
        [PreserveSig] int GetId([MarshalAs(UnmanagedType.LPWStr)] out string id);
        [PreserveSig] int GetState(out uint state);
    }

    [ComImport, Guid("5CDF2C82-841E-4546-9722-0CF74078229A"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    internal interface IAudioEndpointVolume
    {
        [PreserveSig] int RegisterControlChangeNotify(IntPtr callback);
        [PreserveSig] int UnregisterControlChangeNotify(IntPtr callback);
        [PreserveSig] int GetChannelCount(out uint count);
        [PreserveSig] int SetMasterVolumeLevel(float level, ref Guid context);
        [PreserveSig] int SetMasterVolumeLevelScalar(float level, ref Guid context);
        [PreserveSig] int GetMasterVolumeLevel(out float level);
        [PreserveSig] int GetMasterVolumeLevelScalar(out float level);
        [PreserveSig] int SetChannelVolumeLevel(uint channel, float level, ref Guid context);
        [PreserveSig] int SetChannelVolumeLevelScalar(uint channel, float level, ref Guid context);
        [PreserveSig] int GetChannelVolumeLevel(uint channel, out float level);
        [PreserveSig] int GetChannelVolumeLevelScalar(uint channel, out float level);
        [PreserveSig] int SetMute([MarshalAs(UnmanagedType.Bool)] bool muted, ref Guid context);
        [PreserveSig] int GetMute([MarshalAs(UnmanagedType.Bool)] out bool muted);
        [PreserveSig] int GetVolumeStepInfo(out uint step, out uint count);
        [PreserveSig] int VolumeStepUp(ref Guid context);
        [PreserveSig] int VolumeStepDown(ref Guid context);
        [PreserveSig] int QueryHardwareSupport(out uint mask);
        [PreserveSig] int GetVolumeRange(out float min, out float max, out float increment);
    }
}
