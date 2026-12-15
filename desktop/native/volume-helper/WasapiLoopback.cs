using System;
using System.Runtime.InteropServices;
using System.Diagnostics;
using System.Threading;

namespace UsbDeck.VolumeHelper
{
    internal sealed class WasapiLoopback : IDisposable
    {
        private IMMDevice device;
        private IAudioClient audio;
        private IAudioCaptureClient capture;
        private byte[] buffer = new byte[0];
        private float[] values;
        private int channels, bits, blockAlign;
        private bool floating, started;
        private double lastPacketEnd;
        private readonly AutoResetEvent dataReady = new AutoResetEvent(false);
        internal WaitHandle DataReady { get { return dataReady; } }
        internal double CaptureAgeMs { get { return lastPacketEnd <= 0 ? 0 : Math.Max(0, Stopwatch.GetTimestamp() * 1000.0 / Stopwatch.Frequency - lastPacketEnd); } }
        internal string DeviceId { get; private set; }
        internal SpectrumAnalyzer Analyzer { get; private set; }
        internal WasapiLoopback(IMMDeviceEnumerator enumerator)
        {
            IntPtr format = IntPtr.Zero;
            try
            {
                // eRender/eMultimedia only: never a microphone or capture endpoint.
                Marshal.ThrowExceptionForHR(enumerator.GetDefaultAudioEndpoint(0, 1, out device));
                string id; Marshal.ThrowExceptionForHR(device.GetId(out id)); DeviceId = id;
                Guid iid = typeof(IAudioClient).GUID; object activated;
                Marshal.ThrowExceptionForHR(device.Activate(ref iid, 23, IntPtr.Zero, out activated));
                audio = (IAudioClient)activated;
                Marshal.ThrowExceptionForHR(audio.GetMixFormat(out format));
                int tag = (ushort)Marshal.ReadInt16(format, 0);
                channels = (ushort)Marshal.ReadInt16(format, 2);
                int rate = Marshal.ReadInt32(format, 4);
                blockAlign = (ushort)Marshal.ReadInt16(format, 12); bits = (ushort)Marshal.ReadInt16(format, 14);
                if (tag == 0xfffe)
                {
                    if ((ushort)Marshal.ReadInt16(format, 16) < 22) throw new InvalidOperationException("Invalid extensible mix format");
                    Guid subformat = (Guid)Marshal.PtrToStructure(IntPtr.Add(format, 24), typeof(Guid));
                    if (subformat == new Guid("00000003-0000-0010-8000-00aa00389b71")) tag = 3;
                    else if (subformat == new Guid("00000001-0000-0010-8000-00aa00389b71")) tag = 1;
                    else throw new InvalidOperationException("Unsupported audio mix format");
                }
                floating = tag == 3;
                if ((tag != 1 && tag != 3) || (floating ? bits != 32 && bits != 64 : bits != 8 && bits != 16 && bits != 24 && bits != 32) ||
                    blockAlign < channels * (bits / 8)) throw new InvalidOperationException("Unsupported audio sample format");
                Analyzer = new SpectrumAnalyzer(rate, channels); values = new float[channels];
                Guid session = Guid.Empty;
                long period, minimum;
                Marshal.ThrowExceptionForHR(audio.GetDevicePeriod(out period, out minimum));
                // Shared event-driven render loopback (Windows 10 1703+).
                Marshal.ThrowExceptionForHR(audio.Initialize(0, 0x00060000, Math.Max(200000, period * 2), 0, format, ref session));
                Marshal.ThrowExceptionForHR(audio.SetEventHandle(dataReady.SafeWaitHandle.DangerousGetHandle()));
                iid = typeof(IAudioCaptureClient).GUID;
                Marshal.ThrowExceptionForHR(audio.GetService(ref iid, out activated)); capture = (IAudioCaptureClient)activated;
                Marshal.ThrowExceptionForHR(audio.Start()); started = true;
                uint bufferFrames; Marshal.ThrowExceptionForHR(audio.GetBufferSize(out bufferFrames));
                Console.Error.WriteLine("[spectrum] loopback rate=" + rate + " channels=" + channels +
                    " defaultMatch=" + (DeviceId == DefaultId(enumerator)) + " bufferMs=" + (bufferFrames * 1000.0 / rate).ToString("F1") +
                    " fftMs=" + (Analyzer.WindowSize * 1000.0 / rate).ToString("F1") + " hopMs=" + (Analyzer.HopSize * 1000.0 / rate).ToString("F1"));
            }
            catch { Dispose(); throw; }
            finally { if (format != IntPtr.Zero) Marshal.FreeCoTaskMem(format); }
        }
        internal bool Drain()
        {
            bool received = false; uint packet;
            Marshal.ThrowExceptionForHR(capture.GetNextPacketSize(out packet));
            int packets = 0;
            while (packet > 0 && packets++ < 128)
            {
                IntPtr data; uint frames, flags; ulong position, timestamp;
                Marshal.ThrowExceptionForHR(capture.GetBuffer(out data, out frames, out flags, out position, out timestamp));
                try
                {
                    if (frames > 1048576) throw new InvalidOperationException("Invalid capture packet size");
                    if ((flags & 2) == 0)
                    {
                        int length = checked((int)frames * blockAlign);
                        if (buffer.Length < length) buffer = new byte[length];
                        Marshal.Copy(data, buffer, 0, length);
                    }
                }
                finally { Marshal.ThrowExceptionForHR(capture.ReleaseBuffer(frames)); }
                // Release the WASAPI lease before FFT/filter work, even at high mix rates.
                lastPacketEnd = (flags & 4) == 0 ? timestamp / 10000.0 + frames * 1000.0 / Analyzer.SampleRate
                    : Stopwatch.GetTimestamp() * 1000.0 / Stopwatch.Frequency;
                if ((flags & 1) != 0) Analyzer.Reset();
                if ((flags & 2) != 0) Analyzer.AddSilence((int)frames);
                else
                {
                        for (int frame = 0; frame < frames; frame++)
                        {
                            for (int channel = 0; channel < channels; channel++)
                            {
                                int offset = frame * blockAlign + channel * (bits / 8);
                                if (floating) values[channel] = bits == 32 ? BitConverter.ToSingle(buffer, offset) : (float)BitConverter.ToDouble(buffer, offset);
                                else if (bits == 8) values[channel] = (buffer[offset] - 128) / 128f;
                                else if (bits == 16) values[channel] = BitConverter.ToInt16(buffer, offset) / 32768f;
                                else if (bits == 24) { int sample = buffer[offset] | buffer[offset + 1] << 8 | buffer[offset + 2] << 16; values[channel] = ((sample << 8) >> 8) / 8388608f; }
                                else values[channel] = (float)(BitConverter.ToInt32(buffer, offset) / 2147483648.0);
                            }
                            Analyzer.AddFrame(values);
                        }
                }
                received |= frames > 0;
                Marshal.ThrowExceptionForHR(capture.GetNextPacketSize(out packet));
            }
            return received;
        }
        internal static string DefaultId(IMMDeviceEnumerator enumerator)
        {
            IMMDevice current = null;
            try { Marshal.ThrowExceptionForHR(enumerator.GetDefaultAudioEndpoint(0, 1, out current)); string id; Marshal.ThrowExceptionForHR(current.GetId(out id)); return id; }
            finally { if (current != null) Marshal.ReleaseComObject(current); }
        }
        public void Dispose()
        {
            if (started) { try { audio.Stop(); } catch { } started = false; }
            if (capture != null) { Marshal.ReleaseComObject(capture); capture = null; }
            if (audio != null) { Marshal.ReleaseComObject(audio); audio = null; }
            if (device != null) { Marshal.ReleaseComObject(device); device = null; }
            dataReady.Dispose();
        }
    }
    [ComImport, Guid("1CB9AD4C-DBFA-4c32-B178-C2F568A703B2"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    internal interface IAudioClient
    {
        [PreserveSig] int Initialize(int shareMode, uint flags, long duration, long periodicity, IntPtr format, ref Guid session);
        [PreserveSig] int GetBufferSize(out uint frames);
        [PreserveSig] int GetStreamLatency(out long latency);
        [PreserveSig] int GetCurrentPadding(out uint frames);
        [PreserveSig] int IsFormatSupported(int mode, IntPtr format, out IntPtr closest);
        [PreserveSig] int GetMixFormat(out IntPtr format);
        [PreserveSig] int GetDevicePeriod(out long normal, out long minimum);
        [PreserveSig] int Start();
        [PreserveSig] int Stop();
        [PreserveSig] int Reset();
        [PreserveSig] int SetEventHandle(IntPtr handle);
        [PreserveSig] int GetService(ref Guid iid, [MarshalAs(UnmanagedType.IUnknown)] out object service);
    }
    [ComImport, Guid("C8ADBD64-E71E-48a0-A4DE-185C395CD317"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    internal interface IAudioCaptureClient
    {
        [PreserveSig] int GetBuffer(out IntPtr data, out uint frames, out uint flags, out ulong devicePosition, out ulong timestamp);
        [PreserveSig] int ReleaseBuffer(uint frames);
        [PreserveSig] int GetNextPacketSize(out uint frames);
    }
}
