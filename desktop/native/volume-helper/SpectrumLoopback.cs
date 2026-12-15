using System;
using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Threading;
using System.Web.Script.Serialization;

namespace UsbDeck.VolumeHelper
{
    internal sealed class SpectrumLoopback : IDisposable
    {
        private volatile bool enabled, disposed;
        private readonly AutoResetEvent wake = new AutoResetEvent(false), output = new AutoResetEvent(false);
        private readonly Thread worker, writer;
        private string latest;
        private long sequence;
        private readonly JavaScriptSerializer json = new JavaScriptSerializer();
        private SpectrumLoopback()
        {
            worker = new Thread(Capture) { IsBackground = true, Name = "USB Deck Loopback FFT" };
            worker.SetApartmentState(ApartmentState.MTA);
            writer = new Thread(Write) { IsBackground = true, Name = "USB Deck Spectrum Output" };
            worker.Start(); writer.Start();
        }
        internal static void Run()
        {
            using (var spectrum = new SpectrumLoopback())
            {
                string line;
                while ((line = Console.ReadLine()) != null)
                {
                    try {
                        var command = new JavaScriptSerializer().DeserializeObject(line) as System.Collections.Generic.Dictionary<string, object>;
                        if (command == null || !command.ContainsKey("type")) continue;
                        if ((string)command["type"] == "shutdown") return;
                        if ((string)command["type"] == "watch" && command.ContainsKey("enabled") && command["enabled"] is bool)
                        { spectrum.enabled = (bool)command["enabled"]; spectrum.wake.Set(); }
                    } catch (Exception error) { Console.Error.WriteLine("[spectrum] command " + error.GetType().Name); }
                }
            }
        }
        private void Publish(float[] bands, WasapiLoopback capture = null)
        {
            string packet;
            if (SpectrumTiming.Enabled && capture != null)
            {
                double now = SpectrumTiming.UtcMilliseconds(), age = capture.CaptureAgeMs;
                var analyzer = capture.Analyzer;
                var timing = new SpectrumTiming { sequence = ++sequence, processId = Process.GetCurrentProcess().Id,
                    capturedUtcMs = now - age, producedUtcMs = now, captureAgeMs = age, fftMs = analyzer.LastFftMs,
                    fftAgeMs = analyzer.FftAgeMs, onsetCount = analyzer.Onsets,
                    onsetUtcMs = analyzer.Onsets > 0 ? now - age - (analyzer.Samples - analyzer.LastOnsetSample) * 1000.0 / analyzer.SampleRate : 0 };
                packet = json.Serialize(new { type = "spectrum", bands = bands, trace = timing });
                if (sequence % 10 == 1) Console.Error.WriteLine("[spectrum timing] stage=produce utcMs=" + now.ToString("F2") +
                    " seq=" + sequence + " captureAgeMs=" + age.ToString("F2") + " fftMs=" + analyzer.LastFftMs.ToString("F2"));
            }
            else packet = json.Serialize(new { type = "spectrum", bands = bands });
            Interlocked.Exchange(ref latest, packet);
            output.Set(); // One pending sample, never an audio/frame queue.
        }
        private void Write()
        {
            while (!disposed)
            {
                output.WaitOne();
                var packet = Interlocked.Exchange(ref latest, null);
                if (packet != null) { try { Console.WriteLine(packet); } catch { return; } }
            }
        }
        private void Capture()
        {
            object enumerator = null; WasapiLoopback capture = null;
            var clock = Stopwatch.StartNew();
            long nextDevice = 0, lastSample = -1000, retry = 0;
            double nextFrame = 0;
            string lastError = null;
            try
            {
                enumerator = Activator.CreateInstance(Type.GetTypeFromCLSID(new Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")));
                while (!disposed)
                {
                    if (!enabled)
                    {
                        if (capture != null) { capture.Dispose(); capture = null; Console.Error.WriteLine("[spectrum] stopped"); }
                        wake.WaitOne(250); continue;
                    }
                    long now = clock.ElapsedMilliseconds;
                    try
                    {
                        if (capture == null && now >= retry) { capture = new WasapiLoopback((IMMDeviceEnumerator)enumerator); lastSample = -1000; nextDevice = now + 500; lastError = null; }
                        if (capture != null)
                        {
                            if (now >= nextDevice) {
                                nextDevice = now + 500;
                                if (WasapiLoopback.DefaultId((IMMDeviceEnumerator)enumerator) != capture.DeviceId) { capture.Dispose(); capture = null; continue; }
                            }
                            if (capture.Drain()) lastSample = now;
                        }
                        double frameNow = clock.Elapsed.TotalMilliseconds;
                        if (frameNow >= nextFrame)
                        {
                            nextFrame = Math.Max(nextFrame + 1000.0 / 35, frameNow + 25);
                            Publish(capture != null && now - lastSample < 60 ? capture.Analyzer.ReadBands() : new float[SpectrumAnalyzer.BandCount], capture);
                        }
                    }
                    catch (Exception error)
                    {
                        string detail = error.GetType().Name + " 0x" + error.HResult.ToString("X8");
                        if (detail != lastError) { Console.Error.WriteLine("[spectrum] " + detail); lastError = detail; }
                        if (capture != null) { capture.Dispose(); capture = null; }
                        Publish(new float[SpectrumAnalyzer.BandCount]); retry = now + 1000;
                    }
                    int wait = (int)Math.Max(1, Math.Min(30, Math.Ceiling(nextFrame - clock.Elapsed.TotalMilliseconds)));
                    if (capture != null) WaitHandle.WaitAny(new WaitHandle[] { wake, capture.DataReady }, wait);
                    else wake.WaitOne(wait);
                }
            }
            finally { if (capture != null) capture.Dispose(); if (enumerator != null) Marshal.ReleaseComObject(enumerator); }
        }
        public void Dispose()
        {
            disposed = true; enabled = false; wake.Set(); output.Set();
            worker.Join(1500); writer.Join(500);
        }
    }
}
