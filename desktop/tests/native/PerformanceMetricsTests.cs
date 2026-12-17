using System;
using System.Collections.Generic;
using UsbDeck.VolumeHelper;

internal static class PerformanceMetricsTests
{
    private static PdhMetric.Item Item(string low, int engine, double value, int physical = 0) {
        return new PdhMetric.Item { Name = "pid_1_luid_0x00000000_0x" + low + "_phys_" + physical + "_eng_" + engine + "_engtype_3D", Value = value };
    }
    private static void Check(bool condition) { if (!condition) throw new Exception("Assertion failed"); }
    public static void Main() {
        var adapters = new List<GpuMetrics.Adapter> {
            new GpuMetrics.Adapter { Id = "00000000_00000001", Name = "Integrated" },
            new GpuMetrics.Adapter { Id = "00000000_00000002", Name = "Discrete" },
            new GpuMetrics.Adapter { Id = "00000000_00000003", Name = "Unmapped" },
            new GpuMetrics.Adapter { Id = "00000000_00000004", Name = "Software", Software = true }
        };
        var samples = new List<PdhMetric.Item> { Item("1", 0, 20), Item("1", 0, 30), Item("1", 1, 80), Item("2", 0, 0), Item("5", 0, 10) };
        var rows = GpuMetrics.Aggregate(adapters, samples);
        Check(rows.Count == 4);
        var first = (Dictionary<string, object>)rows[0];
        Check((double)first["usage"] == 80 && (string)first["name"] == "Integrated");
        Check((double)((Dictionary<string, object>)rows[1])["usage"] == 0);
        Check(((Dictionary<string, object>)rows[2])["usage"] == null);
        Check((string)((Dictionary<string, object>)rows[3])["status"] == "unavailable");
        samples.Add(Item("1", 2, 90, 1));
        Check(((Dictionary<string, object>)GpuMetrics.Aggregate(adapters, samples)[0])["usage"] == null);
        Console.WriteLine("PERFORMANCE_AGGREGATION_PASS");
    }
}
