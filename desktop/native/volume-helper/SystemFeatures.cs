using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.Threading;
using System.Web.Script.Serialization;

namespace UsbDeck.VolumeHelper
{
    internal static class SystemFeatures
    {
        private static readonly JavaScriptSerializer Json = new JavaScriptSerializer { MaxJsonLength = 5 * 1024 * 1024 };
        private static readonly object output = new object();
        private static string lastMedia;
        private static long lastMediaSequence = -1;
        private static void Write(object value) { lock (output) { Console.WriteLine(Json.Serialize(value)); } }
        private static void PublishMedia(MediaState state)
        {
            lock (output)
            {
                string snapshot = Json.Serialize(state);
                if (state.sequence <= lastMediaSequence || snapshot == lastMedia) return;
                lastMediaSequence = state.sequence;
                lastMedia = snapshot;
                Console.WriteLine(Json.Serialize(new { type = "media_state", state = state }));
            }
        }

        public static void Run(string feature = "all")
        {
            var input = new BlockingCollection<string>(128);
            var reader = new Thread(() => {
                try { string line; while ((line = Console.ReadLine()) != null) input.Add(line); }
                finally { input.CompleteAdding(); }
            }) { IsBackground = true };
            reader.Start();
            using (var media = feature == "brightness" ? null : new MediaWatcher(PublishMedia))
            {
                bool watching = false;
                string lastBrightness = null;
                DateTime nextPoll = DateTime.UtcNow;
                while (!input.IsCompleted)
                {
                    string line;
                    int wait = watching && feature != "media" ? Math.Max(0, (int)(nextPoll - DateTime.UtcNow).TotalMilliseconds) : Timeout.Infinite;
                    if (input.TryTake(out line, wait))
                    {
                        string id = null;
                        string type = null;
                        try
                        {
                            Dictionary<string, object> command;
                            if (line.Length > 8192) throw new ArgumentException("Lệnh helper quá dài.");
                            lock (output) { command = Json.DeserializeObject(line) as Dictionary<string, object>; }
                            if (command == null || !command.ContainsKey("type") || !(command["type"] is string)) throw new ArgumentException("Lệnh helper không hợp lệ.");
                            type = (string)command["type"];
                            if (type == "shutdown") return;
                            if (type == "watch")
                            {
                                if (!command.ContainsKey("enabled") || !(command["enabled"] is bool)) throw new ArgumentException("Trạng thái theo dõi không hợp lệ.");
                                watching = (bool)command["enabled"];
                                if (media != null) media.Watch(watching);
                                nextPoll = DateTime.UtcNow;
                            }
                            else
                            {
                                id = command.ContainsKey("id") ? command["id"] as string : null;
                                if (String.IsNullOrWhiteSpace(id) || id.Length > 128) throw new ArgumentException("Thiếu ID helper.");
                                if (type == "get_media" && media != null)
                                {
                                    var state = media.Read();
                                    PublishMedia(state);
                                    Write(new { id = id, ok = true, state = state });
                                }
                                else if (type == "media_control" && media != null)
                                {
                                    object action, sessionId;
                                    if (!command.TryGetValue("action", out action) || !(action is string) ||
                                        !command.TryGetValue("sessionId", out sessionId) || !(sessionId is string) ||
                                        String.IsNullOrWhiteSpace((string)sessionId) || ((string)sessionId).Length > 128 ||
                                        ((string)action != "play" && (string)action != "pause" && (string)action != "previous" && (string)action != "next"))
                                        throw new ArgumentException("Lệnh media không hợp lệ.");
                                    var state = media.Execute((string)sessionId, (string)action);
                                    PublishMedia(state);
                                    Write(new { id = id, ok = true, state = state });
                                }
                                else if (feature != "media" && (type == "get_brightness" || type == "set_brightness"))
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
                            string detail = type == "media_control" && !(error is ArgumentException) && !(error is InvalidOperationException)
                                ? "Không điều khiển được media Windows. Hãy thử lại." : Describe(error);
                            Write(new { id = id, ok = false, error = detail });
                            if (type == "media_control" && media != null) PublishMedia(media.Read());
                        }
                    }
                    if (feature != "media" && watching && DateTime.UtcNow >= nextPoll)
                    {
                        try
                        {
                            var state = DisplayBrightness.Read(null);
                            string snapshot;
                            lock (output) { snapshot = Json.Serialize(state); }
                            if (snapshot != lastBrightness) Write(new { type = "brightness_state", state = state });
                            lastBrightness = snapshot;
                        }
                        catch (Exception error)
                        {
                            string detail = Describe(error);
                            if (lastBrightness != "error:" + detail) Write(new { type = "brightness_error", error = detail });
                            lastBrightness = "error:" + detail;
                            Console.Error.WriteLine("brightness read: " + error.GetType().Name);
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
