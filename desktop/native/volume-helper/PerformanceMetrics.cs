using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Text.RegularExpressions;
using System.Threading;
using System.Web.Script.Serialization;

namespace UsbDeck.VolumeHelper
{
    internal static class PerformanceMetrics
    {
        internal static long Now() { return (DateTime.UtcNow.Ticks - 621355968000000000L) / 10000; }
        internal static Dictionary<string, object> Metric(string status, string reason = null)
        { return new Dictionary<string, object> { { "status", status }, { "reason", reason } }; }

        private sealed class Worker : IDisposable
        {
            private readonly object gate = new object();
            private readonly ManualResetEvent stop = new ManualResetEvent(false);
            private Dictionary<string, object> value;
            private long started, sampled;
            private readonly int staleAfter;
            private readonly string name;
            public Worker(string name, int interval, int staleAfter, Func<Dictionary<string, object>> read, Action cleanup = null)
            {
                this.name = name; this.staleAfter = staleAfter;
                value = Metric("loading"); value["sampleId"] = 0L; value["sampledAtMs"] = 0L;
                new Thread(() => {
                    long sequence = 0;
                    try {
                        do {
                            lock (gate) { started = Now(); }
                            Dictionary<string, object> next;
                            try { next = read(); }
                            catch (Exception error) {
                                Console.Error.WriteLine("[performance " + name + "] " + error.GetType().Name);
                                next = Metric("unavailable", "Không đọc được " + name + " Windows");
                            }
                            long at = Now(); next["sampleId"] = ++sequence; next["sampledAtMs"] = at;
                            lock (gate) { value = next; sampled = at; started = 0; }
                        } while (!stop.WaitOne(interval));
                    } finally { if (cleanup != null) cleanup(); }
                }) { IsBackground = true, Name = "USB Deck " + name }.Start();
            }
            public Dictionary<string, object> Read()
            {
                lock (gate) {
                    long now = Now();
                    if ((started > 0 && now - started > staleAfter) || (sampled > 0 && now - sampled > staleAfter)) {
                        var missing = Metric("unavailable", "Quá thời gian đọc " + name);
                        missing["sampleId"] = value["sampleId"]; missing["sampledAtMs"] = value["sampledAtMs"];
                        return missing;
                    }
                    return new Dictionary<string, object>(value);
                }
            }
            public void Dispose() { stop.Set(); } // Each background worker owns/disposes its native handles.
        }

        public static void Run()
        {
            var json = new JavaScriptSerializer { MaxJsonLength = 65536 };
            var commands = new BlockingCollection<string>(32);
            new Thread(() => {
                try { string line; while ((line = Console.ReadLine()) != null) commands.Add(line); }
                finally { commands.CompleteAdding(); }
            }) { IsBackground = true }.Start();
            bool enabled = false;
            Worker cpu = null, gpu = null, ram = null, disks = null;
            var cpuReader = new CpuMetrics(); var gpuReader = new GpuMetrics();
            string stream = Guid.NewGuid().ToString("N"); long sequence = 0;
            DateTime next = DateTime.UtcNow;
            try {
                while (!commands.IsCompleted) {
                    string line;
                    int wait = enabled ? Math.Max(0, (int)(next - DateTime.UtcNow).TotalMilliseconds) : Timeout.Infinite;
                    if (commands.TryTake(out line, wait)) {
                        var command = json.DeserializeObject(line) as Dictionary<string, object>;
                        if (command == null || !command.ContainsKey("type")) continue;
                        if ((string)command["type"] == "shutdown") return;
                        if ((string)command["type"] == "watch" && command.ContainsKey("enabled") && command["enabled"] is bool) {
                            enabled = (bool)command["enabled"];
                            if (!enabled) return; // Subscription owner stops this optional helper process.
                            if (cpu == null) {
                                cpu = new Worker("CPU", 1000, 3500, cpuReader.Read, cpuReader.Dispose);
                                gpu = new Worker("GPU", 1000, 3500, gpuReader.Read, gpuReader.Dispose);
                                ram = new Worker("RAM", 1000, 3500, ReadRam);
                                disks = new Worker("ổ đĩa", 30000, 65000, ReadDisks);
                            }
                            next = DateTime.UtcNow;
                        }
                    }
                    if (enabled && DateTime.UtcNow >= next) {
                        next = DateTime.UtcNow.AddSeconds(1);
                        Console.WriteLine(json.Serialize(new { type = "performance", streamId = stream, sequence = ++sequence,
                            sampledAtMs = Now(), cpu = cpu.Read(), gpu = gpu.Read(), ram = ram.Read(), disks = disks.Read() }));
                    }
                }
            } finally {
                if (cpu != null) cpu.Dispose(); if (gpu != null) gpu.Dispose();
                if (ram != null) ram.Dispose(); if (disks != null) disks.Dispose();
            }
        }

