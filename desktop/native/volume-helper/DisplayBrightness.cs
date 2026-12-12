using System;
using System.Management;
using System.Runtime.InteropServices;
using System.Text.RegularExpressions;

namespace UsbDeck.VolumeHelper
{
    internal sealed class BrightnessState
    {
        public bool supported { get; set; }
        public int? level { get; set; }
        public string monitor { get; set; }
        public string reason { get; set; }
    }

    internal static class DisplayBrightness
    {
        private const string Unsupported = "Màn hình này không hỗ trợ chỉnh độ sáng";
        private static string namedInstance, friendlyName;

        // Each operation resolves the current primary display. Never use an arbitrary WMI panel.
        public static BrightnessState Read(int? requested)
        {
            if (requested.HasValue && (requested.Value < 0 || requested.Value > 100))
                throw new ArgumentException("Độ sáng phải là số nguyên từ 0 đến 100.");
            IntPtr primary = MonitorFromPoint(new Point(), 1);
            var info = new MonitorInfo { cbSize = Marshal.SizeOf(typeof(MonitorInfo)) };
            if (primary == IntPtr.Zero || !GetMonitorInfo(primary, ref info))
                throw new InvalidOperationException("Không xác định được màn hình chính Windows.");
            string name = info.device;
            string instance = null;
            for (uint index = 0; index < 16; index++)
            {
                var device = new DisplayDevice { cb = Marshal.SizeOf(typeof(DisplayDevice)) };
                if (!EnumDisplayDevices(info.device, index, ref device, 1)) break;
                if ((device.flags & 1) == 0) continue; // only the active monitor on this adapter
                name = String.IsNullOrWhiteSpace(device.description) ? name : device.description;
                instance = Normalize(device.id);
                break;
            }
            BrightnessState state;
            if (instance != null && TryWmi(instance, name, requested, out state)) return state;

            uint count;
            if (!GetNumberOfPhysicalMonitorsFromHMONITOR(primary, out count)) return ReadFailure(name, requested, Marshal.GetLastWin32Error());
            if (count == 0) return Unavailable(name, requested);
            if (count > 16) throw new InvalidOperationException("Số màn hình vật lý không hợp lệ.");
            var monitors = new PhysicalMonitor[count];
            if (!GetPhysicalMonitorsFromHMONITOR(primary, count, monitors)) return ReadFailure(name, requested, Marshal.GetLastWin32Error());
            try
            {
                // The first physical monitor of the primary logical display is the default target.
                var physical = monitors[0];
                if (!String.IsNullOrWhiteSpace(physical.description)) name = physical.description;
                uint min, current, max, code;
                bool highLevel = GetMonitorBrightness(physical.handle, out min, out current, out max);
                if (!highLevel)
                {
                    min = 0;
                    if (!GetVCPFeatureAndVCPFeatureReply(physical.handle, 0x10, out code, out current, out max))
                        return ReadFailure(name, requested, Marshal.GetLastWin32Error());
                }
                if (max <= min || current < min || current > max) throw new InvalidOperationException("Màn hình trả về mức độ sáng không hợp lệ.");
                if (requested.HasValue)
                {
                    uint target = min + (uint)Math.Round((max - min) * requested.Value / 100.0);
                    bool applied = highLevel ? SetMonitorBrightness(physical.handle, target) : SetVCPFeature(physical.handle, 0x10, target);
                    if (!applied) throw new InvalidOperationException("Màn hình từ chối chỉnh độ sáng. Kiểm tra DDC/CI.");
                    // Read hardware back; a successful write alone is not a reported brightness level.
                    bool read = highLevel ? GetMonitorBrightness(physical.handle, out min, out current, out max)
                        : GetVCPFeatureAndVCPFeatureReply(physical.handle, 0x10, out code, out current, out max);
                    if (!read || max <= min || current < min || current > max)
                        throw new InvalidOperationException("Không đọc lại được độ sáng màn hình.");
                }
                return new BrightnessState { supported = true, level = (int)Math.Round((current - min) * 100.0 / (max - min)), monitor = name };
            }
            finally { DestroyPhysicalMonitors(count, monitors); }
        }

        private static BrightnessState ReadFailure(string name, int? requested, int code)
        {
            // Only explicit unsupported replies are a hardware limitation. I2C/driver faults are errors.
            uint status = unchecked((uint)code);
            if (code == 50 || code == 120 || status == 0xC0262580 || status == 0xC0262584 ||
                status == 0xC01E0580 || status == 0xC01E0584) return Unavailable(name, requested);
            throw new InvalidOperationException("Không đọc được độ sáng qua DDC/CI (0x" + status.ToString("X8") + ").");
        }

        private static BrightnessState Unavailable(string name, int? requested)
        {
            if (requested.HasValue) throw new InvalidOperationException(Unsupported);
            return new BrightnessState { supported = false, level = null, monitor = name, reason = Unsupported };
        }

        private static string Normalize(string id)
        {
            if (String.IsNullOrWhiteSpace(id)) return null;
            id = id.Replace("\\\\?\\", "").Replace('#', '\\');
            var parts = id.Split('\\');
            if (parts.Length < 3) return null;
            return Regex.Replace(String.Join("\\", parts, 0, 3), @"_\d+$", "");
        }

        private static ManagementObjectSearcher Query(string wql)
        {
            return new ManagementObjectSearcher(new ManagementScope(@"root\wmi"), new ObjectQuery(wql),
                new EnumerationOptions { Timeout = TimeSpan.FromSeconds(2), ReturnImmediately = false });
        }

