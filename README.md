# USB Deck

## Giới thiệu / Overview

USB Deck biến điện thoại Android thành bảng điều khiển máy tính Windows qua USB. Ứng dụng hỗ trợ nút mở ứng dụng và liên kết, thư viện Nhạc, điều khiển Media, âm lượng, 5 phím tắt Windows, độ sáng màn hình tương thích, spectrum và theo dõi CPU, GPU, RAM, dung lượng ổ đĩa.

USB Deck turns an Android phone into a USB control panel for a Windows PC. It offers app and link shortcuts, a Music library, media and volume controls, five Windows shortcuts, brightness adjustment on supported displays, an audio spectrum and CPU, GPU, RAM and storage monitoring.

## Tải xuống / Downloads

| Nền tảng / Platform | Bộ cài / Installer |
| --- | --- |
| Windows x64 (64-bit), `.exe` | [Tải xuống](https://github.com/THUAANFY/Stream-Deck/releases/download/v1.0.11/usb-deck-1.0.11-setup.exe) |

Một bộ cài Windows đã kèm app Android và ADB. Chỉ cần tải `.exe`, rồi cài app vào điện thoại Android 8.0 trở lên qua USB theo hướng dẫn bên dưới. [Tất cả phiên bản / All releases](https://github.com/THUAANFY/Stream-Deck/releases).

Bản build cục bộ **1.0.11** đã bỏ điều khiển Mic/Camera và khôi phục 5 phím tắt. Link tải công khai ở trên vẫn là bản **1.0.10**, chưa bao gồm thay đổi này.

## Cài đặt nhanh / Quick Start

1. **Cài trên Windows:** chỉ cần file `.exe`, đã kèm APK Android và ADB. Cài rồi mở **USB Deck** từ Start Menu, chọn **Cài app Android qua USB**.
2. **Cài vào điện thoại:** cắm cáp USB truyền dữ liệu, mở khóa Android, bật **Tùy chọn nhà phát triển → USB debugging** và chấp nhận **Cho phép gỡ lỗi USB**. Bấm **Kiểm tra lại**, chọn đúng điện thoại nếu có nhiều thiết bị, rồi bấm **Cài / Cập nhật**.
3. **Kết nối:** sau khi hiện **Đã cài app** và **Đã thiết lập USB**, chọn **Mở app Android** rồi bấm **Kết nối USB** trên điện thoại. App tự tạo ADB reverse cổng `8765`; không cần chạy lệnh, mở VS Code hay tải APK riêng. Nếu thiếu ADB, dùng nút **Tải Platform-Tools** (Google) và **Chọn adb.exe** trong hộp cài đặt.