        private static Dictionary<string, object> ReadRam()
        {
            var memory = new MemoryStatus { Length = (uint)Marshal.SizeOf(typeof(MemoryStatus)) };
            if (!GlobalMemoryStatusEx(ref memory) || memory.TotalPhysical == 0 || memory.AvailablePhysical > memory.TotalPhysical)
                throw new InvalidOperationException("GlobalMemoryStatusEx failed");
            var result = Metric("ready"); result["totalBytes"] = memory.TotalPhysical;
            result["usedBytes"] = memory.TotalPhysical - memory.AvailablePhysical;
            return result;
        }
        private static Dictionary<string, object> ReadDisks()
        {
            var items = new List<object>();
            foreach (var drive in DriveInfo.GetDrives().OrderBy(value => value.Name)) {
                if (drive.DriveType != DriveType.Fixed) continue;
                var row = Metric("ready"); row["id"] = drive.Name.TrimEnd('\\');
                try {
                    if (!drive.IsReady || drive.TotalSize <= 0) throw new IOException();
                    row["totalBytes"] = drive.TotalSize; row["usedBytes"] = drive.TotalSize - drive.TotalFreeSpace;
                } catch { row["status"] = "unavailable"; row["reason"] = "Không đọc được ổ đĩa"; }
                items.Add(row);
            }
            var result = Metric(items.Count == 0 ? "unavailable" : "ready", items.Count == 0 ? "Không có ổ cố định" : null);
            result["items"] = items; return result;
        }
        [StructLayout(LayoutKind.Sequential)] private struct MemoryStatus {
            public uint Length, Load;
            public ulong TotalPhysical, AvailablePhysical, TotalPageFile, AvailablePageFile, TotalVirtual, AvailableVirtual, AvailableExtended;
        }
        [DllImport("kernel32.dll", SetLastError = true)] [return: MarshalAs(UnmanagedType.Bool)]
        private static extern bool GlobalMemoryStatusEx(ref MemoryStatus status);
    }

    internal sealed class CpuMetrics : IDisposable
    {
        private PdhMetric counter;
        public Dictionary<string, object> Read()
        {
            if (counter == null) {
                try { counter = new PdhMetric(@"\Processor Information(_Total)\% Processor Utility"); }
                catch { counter = new PdhMetric(@"\Processor(_Total)\% Processor Time"); }
            }
            double? usage = counter.Read();
            var result = PerformanceMetrics.Metric(usage.HasValue ? "ready" : "loading");
            result["usage"] = usage; return result;
        }
        public void Dispose() { if (counter != null) counter.Dispose(); }
    }

