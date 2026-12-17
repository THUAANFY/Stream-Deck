using System;
using System.Drawing;
using System.Drawing.Imaging;
using System.IO;

namespace UsbDeck.VolumeHelper
{
    internal static class MediaArtwork
    {
        // Base64 plus metadata must fit the existing 5MiB WebSocket envelope.
        internal const int MaxBytes = 3 * 1024 * 1024;

        internal static string Encode(byte[] bytes)
        {
            if (bytes == null || bytes.Length == 0 || bytes.Length > MaxBytes) return null;
            using (var input = new MemoryStream(bytes))
            using (var image = Image.FromStream(input))
            {
                MediaWatcher.Trace("artwork original=" + image.Width + "x" + image.Height + " bytes=" + bytes.Length);
                if (image.Width < 1 || image.Height < 1 || image.Width > 4096 || image.Height > 4096) return null;
                string originalMime = image.RawFormat.Guid == ImageFormat.Png.Guid ? "png"
                    : image.RawFormat.Guid == ImageFormat.Jpeg.Guid ? "jpeg"
                    : image.RawFormat.Guid == ImageFormat.Gif.Guid ? "gif"
                    : image.RawFormat.Guid == ImageFormat.Bmp.Guid ? "bmp" : null;
                return originalMime == null ? null : Result(bytes, originalMime, image.Width, image.Height);
            }
        }

        private static string Result(byte[] bytes, string mime, int width, int height)
        {
            MediaWatcher.Trace("artwork output=" + width + "x" + height + " bytes=" + bytes.Length + " mime=" + mime);
            return "data:image/" + mime + ";base64," + Convert.ToBase64String(bytes);
        }
    }
}
