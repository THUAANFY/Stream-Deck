using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;

namespace UsbDeck.VolumeHelper
{
    internal static class KeyboardInput
    {
        [StructLayout(LayoutKind.Sequential)] private struct MouseInput
        {
            public int x, y; public uint data, flags, time; public UIntPtr extra;
        }
        [StructLayout(LayoutKind.Sequential)] private struct KeyInput
        {
            public ushort key, scan; public uint flags, time; public UIntPtr extra;
        }
        [StructLayout(LayoutKind.Sequential)] private struct HardwareInput
        {
            public uint message; public ushort low, high;
        }
        [StructLayout(LayoutKind.Explicit)] private struct InputUnion
        {
            [FieldOffset(0)] public MouseInput mouse;
            [FieldOffset(0)] public KeyInput keyboard;
            [FieldOffset(0)] public HardwareInput hardware;
        }
        [StructLayout(LayoutKind.Sequential)] private struct Input
        {
            public uint type; public InputUnion value;
        }
        [DllImport("user32.dll", SetLastError = true)] private static extern uint SendInput(uint count, Input[] inputs, int size);
        [DllImport("user32.dll")] private static extern short GetAsyncKeyState(int key);

        private static ushort MainKey(string key)
        {
            if (key.Length == 1 && ((key[0] >= 'A' && key[0] <= 'Z') || (key[0] >= '0' && key[0] <= '9'))) return key[0];
            int function;
            if (key.StartsWith("F") && Int32.TryParse(key.Substring(1), out function) && function >= 1 && function <= 12 && key == "F" + function) return (ushort)(0x6F + function);
            var keys = new Dictionary<string, ushort> {
                {"Backspace", 0x08}, {"Tab", 0x09}, {"Enter", 0x0D}, {"Escape", 0x1B}, {"Space", 0x20},
                {"PageUp", 0x21}, {"PageDown", 0x22}, {"End", 0x23}, {"Home", 0x24},
                {"ArrowLeft", 0x25}, {"ArrowUp", 0x26}, {"ArrowRight", 0x27}, {"ArrowDown", 0x28},
                {"Insert", 0x2D}, {"Delete", 0x2E}
            };
            ushort value;
            if (!keys.TryGetValue(key, out value)) throw new ArgumentException("Phím chính không hợp lệ.");
            return value;
        }

        private static Input Event(ushort key, bool release)
        {
            bool extended = key == 0x5B || (key >= 0x21 && key <= 0x28) || key == 0x2D || key == 0x2E;
            return new Input { type = 1, value = new InputUnion {
                keyboard = new KeyInput { key = key, flags = (extended ? 1u : 0u) | (release ? 2u : 0u) }
            } };
        }

        public static void Send(object main, object modifiers)
        {
            var key = main as string;
            var raw = modifiers as object[];
            if (String.IsNullOrEmpty(key) || raw == null || raw.Length > 4) throw new ArgumentException("Tổ hợp phím không hợp lệ.");
            var names = new HashSet<string>();
            foreach (var value in raw)
            {
                string name = value as string;
                if (name == null || (name != "Ctrl" && name != "Shift" && name != "Alt" && name != "Win") || !names.Add(name))
                    throw new ArgumentException("Phím bổ trợ không hợp lệ.");
            }
            if (key == "Delete" && names.Contains("Ctrl") && names.Contains("Alt"))
                throw new ArgumentException("Windows không hỗ trợ gửi Ctrl + Alt + Delete bằng SendInput.");
            ushort primary = MainKey(key);
            // Do not disturb keys that the user is physically holding, or accidentally add a modifier.
            foreach (int held in new int[] { 0x10, 0x11, 0x12, 0x5B, 0x5C, primary })
                if ((GetAsyncKeyState(held) & 0x8000) != 0) throw new InvalidOperationException("Thả các phím đang giữ trên bàn phím Windows rồi thử lại.");
            var pressed = new List<ushort>();
            if (names.Contains("Ctrl")) pressed.Add(0x11);
            if (names.Contains("Shift")) pressed.Add(0x10);
            if (names.Contains("Alt")) pressed.Add(0x12);
            if (names.Contains("Win")) pressed.Add(0x5B);
            pressed.Add(primary);
            var events = new List<Input>();
            foreach (ushort value in pressed) events.Add(Event(value, false));
            for (int i = pressed.Count - 1; i >= 0; i--) events.Add(Event(pressed[i], true));
            uint sent = SendInput((uint)events.Count, events.ToArray(), Marshal.SizeOf(typeof(Input)));
            if (sent != events.Count)
            {
                var release = new List<Input>();
                for (int i = pressed.Count - 1; i >= 0; i--) release.Add(Event(pressed[i], true));
                SendInput((uint)release.Count, release.ToArray(), Marshal.SizeOf(typeof(Input)));
                throw new InvalidOperationException("Không gửi đủ phím tới cửa sổ hiện tại. Kiểm tra quyền quản trị của cửa sổ đích.");
            }
        }
    }
}