        private static bool TryWmi(string primaryInstance, string name, int? requested, out BrightnessState state)
        {
            state = null;
            string matched = null;
            int level = -1;
            byte[] levels = null;
            // Drivers without the WMI classes are normal for external displays.
            try
            {
                using (var searcher = Query("SELECT * FROM WmiMonitorBrightness"))
                using (var rows = searcher.Get())
                foreach (ManagementObject row in rows)
                using (row)
                {
                    if (!Convert.ToBoolean(row["Active"]) || !String.Equals(primaryInstance, Normalize((string)row["InstanceName"]), StringComparison.OrdinalIgnoreCase)) continue;
                    matched = (string)row["InstanceName"];
                    level = Convert.ToInt32(row["CurrentBrightness"]);
                    levels = row["Level"] as byte[];
                    break;
                }
            }
            catch (ManagementException error)
            {
                if (error.ErrorCode == ManagementStatus.InvalidClass || error.ErrorCode == ManagementStatus.NotFound) return false;
                throw new InvalidOperationException("Không đọc được độ sáng qua WMI.", error);
            }
            catch (UnauthorizedAccessException error) { throw new InvalidOperationException("Windows từ chối quyền đọc độ sáng WMI.", error); }
            if (matched == null) return false;
            if (level < 0 || level > 100)
                throw new InvalidOperationException("WMI tr? v? m?c ?? s?ng kh?ng h?p l?.");
            if (namedInstance != matched)
            {
                namedInstance = matched;
                friendlyName = name;
                try
                {
                    using (var searcher = Query("SELECT * FROM WmiMonitorID"))
                    using (var rows = searcher.Get())
                    foreach (ManagementObject row in rows)
                    using (row)
                    {
                        if (!String.Equals(primaryInstance, Normalize(row["InstanceName"] as string), StringComparison.OrdinalIgnoreCase)) continue;
                        var characters = row["UserFriendlyName"] as ushort[];
                        if (characters == null) break;
                        var label = new System.Text.StringBuilder();
                        foreach (ushort character in characters) if (character != 0) label.Append((char)character);
                        if (label.Length > 0) friendlyName = label.ToString();
                        break;
                    }
                }
                catch (ManagementException) { }
                catch (UnauthorizedAccessException) { }
            }
            name = friendlyName;
            if (requested.HasValue)
            {
                int target = requested.Value;
                // Some integrated panels expose discrete brightness levels only.
                if (levels != null && levels.Length > 0)
                {
                    target = levels[0];
                    foreach (byte candidate in levels)
                        if (Math.Abs(candidate - requested.Value) < Math.Abs(target - requested.Value)) target = candidate;
                }
                bool found = false;
                using (var searcher = Query("SELECT * FROM WmiMonitorBrightnessMethods"))
                using (var rows = searcher.Get())
                foreach (ManagementObject row in rows)
                using (row)
                {
                    if (!String.Equals(matched, row["InstanceName"] as string, StringComparison.OrdinalIgnoreCase)) continue;
                    uint result = Convert.ToUInt32(row.InvokeMethod("WmiSetBrightness", new object[] { (uint)0, (byte)target }));
                    if (result != 0) throw new InvalidOperationException("Màn hình từ chối chỉnh độ sáng.");
                    found = true;
                    break;
                }
                if (!found) throw new InvalidOperationException(Unsupported);
                BrightnessState actual;
                if (!TryWmi(primaryInstance, name, null, out actual)) throw new InvalidOperationException("Không đọc lại được độ sáng màn hình.");
                state = actual;
                return true;
            }
            state = new BrightnessState { supported = true, level = level, monitor = name };
            return true;
        }

        [StructLayout(LayoutKind.Sequential)] private struct Point { public int x, y; }
        [StructLayout(LayoutKind.Sequential)] private struct Rect { public int left, top, right, bottom; }
        [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)] private struct MonitorInfo
        { public int cbSize; public Rect monitor, work; public uint flags; [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 32)] public string device; }
        [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)] private struct DisplayDevice
        {
            public int cb;
            [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 32)] public string device;
            [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 128)] public string description;
            public uint flags;
            [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 128)] public string id;
            [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 128)] public string key;
        }
        [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)] private struct PhysicalMonitor
        { public IntPtr handle; [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 128)] public string description; }
        [DllImport("user32.dll")] private static extern IntPtr MonitorFromPoint(Point point, uint flags);
        [DllImport("user32.dll", CharSet = CharSet.Unicode)] private static extern bool GetMonitorInfo(IntPtr monitor, ref MonitorInfo info);
        [DllImport("user32.dll", CharSet = CharSet.Unicode)] private static extern bool EnumDisplayDevices(string device, uint index, ref DisplayDevice info, uint flags);
        [DllImport("dxva2.dll", SetLastError = true)] private static extern bool GetNumberOfPhysicalMonitorsFromHMONITOR(IntPtr monitor, out uint count);
        [DllImport("dxva2.dll", CharSet = CharSet.Unicode, SetLastError = true)] private static extern bool GetPhysicalMonitorsFromHMONITOR(IntPtr monitor, uint count, [Out] PhysicalMonitor[] monitors);
        [DllImport("dxva2.dll", SetLastError = true)] private static extern bool DestroyPhysicalMonitors(uint count, [In] PhysicalMonitor[] monitors);
        [DllImport("dxva2.dll", SetLastError = true)] private static extern bool GetMonitorBrightness(IntPtr monitor, out uint min, out uint current, out uint max);
        [DllImport("dxva2.dll", SetLastError = true)] private static extern bool SetMonitorBrightness(IntPtr monitor, uint value);
        [DllImport("dxva2.dll", SetLastError = true)] private static extern bool GetVCPFeatureAndVCPFeatureReply(IntPtr monitor, byte feature, out uint type, out uint current, out uint max);
        [DllImport("dxva2.dll", SetLastError = true)] private static extern bool SetVCPFeature(IntPtr monitor, byte feature, uint value);
    }
}
