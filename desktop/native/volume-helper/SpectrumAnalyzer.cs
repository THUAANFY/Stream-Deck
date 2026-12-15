using System;

namespace UsbDeck.VolumeHelper
{
    // Overlapped Hann-window FFT. Channel powers are combined instead of averaging samples,
    // so anti-phase stereo cannot disappear from the display. No audio leaves this object.
    internal sealed class SpectrumAnalyzer
    {
        internal const int BandCount = 20;
        internal readonly int WindowSize, HopSize;
        private readonly int channels, sampleRate;
        private readonly float[][] ring;
        private readonly double[] window, real, imaginary, power;
        private readonly float[] spectrum = new float[BandCount], silence;
        private readonly SpectrumOnset onset;
        private long samples, lastTransform;
        internal long Onsets { get { return onset.Hits; } }
        internal long LastOnsetSample { get { return onset.LastSample; } }
        internal long Samples { get { return samples; } }
        internal double LastFftMs { get; private set; }
        internal double FftAgeMs { get { return (samples - lastTransform) * 1000.0 / sampleRate; } }
        internal int SampleRate { get { return sampleRate; } }
        private int cursor, frames;
        internal SpectrumAnalyzer(int sampleRate, int channels)
        {
            if (sampleRate < 8000 || sampleRate > 384000 || channels < 1 || channels > 16) throw new ArgumentException("Unsupported mix format");
            this.sampleRate = sampleRate; this.channels = channels;
            int size = 256; while (size < sampleRate * 0.03) size <<= 1;
            WindowSize = size; HopSize = Math.Max(1, (int)Math.Round(sampleRate * 0.0125));
            window = new double[size]; real = new double[size]; imaginary = new double[size]; power = new double[size / 2 + 1];
            silence = new float[channels]; onset = new SpectrumOnset(sampleRate, channels);
            ring = new float[channels][];
            for (int channel = 0; channel < channels; channel++) ring[channel] = new float[size];
            for (int i = 0; i < size; i++) window[i] = 0.5 - 0.5 * Math.Cos(2 * Math.PI * i / (size - 1));
        }
        internal void Reset() { foreach (var data in ring) Array.Clear(data, 0, data.Length); Array.Clear(spectrum, 0, spectrum.Length); cursor = frames = 0; samples = lastTransform = 0; onset.Reset(); }
        internal void AddFrame(float[] values)
        {
            for (int channel = 0; channel < channels; channel++)
            {
                float value = values[channel];
                ring[channel][cursor] = Single.IsNaN(value) || Single.IsInfinity(value) ? 0 : Math.Max(-1, Math.Min(1, value));
            }
            onset.Add(values, ++samples);
            cursor = (cursor + 1) % WindowSize; frames = Math.Min(WindowSize, frames + 1);
            if (frames == WindowSize && samples - lastTransform >= HopSize) { TransformWindow(); lastTransform = samples; }
        }
        internal void AddSilence(int count)
        {
            if (count >= WindowSize) { Reset(); frames = WindowSize; samples = count; lastTransform = samples; return; }
            for (int i = 0; i < count; i++) AddFrame(silence);
        }
        internal float[] ReadBands()
        {
            var bands = new float[BandCount];
            Array.Copy(spectrum, bands, BandCount);
            double age = (samples - onset.LastSample) / (double)sampleRate;
            if (age >= 0 && age < 0.10)
            {
                double maximum = Math.Min(20000, sampleRate / 2.0), ratio = maximum / 30.0;
                double bassPeak = 0;
                for (int i = 0; i < 8; i++) bassPeak = Math.Max(bassPeak, bands[i]);
                for (int i = 0; i < BandCount; i++)
                {
                    double center = 30 * Math.Pow(ratio, (i + 0.5) / BandCount);
                    if (center > 450) break;
                    double level = center <= 180 ? onset.BassLevel : onset.MidLevel;
                    // Only the measured low-frequency group gets a brief transient lift.
                    double weight = bassPeak > 0.01 ? 0.35 + 0.65 * bands[i] / bassPeak : 1 / (1 + Math.Abs(Math.Log(center / 85)));
                    double pulse = level * weight * Math.Exp(-age / 0.055) * (0.65 + 0.35 * onset.Strength);
                    bands[i] = (float)Math.Min(1, Math.Max(bands[i], pulse));
                }
            }
            return bands;
        }
        private void TransformWindow()
        {
            long start = System.Diagnostics.Stopwatch.GetTimestamp();
            Array.Clear(power, 0, power.Length);
            for (int channel = 0; channel < channels; channel++)
            {
                for (int i = 0; i < WindowSize; i++) { real[i] = ring[channel][(cursor + i) % WindowSize] * window[i]; imaginary[i] = 0; }
                Transform(real, imaginary);
                for (int i = 1; i < power.Length; i++) power[i] += (real[i] * real[i] + imaginary[i] * imaginary[i]) / channels;
            }
            double maximum = Math.Min(20000, sampleRate / 2.0), ratio = maximum / 30.0;
            for (int band = 0; band < BandCount; band++)
            {
                int low = Math.Max(1, (int)Math.Ceiling(30 * Math.Pow(ratio, band / (double)BandCount) * WindowSize / sampleRate));
                int high = Math.Min(WindowSize / 2, Math.Max(low, (int)Math.Floor(30 * Math.Pow(ratio, (band + 1) / (double)BandCount) * WindowSize / sampleRate)));
                double peak = 0;
                for (int bin = low; bin <= high; bin++) peak = Math.Max(peak, power[bin]);
                double amplitude = Math.Sqrt(peak) * 4 / WindowSize;
                // Fixed dBFS scale; silence is genuinely zero, with no random/idle motion.
                double db = 20 * Math.Log10(Math.Max(1e-12, amplitude));
                spectrum[band] = (float)Math.Round(Math.Max(0, Math.Min(1, (db + 72) / 72)), 4);
            }
            LastFftMs = (System.Diagnostics.Stopwatch.GetTimestamp() - start) * 1000.0 / System.Diagnostics.Stopwatch.Frequency;
        }
        private static void Transform(double[] real, double[] imaginary)
        {
            int count = real.Length;
            for (int i = 1, reversed = 0; i < count; i++)
            {
                int bit = count >> 1;
                for (; (reversed & bit) != 0; bit >>= 1) reversed ^= bit;
                reversed ^= bit;
                if (i >= reversed) continue;
                double value = real[i]; real[i] = real[reversed]; real[reversed] = value;
                value = imaginary[i]; imaginary[i] = imaginary[reversed]; imaginary[reversed] = value;
            }
            for (int length = 2; length <= count; length <<= 1)
            {
                double angle = -2 * Math.PI / length;
                double stepReal = Math.Cos(angle), stepImaginary = Math.Sin(angle);
                for (int start = 0; start < count; start += length)
                {
                    double wr = 1, wi = 0;
                    for (int j = 0; j < length / 2; j++)
                    {
                        int a = start + j, b = a + length / 2;
                        double tr = wr * real[b] - wi * imaginary[b], ti = wr * imaginary[b] + wi * real[b];
                        real[b] = real[a] - tr; imaginary[b] = imaginary[a] - ti;
                        real[a] += tr; imaginary[a] += ti;
                        double next = wr * stepReal - wi * stepImaginary;
                        wi = wr * stepImaginary + wi * stepReal; wr = next;
                    }
                }
            }
        }
    }
}
