using System;

namespace UsbDeck.VolumeHelper
{
    // Short-term bass/low-mid energy, independent of player metadata. Relative thresholds
    // follow local loudness; re-arming plus a refractory period reject sustained bass/ringing.
    internal sealed class SpectrumOnset
    {
        private readonly int rate, channels, step;
        private readonly double hp, bassAlpha, midAlpha, fastAlpha, slowAlpha, fluxAlpha;
        private readonly double[] previous, high, bass, mid;
        private double sumBass, sumMid, fast, background, flux, bassFast, midFast;
        private int count, stable;
        private bool armed = true;
        internal long LastSample { get; private set; }
        internal long Hits { get; private set; }
        internal double Strength { get; private set; }
        internal double BassLevel { get { return Level(Math.Sqrt(bassFast) * 2); } }
        internal double MidLevel { get { return Level(Math.Sqrt(midFast) * 2); } }
        internal SpectrumOnset(int rate, int channels)
        {
            this.rate = rate; this.channels = channels; step = Math.Max(1, (int)Math.Round(rate * 0.002));
            hp = Math.Exp(-2 * Math.PI * 28 / rate);
            bassAlpha = 1 - Math.Exp(-2 * Math.PI * 180 / rate);
            midAlpha = 1 - Math.Exp(-2 * Math.PI * 650 / rate);
            double seconds = step / (double)rate;
            fastAlpha = 1 - Math.Exp(-seconds / 0.006);
            slowAlpha = 1 - Math.Exp(-seconds / 0.16);
            fluxAlpha = 1 - Math.Exp(-seconds / 0.12);
            previous = new double[channels]; high = new double[channels]; bass = new double[channels]; mid = new double[channels];
            LastSample = -rate;
        }
        internal void Reset()
        {
            Array.Clear(previous, 0, channels); Array.Clear(high, 0, channels);
            Array.Clear(bass, 0, channels); Array.Clear(mid, 0, channels);
            count = stable = 0; sumBass = sumMid = fast = background = flux = bassFast = midFast = Strength = 0;
            armed = true; LastSample = -rate; Hits = 0;
        }
        internal void Add(float[] values, long sample)
        {
            for (int channel = 0; channel < channels; channel++)
            {
                double value = values[channel];
                if (Double.IsNaN(value) || Double.IsInfinity(value)) value = 0;
                value = Math.Max(-1, Math.Min(1, value));
                high[channel] = hp * (high[channel] + value - previous[channel]); previous[channel] = value;
                bass[channel] += bassAlpha * (high[channel] - bass[channel]);
                mid[channel] += midAlpha * (high[channel] - mid[channel]);
                double lowMid = mid[channel] - bass[channel];
                sumBass += bass[channel] * bass[channel] / channels;
                sumMid += lowMid * lowMid / channels;
            }
            if (++count < step) return;
            double bassEnergy = sumBass / count, midEnergy = sumMid / count;
            double energy = bassEnergy + 0.6 * midEnergy;
            double before = fast, oldBackground = background, oldFlux = flux;
            fast += fastAlpha * (energy - fast);
            bassFast += fastAlpha * (bassEnergy - bassFast); midFast += fastAlpha * (midEnergy - midFast);
            double rise = Math.Max(0, fast - before);
            if (fast < background * 0.65 || fast < 1e-12) { armed = true; stable = 0; }
            else if (fast <= background * 1.4) { stable += step; if (stable >= rate * 0.04) armed = true; }
            else stable = 0;
            // Ignore output-device dither below the display's useful dBFS range.
            // Otherwise inaudible noise can consume the refractory period before a kick.
            if (armed && sample - LastSample >= rate * 0.10 && fast > 1e-8 &&
                fast > oldBackground * 1.55 && rise > Math.Max(fast * 0.018, oldFlux * 1.5))
            {
                LastSample = sample; Hits++; armed = false;
                Strength = Math.Min(1, Math.Max(0.3, (fast / Math.Max(1e-12, oldBackground) - 1) / 3));
            }
            background += slowAlpha * (energy - background);
            flux += fluxAlpha * (rise - flux);
            count = 0; sumBass = sumMid = 0;
        }
        internal static double Level(double amplitude) { return Math.Max(0, Math.Min(1, (20 * Math.Log10(Math.Max(1e-12, amplitude)) + 72) / 72)); }
    }
}