    internal sealed class PdhMetric : IDisposable
    {
        private IntPtr query, counter;
        private bool primed;
        internal sealed class Item { public string Name; public double Value; }
        [StructLayout(LayoutKind.Sequential)] private struct Value { public uint Status; public double Number; }
        [StructLayout(LayoutKind.Sequential)] private struct ArrayItem { public IntPtr Name; public Value Value; }
        public PdhMetric(string path)
        {
            try { Check(Open(null, IntPtr.Zero, out query)); Check(Add(query, path, IntPtr.Zero, out counter)); }
            catch { Dispose(); throw; }
        }
        private bool Collect()
        {
            Check(CollectData(query));
            if (!primed) { primed = true; return false; }
            return true;
        }
        public double? Read()
        {
            if (!Collect()) return null;
            Value value; uint type;
            Check(Formatted(counter, 0x200, out type, out value));
            if (value.Status > 1 || Double.IsNaN(value.Number) || Double.IsInfinity(value.Number)) throw new InvalidOperationException("Invalid PDH sample");
            return Math.Max(0, Math.Min(100, value.Number));
        }
        public List<Item> ReadArray()
        {
            if (!Collect()) return null;
            for (int attempt = 0; attempt < 3; attempt++) {
                uint size = 0, count;
                uint code = FormattedArray(counter, 0x200 | 0x8000, ref size, out count, IntPtr.Zero);
                if (code == 0 && size == 0) return new List<Item>();
                if (code != 0x800007D2 || size == 0 || size > 8 * 1024 * 1024) Check(code);
                if (size == 0 || size > 8 * 1024 * 1024) throw new InvalidOperationException("Invalid PDH buffer");
                IntPtr buffer = Marshal.AllocHGlobal((int)size);
                try {
                    code = FormattedArray(counter, 0x200 | 0x8000, ref size, out count, buffer);
                    if (code == 0x800007D2) continue; // The instance set changed while allocating.
                    Check(code);
                    int stride = Marshal.SizeOf(typeof(ArrayItem));
                    if (count > size / stride) throw new InvalidOperationException("Invalid PDH item count");
                    var result = new List<Item>();
                    for (uint i = 0; i < count; i++) {
                        var item = (ArrayItem)Marshal.PtrToStructure(IntPtr.Add(buffer, checked((int)i * stride)), typeof(ArrayItem));
                        if (item.Value.Status <= 1 && !Double.IsNaN(item.Value.Number) && !Double.IsInfinity(item.Value.Number))
                            result.Add(new Item { Name = Marshal.PtrToStringUni(item.Name), Value = Math.Max(0, item.Value.Number) });
                    }
                    return result;
                } finally { Marshal.FreeHGlobal(buffer); }
            }
            throw new InvalidOperationException("GPU instances are changing");
        }
        private static void Check(uint code) { if (code != 0) throw new InvalidOperationException("PDH 0x" + code.ToString("X8")); }
        public void Dispose() { if (query != IntPtr.Zero) { Close(query); query = IntPtr.Zero; } }
        [DllImport("pdh.dll", EntryPoint = "PdhOpenQueryW", CharSet = CharSet.Unicode)] private static extern uint Open(string file, IntPtr user, out IntPtr query);
        [DllImport("pdh.dll", EntryPoint = "PdhAddEnglishCounterW", CharSet = CharSet.Unicode)] private static extern uint Add(IntPtr query, string path, IntPtr user, out IntPtr counter);
        [DllImport("pdh.dll", EntryPoint = "PdhCollectQueryData")] private static extern uint CollectData(IntPtr query);
        [DllImport("pdh.dll", EntryPoint = "PdhGetFormattedCounterValue")] private static extern uint Formatted(IntPtr counter, uint format, out uint type, out Value value);
        [DllImport("pdh.dll", EntryPoint = "PdhGetFormattedCounterArrayW")] private static extern uint FormattedArray(IntPtr counter, uint format, ref uint size, out uint count, IntPtr buffer);
        [DllImport("pdh.dll", EntryPoint = "PdhCloseQuery")] private static extern uint Close(IntPtr query);
    }

    internal sealed class GpuMetrics : IDisposable
    {
        internal sealed class Adapter { public string Id, Name; public bool Software; }
        private PdhMetric counter;
        private List<Adapter> adapters;
        private DateTime nextInventory;
        private static readonly Regex Instance = new Regex(@"_luid_0x([0-9a-f]+)_0x([0-9a-f]+)_phys_(\d+)_eng_(\d+)_", RegexOptions.IgnoreCase | RegexOptions.CultureInvariant);
        internal static string Luid(uint high, uint low) { return high.ToString("x8") + "_" + low.ToString("x8"); }
        internal static List<object> Aggregate(List<Adapter> adapters, List<PdhMetric.Item> samples)
        {
            var engines = new Dictionary<string, Dictionary<string, double>>();
            var physical = new Dictionary<string, HashSet<string>>();
            foreach (var sample in samples) {
                var match = Instance.Match(sample.Name ?? "");
                if (!match.Success) continue;
                string id = Luid(Convert.ToUInt32(match.Groups[1].Value, 16), Convert.ToUInt32(match.Groups[2].Value, 16));
                Dictionary<string, double> group;
                if (!engines.TryGetValue(id, out group)) { group = new Dictionary<string, double>(); engines[id] = group; physical[id] = new HashSet<string>(); }
                physical[id].Add(match.Groups[3].Value);
                string engine = match.Groups[3].Value + ":" + match.Groups[4].Value;
                double previous; group.TryGetValue(engine, out previous); group[engine] = previous + sample.Value;
            }
            var result = new List<object>();
            foreach (var adapter in adapters.Where(value => !value.Software)) {
                Dictionary<string, double> group;
                bool mapped = engines.TryGetValue(adapter.Id, out group) && physical[adapter.Id].Count == 1 && physical[adapter.Id].Contains("0");
                var row = PerformanceMetrics.Metric(mapped ? "ready" : "unavailable", mapped ? null : "Không ánh xạ được bộ đếm GPU vật lý");
                row["id"] = adapter.Id; row["name"] = adapter.Name;
                row["usage"] = mapped ? (object)Math.Min(100, group.Values.Max()) : null;
                result.Add(row);
            }
            foreach (string unknown in engines.Keys.Where(id => !adapters.Any(adapter => adapter.Id == id))) {
                var row = PerformanceMetrics.Metric("unavailable", "Không ánh xạ được LUID sang tên GPU");
                row["id"] = unknown; row["name"] = "GPU chưa xác định"; row["usage"] = null; result.Add(row);
            }
            return result;
        }
        public Dictionary<string, object> Read()
        {
            if (adapters == null || DateTime.UtcNow >= nextInventory) { adapters = Enumerate(); nextInventory = DateTime.UtcNow.AddSeconds(30); }
            if (counter == null) counter = new PdhMetric(@"\GPU Engine(*)\Utilization Percentage");
            var samples = counter.ReadArray();
            List<object> items;
            if (samples == null) items = adapters.Where(value => !value.Software).Select(adapter => {
                var row = PerformanceMetrics.Metric("loading"); row["id"] = adapter.Id; row["name"] = adapter.Name; row["usage"] = null; return (object)row;
            }).ToList();
            else items = Aggregate(adapters, samples);
            var result = PerformanceMetrics.Metric(items.Count == 0 ? "unavailable" : samples == null ? "loading" : "ready", items.Count == 0 ? "Không có GPU đọc được" : null);
            result["items"] = items; return result;
        }
        public void Dispose() { if (counter != null) counter.Dispose(); }

