using System;
using System.Collections;
using System.Collections.Generic;
using System.Reflection;
using System.Diagnostics;
using System.Web.Script.Serialization;

// Uses the built helper's real capture group without exposing a production device-ID command.
internal static class CaptureAllTests
{
    public static int Main(string[] args)
    {
        var assembly = Assembly.LoadFrom(args[0]);
        var type = assembly.GetType("UsbDeck.VolumeHelper.CaptureEndpoints", true);
        var group = type.GetConstructor(BindingFlags.NonPublic | BindingFlags.Instance, null, Type.EmptyTypes, null).Invoke(null);
        var endpoints = (IEnumerable)type.GetField("endpoints", BindingFlags.NonPublic | BindingFlags.Instance).GetValue(group);
        var previous = new List<Tuple<object,bool>>();
        int resultCode = 0;
        try {
            foreach (var endpoint in endpoints) {
                var state = endpoint.GetType().GetMethod("Read").Invoke(endpoint, null);
                var muted = (bool)state.GetType().GetProperty("muted").GetValue(state, null);
                previous.Add(Tuple.Create(endpoint, muted));
            }
            Console.WriteLine("CAPTURE_ENDPOINT_COUNT=" + previous.Count);
            if (previous.Count == 0) throw new Exception("No recording endpoints");
            if (args.Length > 1 && args[1] == "--write") {
                foreach (bool muted in new[] { true, false }) {
                    type.GetMethod("SetMuted").Invoke(null, new object[] { muted });
                    foreach (var endpoint in endpoints) {
                        var state = endpoint.GetType().GetMethod("Read").Invoke(endpoint, null);
                        if ((bool)state.GetType().GetProperty("muted").GetValue(state, null) != muted)
                            throw new Exception("A recording endpoint did not change");
                    }
                    var aggregate = type.GetMethod("Read").Invoke(null, null);
                    if ((bool)aggregate.GetType().GetProperty("muted").GetValue(aggregate, null) != muted)
                        throw new Exception("Wrong aggregate state");
                    Console.WriteLine("ALL_CAPTURE_MUTE=" + muted);
                }
            }
            if (args.Length == 4 && args[1] == "--run") {
                using (var process = Process.Start(new ProcessStartInfo(args[2], args[3]) { UseShellExecute = false, CreateNoWindow = true })) {
                    if (!process.WaitForExit(300000)) { process.Kill(); throw new Exception("Device test timed out"); }
                    if (process.ExitCode != 0) throw new Exception("Device test process failed");
                }
            }
        } catch (Exception error) { Console.Error.WriteLine(error); resultCode = 1; }
        finally {
            foreach (var saved in previous) {
                try { saved.Item1.GetType().GetMethod("SetMute").Invoke(saved.Item1, new object[] { saved.Item2 }); }
                catch (Exception error) { Console.Error.WriteLine("RESTORE_FAILED " + error.Message); resultCode = 2; }
            }
            ((IDisposable)group).Dispose();
            Console.WriteLine("CAPTURE_RESTORE_DONE");
        }
        return resultCode;
    }
}
