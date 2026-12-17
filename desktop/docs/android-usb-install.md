# Cài Android từ USB Deck Windows

Windows 1.0.10 có nút **Cài app Android qua USB** cạnh trạng thái kết nối. Bộ cài kèm APK và ADB. Cắm cáp dữ liệu, mở khóa điện thoại, bật USB debugging và chấp nhận khóa máy tính; chọn thiết bị nếu có nhiều điện thoại, rồi bấm **Cài / Cập nhật**. Sau khi cài và thiết lập USB thành công, dùng **Mở app Android** và bấm **Kết nối USB** trên điện thoại.

## Đóng gói và chữ ký

- `npm.cmd run build:win` gọi `build:android` trong `prebuild`: Gradle `assembleDebug`, ký và kiểm tra APK, đọc manifest bằng aapt, rồi đưa APK + `bundle.json` vào `resources/android/` ngoài ASAR.
- APK hiện tại là **debug**, application ID `com.phi.usbdeck`, versionCode 1, versionName 1.0, minSdk 26. Giữ nguyên mã nguồn/cấu hình Android.
- Chứng chỉ SHA-256 đã phân phối: `47bf178c0e2e9639ce3896d80e6200eac7d9de795cd2d89c5c51a49ed342562e`. Script dừng đóng gói nếu chứng chỉ hoặc application ID không đúng. Không tạo khóa mới để thay bản đang dùng.
- Mặc định dùng `~/.android/debug.keystore` của tài khoản build hiện tại. Có thể đặt `USB_DECK_ANDROID_KEYSTORE`, `USB_DECK_ANDROID_KEY_ALIAS`, `USB_DECK_ANDROID_STORE_PASSWORD`, `USB_DECK_ANDROID_KEY_PASSWORD` để dùng đúng khóa phân phối; mật khẩu được truyền cho apksigner qua môi trường, không ghi vào bundle. Keystore không được đóng gói hoặc commit.
- Cần JDK/Android SDK trên máy **build**, gồm Build Tools 35.0.0 và Platform-Tools. Máy **sử dụng bộ cài** không cần SDK, JDK hoặc source.

## Runtime

- Electron lấy APK từ `process.resourcesPath/android/usb-deck-android.apk`, kiểm tra metadata và SHA-256 trước khi cài. ADB dùng đường dẫn tài nguyên sẵn có; tùy chọn `adb.exe` ngoài được chọn bằng hộp thoại và lưu trong `userData/android-install-settings.json`.
- Thiếu ADB: hướng dẫn tải [Android SDK Platform-Tools chính thức của Google](https://developer.android.com/tools/releases/platform-tools), giải nén đầy đủ và chọn `adb.exe`. Chỉ URL cố định này được mở từ IPC tải công cụ.
- Chỉ liệt kê điện thoại USB; bỏ emulator và serial TCP/mDNS. Kiểm tra lại thiết bị/cấp quyền ngay trước khi cài; mọi lệnh nhắm đúng `-s <serial>`.
- Chạy `install -r --no-streaming <apk>` bằng `execFile`, `shell:false`, timeout 180 giây. Tùy chọn no-streaming tương thích với Samsung đã thử. Chỉ đánh dấu cài thành công khi ADB trả dòng `Success` và không có lỗi cài.
- Sau cài, tạo `reverse tcp:8765 tcp:8765` và kiểm tra lại mapping. Nếu bước reverse lỗi, giữ trạng thái **Đã cài app** và cho thử riêng **Thiết lập USB lại**. Kết nối WebSocket là trạng thái riêng, không được suy ra từ kết quả cài.
- Không gỡ app, xóa dữ liệu, hạ phiên bản hoặc thay khóa khi gặp lỗi chữ ký/phiên bản. UI báo mã lỗi và mở lại thao tác. Không cho cài lặp; tạm dừng poll ADB tự động trong khi cài.
- Các thao tác IPC cụ thể chỉ chấp nhận từ main frame của renderer USB Deck. Renderer không gửi đường dẫn APK hay lệnh ADB tùy ý.

## Kết quả kiểm tra 17/12/2026

- Typecheck, helper, Electron Vite, Gradle `assembleDebug` và NSIS thành công. Bộ cài: `desktop/dist/usb-deck-1.0.10-setup.exe`.
- 69 kiểm thử desktop/helper đạt, 1 kiểm thử mic chủ động được bỏ qua. 16 kiểm thử UI đạt: hộp cài, bàn phím, cửa sổ thấp/hẹp, dashboard và thư viện Nhạc.
- Kiểm thử **bản Windows đã cài** đạt: `app.isPackaged=true`, renderer trong `resources/app.asar`, APK/ADB/helper được đối chiếu hash trong thư mục cài; không dùng Vite hoặc đường dẫn APK trong workspace.
- Cập nhật Samsung SM-N9500 qua nút cài thật, ADB xác nhận thành công; thiết lập cổng 8765 và mở app Android thành công. Chứng chỉ APK trước cập nhật trùng khóa phân phối, thời điểm cài lần đầu `2026-12-12 09:03:46` được giữ nguyên. 46 file cấu hình/icon Windows không thay đổi. Người dùng xác nhận kết nối USB lại thành công.
- Đối chiếu 91 file Android với trước khi triển khai: không thay đổi mã nguồn hoặc cấu hình.
- Chưa có điện thoại thứ hai để thử cài mới hoàn toàn hoặc nhiều thiết bị vật lý. Các trường hợp cài mới, nhiều thiết bị, unauthorized/offline, thiếu ADB, lỗi chữ ký/phiên bản, APK hỏng và lỗi reverse được kiểm thử giả lập; không thu hồi quyền debug hoặc gỡ app hiện có để tạo tình huống lỗi.

Kiểm thử cập nhật thật được bật có chủ đích bằng `USB_DECK_INSTALL_LIVE=1` với `tests/ui/android-installer-live.test.mjs`; mặc định không tự cài lên điện thoại khi chạy bộ UI test.
