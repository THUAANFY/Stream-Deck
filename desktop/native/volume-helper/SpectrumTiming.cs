using System;
using System.Runtime.InteropServices;

namespace UsbDeck.VolumeHelper
{
    internal sealed class SpectrumTiming
    {
        public long sequence;
        public double capturedUtcMs, producedUtcMs, captureAgeMs, fftMs, fftAgeMs, onsetUtcMs;
        public long onsetCount;
        public int processId;
        internal static readonly bool Enabled = Environment.GetEnvironmentVariable("USB_DECK_SPECTRUM_TRACE") == "1";
        [DllImport("kernel32.dll")] private static extern void GetSystemTimePreciseAsFileTime(out long time);
        internal static double UtcMilliseconds() { long value; GetSystemTimePreciseAsFileTime(out value); return value / 10000.0 - 11644473600000.0; }
    }
}
