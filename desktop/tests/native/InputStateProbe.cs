using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;
using System.Web.Script.Serialization;

// Read-only diagnostic. Never calls a mute/volume setter or a device-enable API.
internal static class InputStateProbe
{
    public static void Main() {
        object owner = null; Devices devices = null;
        var rows = new List<object>();
        try {
            owner = Activator.CreateInstance(Type.GetTypeFromCLSID(new Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")));
            Marshal.ThrowExceptionForHR(((Enumerator)owner).EnumAudioEndpoints(1, 1, out devices));
            uint count; Marshal.ThrowExceptionForHR(devices.GetCount(out count));
            for (uint i = 0; i < count; i++) {
                Device device = null; object activated = null; string id = "";
                try {
                    Marshal.ThrowExceptionForHR(devices.Item(i, out device));
                    Marshal.ThrowExceptionForHR(device.GetId(out id));
                    Guid iid = typeof(Volume).GUID;
                    Marshal.ThrowExceptionForHR(device.Activate(ref iid, 23, IntPtr.Zero, out activated));
                    bool muted; Marshal.ThrowExceptionForHR(((Volume)activated).GetMute(out muted));
                    rows.Add(new { id = id, muted = muted });
                } catch (Exception error) { rows.Add(new { id = id, error = error.GetType().Name }); }
                finally { if (activated != null) Marshal.ReleaseComObject(activated); if (device != null) Marshal.ReleaseComObject(device); }
            }
            Console.WriteLine(new JavaScriptSerializer().Serialize(new { microphones = rows }));
        } finally { if (devices != null) Marshal.ReleaseComObject(devices); if (owner != null) Marshal.ReleaseComObject(owner); }
    }
    [ComImport, Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface Enumerator { [PreserveSig] int EnumAudioEndpoints(int flow, uint mask, out Devices devices); }
    [ComImport, Guid("0BD7A1BE-7A1A-44DB-8397-CC5392387B5E"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface Devices { [PreserveSig] int GetCount(out uint count); [PreserveSig] int Item(uint index, out Device device); }
    [ComImport, Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface Device {
        [PreserveSig] int Activate(ref Guid iid, uint context, IntPtr parameters, [MarshalAs(UnmanagedType.IUnknown)] out object value);
        [PreserveSig] int UnusedPropertyStore();
        [PreserveSig] int GetId([MarshalAs(UnmanagedType.LPWStr)] out string id);
    }
    [ComImport, Guid("5CDF2C82-841E-4546-9722-0CF74078229A"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface Volume {
        [PreserveSig] int Unused01(); [PreserveSig] int Unused02(); [PreserveSig] int Unused03();
        [PreserveSig] int Unused04(); [PreserveSig] int Unused05(); [PreserveSig] int Unused06();
        [PreserveSig] int Unused07(); [PreserveSig] int Unused08(); [PreserveSig] int Unused09();
        [PreserveSig] int Unused10(); [PreserveSig] int Unused11(); [PreserveSig] int Unused12();
        [PreserveSig] int GetMute([MarshalAs(UnmanagedType.Bool)] out bool muted);
    }
}
