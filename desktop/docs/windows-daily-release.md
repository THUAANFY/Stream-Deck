# USB Deck Windows dùng hằng ngày

Đã đóng gói và kiểm tra ngày 15/12/2026 trên Windows với Samsung SM-N9500 qua USB. Không sửa mã nguồn Android hoặc đổi cấu hình nút.

## Bộ cài và cách mở

- Bộ cài mới: `D:\CaNhan\Stream-Deck\desktop\dist\usb-deck-1.0.1-setup.exe`.
- Cài thành công bằng NSIS cho tài khoản hiện tại; mở **USB Deck** từ Start Menu hoặc Desktop.
- File chương trình đã cài: `C:\Users\ADMIN\AppData\Local\Programs\usb-deck\USB Deck.exe`.
- Bản không cần cài: `desktop/dist/win-unpacked/USB Deck.exe`. Nếu dùng bản này, phải giữ nguyên **cả thư mục** `win-unpacked`.
- Dữ liệu: `C:\Users\ADMIN\AppData\Roaming\USB Deck`; giữ nguyên 5 nút, 1 mục Nhạc và ảnh cũ. Đối chiếu SHA-256 của 30 file JSON/ảnh trước và sau cài đặt: không thay đổi.

Người dùng không cần mở VS Code, chạy npm, mở PowerShell hoặc cài Android SDK. ADB và hai thư viện USB đi kèm bộ cài; app tự tạo ADB reverse. Bộ cài dùng cá nhân hiện chưa ký số.

## Kết nối điện thoại