        internal static List<Adapter> Enumerate()
        {
            Factory factory = null;
            try {
                Guid iid = typeof(Factory).GUID;
                Marshal.ThrowExceptionForHR(CreateDXGIFactory1(ref iid, out factory));
                var result = new List<Adapter>();
                for (uint i = 0; i < 32; i++) {
                    NativeAdapter adapter;
                    int code = factory.EnumAdapters1(i, out adapter);
                    if (code == unchecked((int)0x887A0002)) break;
                    Marshal.ThrowExceptionForHR(code);
                    try { Description desc; Marshal.ThrowExceptionForHR(adapter.GetDesc1(out desc));
                        result.Add(new Adapter { Id = Luid(unchecked((uint)desc.High), desc.Low), Name = desc.Name.Trim(), Software = (desc.Flags & 2) != 0 });
                    } finally { Marshal.FinalReleaseComObject(adapter); }
                }
                return result;
            } finally { if (factory != null) Marshal.FinalReleaseComObject(factory); }
        }
        [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)] private struct Description {
            [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 128)] public string Name;
            public uint Vendor, Device, Subsystem, Revision;
            public UIntPtr DedicatedVideo, DedicatedSystem, Shared;
            public uint Low; public int High; public uint Flags;
        }
        [DllImport("dxgi.dll")] private static extern int CreateDXGIFactory1(ref Guid iid, out Factory factory);
        [ComImport, Guid("770AAE78-F26F-4DBA-A829-253C83D1B387"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)] private interface Factory {
            [PreserveSig] int SetPrivateData(IntPtr a, uint b, IntPtr c);
            [PreserveSig] int SetPrivateDataInterface(IntPtr a, IntPtr b);
            [PreserveSig] int GetPrivateData(IntPtr a, IntPtr b, IntPtr c);
            [PreserveSig] int GetParent(IntPtr a, IntPtr b);
            [PreserveSig] int EnumAdapters(uint a, IntPtr b);
            [PreserveSig] int MakeWindowAssociation(IntPtr a, uint b);
            [PreserveSig] int GetWindowAssociation(IntPtr a);
            [PreserveSig] int CreateSwapChain(IntPtr a, IntPtr b, IntPtr c);
            [PreserveSig] int CreateSoftwareAdapter(IntPtr a, IntPtr b);
            [PreserveSig] int EnumAdapters1(uint index, out NativeAdapter adapter);
            [PreserveSig] int IsCurrent();
        }
        [ComImport, Guid("29038F61-3839-4626-91FD-086879011A05"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)] private interface NativeAdapter {
            [PreserveSig] int SetPrivateData(IntPtr a, uint b, IntPtr c);
            [PreserveSig] int SetPrivateDataInterface(IntPtr a, IntPtr b);
            [PreserveSig] int GetPrivateData(IntPtr a, IntPtr b, IntPtr c);
            [PreserveSig] int GetParent(IntPtr a, IntPtr b);
            [PreserveSig] int EnumOutputs(uint a, IntPtr b);
            [PreserveSig] int GetDesc(IntPtr a);
            [PreserveSig] int CheckInterfaceSupport(IntPtr a, IntPtr b);
            [PreserveSig] int GetDesc1(out Description description);
        }
    }
}
