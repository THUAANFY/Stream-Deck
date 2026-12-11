using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.Threading;
using System.Web.Script.Serialization;

namespace UsbDeck.VolumeHelper
{
    internal static class SystemFeatures
    {
        private static readonly JavaScriptSerializer Json = new JavaScriptSerializer { MaxJsonLength = 8192 };
        private static readonly object output = new object();
        private static string lastMedia;
        private static void Write(object value) { lock (output) { Console.WriteLine(Json.Serialize(value)); } }
        private static void PublishMedia(MediaState state)
        {
            lock (output)
            {
                string snapshot = Json.Serialize(state);
                if (snapshot == lastMedia) return;
                lastMedia = snapshot;
                Console.WriteLine(Json.Serialize(new { type = "media_state", state = state }));
            }
        }

        public static void Run()
        {
            var input = new BlockingCollection<string>(128);
            var reader = new Thread(() => {
                try { string line; while ((line = Console.ReadLine()) != null) input.Add(line); }
                finally { input.CompleteAdding(); }
            }) { IsBackground = true };
            reader.Start();
            using (var media = new MediaWatcher(PublishMedia))
            {
                bool watching = false;
                string lastBrightness = null;
                DateTime nextPoll = DateTime.UtcNow;
                while (!input.IsCompleted)
                {
                    string line;
                    int wait = watching ? Math.Max(0, (int)(nextPoll - DateTime.UtcNow).TotalMilliseconds) : Timeout.Infinite;
                    if (input.TryTake(out line, wait))
                    {
                        string id = null;
                        try
                        {
                            Dictionary<string, object> command;
                            lock (output) { command = Json.DeserializeObject(line) as Dictionary<string, object>; }
                            if (command == null || !command.ContainsKey("type") || !(command["type"] is string)) throw new ArgumentException("Lệnh helper không hợp lệ.");
                            string type = (string)command["type"];
                            if (type == "shutdown") return;
                            if (type == "watch")
                            {
                                if (!command.ContainsKey("enabled") || !(command["enabled"] is bool)) throw new ArgumentException("Trạng thái theo dõi không hợp lệ.");
                                watching = (bool)command["enabled"];
                                media.Watch(watching);
                                nextPoll = DateTime.UtcNow;
                            }
                            else
                            {
                                id = command.ContainsKey("id") ? command["id"] as string : null;
                                if (String.IsNullOrWhiteSpace(id) || id.Length > 128) throw new ArgumentException("Thiếu ID helper.");
                                if (type == "get_media")
                                {
                                    var state = media.Read();
                                    PublishMedia(state);
                                    Write(new { id = id, ok = true, state = state });
                                }
                                else if (type == "get_brightness" || type == "set_brightness")
                                {
                                    int? level = null;
                                    if (type == "set_brightness")
                                    {
                                        if (!command.ContainsKey("level") || !(command["level"] is int) || (int)command["level"] < 0 || (int)command["level"] > 100)
                                            throw new ArgumentException("Độ sáng phải là số nguyên từ 0 đến 100.");
                                        level = (int)command["level"];
                                    }
                                    var state = DisplayBrightness.Read(level);
                                    lock (output) { lastBrightness = Json.Serialize(state); }
                                    Write(new { id = id, ok = true, state = state });
                                }
                                else throw new ArgumentException("Lệnh helper không được hỗ trợ.");
                            }
                        }
                        catch (Exception error)
                        {
                            Write(new { id = id, ok = false, error = Describe(error) });
                        }
                    }
                    if (watching && DateTime.UtcNow >= nextPoll)
                    {
                        try
                        {
                            var state = DisplayBrightness.Read(null);
                            string snapshot;
                            lock (output) { snapshot = Json.Serialize(state); }
                            if (snapshot != lastBrightness) Write(new { type = "brightness_state", state = state });
                            lastBrightness = snapshot;
                        }
                        catch
                        {
                            var state = new BrightnessState { supported = false, monitor = "Màn hình chính", reason = "Không đọc được độ sáng màn hình chính." };
                            string snapshot;
                            lock (output) { snapshot = Json.Serialize(state); }
                            if (snapshot != lastBrightness) Write(new { type = "brightness_state", state = state });
                            lastBrightness = snapshot;
                        }
                        nextPoll = DateTime.UtcNow.AddSeconds(2);
                    }
                }
            }
        }

        private static string Describe(Exception error)
        {
            return error is ArgumentException || error is InvalidOperationException ? error.Message : "Không truy cập được màn hình Windows. Kiểm tra WMI/DDC/CI.";
        }
    }
}