1. Mở USB Deck trên Windows, cắm cáp dữ liệu, bật USB debugging và chấp nhận tin cậy máy tính trên điện thoại.
2. Chờ Windows báo **USB đã sẵn sàng**. App tự khởi động ADB ở nền và tạo mapping đúng điện thoại USB.
3. Mở USB Deck trên Android, bấm **Kết n`ối USB**. Sau khi rút/cắm lại, app Windows tự khôi phục mapping; chỉ cần bấm kết nối lại trên điện thoại.

Nếu chưa được cấp quyền, mở khóa điện thoại và chấp nhận USB debugging. Nếu có nhiều điện thoại USB, chỉ giữ lại điện thoại dùng USB Deck. Máy tính mới có thể cần driver USB của hãng điện thoại. Nếu cổng bận, đóng bản USB Deck dev hoặc bản Windows khác trước khi mở bản cài.

APK có sẵn: `D:\CaNhan\Stream-Deck\android\app\build\outputs\apk\debug\app-debug.apk`. SHA-256 của APK trên Samsung khớp với file này, nên không build/cài lại Android trong lần đóng gói. Khi cần cài lại:

```powershell
$adb = "$env:LOCALAPPDATA\Programs\usb-deck\resources\platform-tools\adb.exe"
& $adb -d install -r 'D:\CaNhan\Stream-Deck\android\app\build\outputs\apk\debug\app-debug.apk'
```

Lệnh trên chỉ dành cho việc cài lại APK, không nằm trong quy trình dùng hằng ngày.

## Đóng gói và tài nguyên runtime

- Build lại helper từ toàn bộ C# hiện tại thành công, rồi chạy `npm.cmd run build:win`: TypeScript, Electron Vite và NSIS tạo bộ cài cùng blockmap/manifest hoàn chỉnh.
- Đã dừng Electron dev trước khi thử. Bản cài chạy từ thư mục Programs; `app.isPackaged=true`, renderer tải qua `file://.../resources/app.asar/...`, không dùng Vite dev server.
- Helper thực tế chạy từ `resources/volume-helper/UsbDeck.VolumeHelper.exe` trong thư mục cài, cùng một EXE cho Core Audio/SendInput, `--system-media`, `--system-brightness` và `--spectrum`. Hash helper trùng bản vừa biên dịch. Các tham chiếu .NET/WinRT là thành phần hệ thống Windows.
- Sharp 0.35.6, native `.node` và hai DLL libvips được đưa vào `app.asar.unpacked`; đã nạp thành công từ bản cài. Hai font local đều tải được. ASAR chứa main/preload/renderer đã build, không cần thư mục mã nguồn.
- ADB 37.0.3 lấy từ Android SDK Platform-Tools đã cài, đóng gói ở `resources/platform-tools/` cùng `AdbWinApi.dll`, `AdbWinUsbApi.dll`, `NOTICE.txt`, thông tin phiên bản và SHA-256. Giữ nguyên các file và thông báo giấy phép. Nguồn: [Google Platform-Tools](https://developer.android.com/tools/releases/platform-tools).
- `build:adb` chuẩn bị ADB trước `predev`/`prebuild`. Khi build trên máy khác, cài Platform-Tools bằng SDK Manager hoặc đặt `USB_DECK_PLATFORM_TOOLS` vào thư mục chứa đủ các file; bản đã chuẩn bị có thể dùng lại để build. Runtime luôn dùng ADB trong thư mục tài nguyên, không dò SDK/PATH.
- Service USB kiểm tra nối tiếp khoảng mỗi giây, chọn USB bằng `-d`, không chọn thiết bị Wi-Fi/emulator. Chỉ tạo lại mapping `tcp:8765` khi thiếu/sai. Không gọi `kill-server` hoặc xóa mapping khác trong luồng sử dụng. Các lệnh có timeout và chạy ẩn, không mở cửa sổ terminal.
- Khi chưa có daemon, khởi động `start-server` bằng tiến trình tách riêng với stdio bỏ qua trước khi chạy các lệnh có thu stdout, tránh pipe startup bị giữ tới timeout. Tắt app dừng vòng kiểm tra nhưng giữ daemon dùng chung.
- Preload hoạt động; context isolation bật, Node integration của renderer tắt. Sau kiểm thử đã đóng công cụ điều khiển và mở lại app bình thường từ shortcut Start Menu, không dùng npm/Node làm tiến trình khởi chạy.

## Kiểm tra USB tự động trên bản cài 1.0.1

- Typecheck/build desktop, helper và NSIS: thành công. Bộ kiểm tra desktop đạt 54/54; sau khi sửa cách khởi động daemon, đã chạy lại 4 kiểm tra USB và typecheck/build thành công.
- Cài cập nhật bằng NSIS exit 0. Không sửa Android hoặc dữ liệu nút. Giữ nguyên 5 ID nút và 1 ID Nhạc.
- Thử từ trạng thái ADB daemon tắt và mapping chưa tồn tại, bỏ các biến SDK và đặt PATH chỉ còn Windows: bản cài tự tạo mapping sau 6,34 giây kể cả thời gian khởi động giao diện/ADB.
- Xóa thử riêng mapping `tcp:8765` khi app đang mở: app tự khôi phục sau 1,02 giây. Các lệnh trong công cụ kiểm tra chỉ đọc mapping hoặc chủ động xóa để thử; không tạo mapping thay app.
- Đối chiếu tiến trình: daemon chạy từ `C:\Users\ADMIN\AppData\Local\Programs\usb-deck\resources\platform-tools\adb.exe`, không từ SDK/mã nguồn. ADB có chữ ký hợp lệ.
- Samsung: bài kiểm tra `MusicUsbLiveTest#existingShelfOpensAnIdOnWindowsAndKeepsItsPlaceAfterReconnect` đạt; bấm Nhạc mở đúng liên kết, ngắt/kết nối lại vẫn nhận đúng thư viện qua mapping tự động.
- Đã đóng công cụ kiểm thử và mở lại USB Deck bằng Start Menu, chạy bình thường với cổng loopback `127.0.0.1:8765`.
- Người dùng đã rút cáp khoảng 5 giây rồi cắm lại, chỉ bấm **Kết nối USB** trên Samsung; xác nhận kết nối thành công và nút **File** mở File Explorer, không chạy lệnh thủ công.

## Kết quả kiểm tra các tính năng của bản cài trước khi thêm USB tự động

| Mục | Kết quả |
| --- | --- |
| Cài đặt, Start Menu, giao diện và dữ liệu cũ | Đạt; cài NSIS exit 0, dữ liệu/ảnh không đổi |
| USB/WebSocket | Samsung kết nối bản cài; tạo lại reverse thành công |
| Mở ứng dụng | Nút **File** mở File Explorer; người dùng xác nhận từ Samsung |
| Nhạc | Kiểm thử trên Samsung bấm mục Nhạc đã lưu, Windows trả thành công; thư viện giữ nguyên sau ngắt/kết nối lại ở cấp ứng dụng |
| Media | Đọc tiêu đề YouTube từ Chrome; Play/Pause từ Samsung đổi trạng thái Windows và tín hiệu âm thanh tương ứng |
| Âm lượng | Đổi mức và khôi phục thành công từ Samsung khi spectrum đang chạy |
| Độ sáng | Màn hình chính báo hỗ trợ; thử 78% → 73%, đọc lại 73%, khôi phục 78%; người dùng xác nhận kéo từ Samsung làm màn hình đổi sáng |
| Spectrum | Nhận tín hiệu thật, về nghỉ khi Pause, trở lại khi Play; dừng khi chuyển tab và chạy lại khi về Tổng quan |

Kiểm thử spectrum tự động đã đạt các phần Media/âm lượng/chuyển tab nhưng timeout ở bước đưa Activity trở lại RESUMED sau Home; không báo toàn bộ bài kiểm thử này đạt. Sau đó mở lại Android bằng ADB và kiểm thử kết nối lại thư viện Nhạc thành công; người dùng cũng kết nối lại bản mở từ Start Menu thành công.

Chưa thử: màn hình không hỗ trợ độ sáng, Spotify như một phiên media, Prev/Next trên phiên có hỗ trợ (phiên Chrome hiện tại báo không hỗ trợ), và cài trên một máy Windows khác. Đây là các tình huống chưa xác minh, không phải kết luận phần cứng không hỗ trợ. Rút/cắm cáp vật lý đã được xác nhận ở bản 1.0.1 phía trên.
