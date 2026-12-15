using System;
using System.Collections.Generic;
using UsbDeck.VolumeHelper;

class SpectrumAnalyzerTests
{
    static void Check(bool valid, string message) { if (!valid) throw new Exception(message); }
    static int Peak(float[] bands) { int peak = 0; for (int i = 1; i < bands.Length; i++) if (bands[i] > bands[peak]) peak = i; return peak; }
    static float[] Tone(int rate, double frequency, bool antiPhase = false)
    {
        var fft = new SpectrumAnalyzer(rate, 2);
        var frame = new float[2];
        for (int i = 0; i < fft.WindowSize; i++) {
            frame[0] = (float)(0.25 * Math.Sin(2 * Math.PI * frequency * i / rate));
            frame[1] = antiPhase ? -frame[0] : frame[0]; fft.AddFrame(frame);
        }
        var result = fft.ReadBands();
        Check(result.Length == 20, "twenty bands only");
        foreach (var value in result) Check(!Single.IsNaN(value) && value >= 0 && value <= 1, "finite normalized levels");
        return result;
    }
    static void Main()
    {
        var empty = new SpectrumAnalyzer(48000, 2);
        foreach (var value in empty.ReadBands()) Check(value == 0, "no fabricated startup signal");
        var low = Tone(48000, 90); var middle = Tone(48000, 1000); var high = Tone(48000, 9000);
        Check(Peak(low) < Peak(middle) && Peak(middle) < Peak(high), "frequencies run left to right");
        Check(middle[Peak(middle)] > 0.7, "real tone is visible");
        var opposite = Tone(48000, 1000, true);
        Check(Math.Abs(opposite[Peak(opposite)] - middle[Peak(middle)]) < 0.001, "anti-phase channels do not cancel");
        Check(Math.Abs(Peak(Tone(96000, 1000)) - Peak(middle)) <= 1, "mix sample rate is respected");
        var frame = new float[] { 0.5f, -0.5f };
        for (int i = 0; i < empty.WindowSize; i++) empty.AddFrame(frame);
        empty.AddSilence(empty.WindowSize);
        foreach (var value in empty.ReadBands()) Check(value == 0, "silence clears stale samples");
        empty.AddFrame(new float[] { Single.NaN, Single.PositiveInfinity });
        foreach (var value in empty.ReadBands()) Check(value == 0, "invalid samples cannot animate");
        foreach (int rate in new int[] { 44100, 48000, 96000 }) {
            var window = new SpectrumAnalyzer(rate, 2);
            Check(window.WindowSize * 1000.0 / rate < 50, "short sample-rate-derived window");
            Check(Math.Abs(window.HopSize * 1000.0 / rate - 12.5) < 0.1, "sample-derived overlap hop");
        }
        foreach (int bpm in new int[] { 90, 160 }) foreach (double gain in new double[] { 0.25, 0.01, 0.0015 }) Beats(bpm, gain);
        var sustained = new SpectrumAnalyzer(48000, 2);
        var stereo = new float[2];
        for (int i = 0; i < 48000 * 3; i++) { stereo[0] = stereo[1] = (float)(0.2 * Math.Sin(2 * Math.PI * 60 * i / 48000)); sustained.AddFrame(stereo); }
        Check(sustained.Onsets == 1, "sustained bass is not many beats");
        var dither = new SpectrumAnalyzer(48000, 2);
        var random = new Random(1234);
        for (int i = 0; i < 48000 * 2; i++) {
            stereo[0] = (float)((random.NextDouble() - 0.5) * 0.00003);
            stereo[1] = (float)((random.NextDouble() - 0.5) * 0.00003);
            dither.AddFrame(stereo);
        }
        Check(dither.Onsets == 0, "inaudible output dither must not consume the kick refractory period");
        Console.WriteLine("SPECTRUM_FFT_PASS");
    }
    static void Beats(int bpm, double gain)
    {
        const int rate = 48000, expected = 8;
        double period = 60.0 / bpm, first = 0.5;
        var analyzer = new SpectrumAnalyzer(rate, 2);
        var events = new List<double>(); var frame = new float[2]; long previous = 0;
        for (int sample = 0; sample < (int)((first + expected * period + 0.2) * rate); sample++)
        {
            double t = sample / (double)rate, value = 0;
            if (t >= first && t < first + expected * period) {
                double into = (t - first) % period;
                if (into < 0.18) value = gain * Math.Min(1, into / 0.002) * Math.Exp(-into / 0.04) * Math.Sin(2 * Math.PI * (85 * into - 70 * into * into));
            }
            frame[0] = frame[1] = (float)value; analyzer.AddFrame(frame);
            if (analyzer.Onsets != previous) { events.Add(analyzer.LastOnsetSample / (double)rate); previous = analyzer.Onsets; }
        }
        Check(events.Count == expected, "beat count " + bpm + " gain=" + gain + " got=" + events.Count);
        double maximum = 0;
        for (int i = 0; i < events.Count; i++) {
            double latency = (events[i] - (first + i * period)) * 1000;
            Check(latency >= 0 && latency < 35, "onset sample latency=" + latency);
            maximum = Math.Max(maximum, latency);
        }
        Console.WriteLine("BEAT_PASS bpm=" + bpm + " gain=" + gain + " count=" + events.Count + " maxMs=" + maximum.ToString("F2"));
    }
}
