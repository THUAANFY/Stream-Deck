# Hoàn tác Mic/Camera — 1.0.11

## Phạm vi

Git history xác định Mic/Camera nằm trong commit `9f4f88d`, cùng với Hiệu năng,
thumbnail Media và luồng cài Android qua USB. Vì vậy chỉ hoàn tác các phần liên
quan, không revert toàn bộ commit và không dùng reset.

- Khôi phục hàng 5 phím tắt dưới Media: Tab trước, Tab kế, Đổi cửa sổ,
  Task View và Desktop. Giữ vị trí hàng nút, thumbnail và điều khiển Media.
- Gỡ UI/state/client Mic/Camera trên Android, dịch vụ và route điều khiển ở
  Electron, chế độ capture của helper. Lệnh thiết bị cũ bị từ chối.
- Helper mặc định chỉ dùng thiết bị phát; `--microphone`, `--camera` và các
  tham số không hỗ trợ bị từ chối trước khi truy cập thiết bị.
- Giữ Nhạc, Hiệu năng, spectrum, âm lượng loa, độ sáng và cài Android qua USB.

## Build

- Windows x64: `desktop/dist/usb-deck-1.0.11-setup.exe`.
- Android: `android/app/build/outputs/apk/debug/app-debug.apk`,
  application ID `com.phi.usbdeck`, versionCode 2, versionName 1.0.11.
  Đây là APK debug, ký bằng đúng khóa của APK đang phân phối.
- Bộ cài Windows chứa đúng APK này và helper mới; đã đối chiếu SHA-256 giữa
  đầu ra build, tài nguyên đóng gói và tài nguyên sau khi cài.

## Xác minh trên Windows và Samsung SM-N9500

- Typecheck, build helper, build Electron/NSIS, assembleDebug và
  assembleDebugAndroidTest hoàn tất.
- 69 kiểm thử desktop/helper đạt. Bộ kiểm thử UI Windows có 16 ca đạt,
  1 ca cài thiết bị thật mặc định bỏ qua; ca đó được chạy riêng và đạt với
  bản cài 1.0.11.
- Android chạy 17 ca UI/client trên Samsung, không có lỗi; một ca thumbnail
  phụ thuộc fixture ảnh được bỏ qua theo điều kiện của test.
- Kiểm thử hàng 5 phím tắt: vị trí cố định, callback từng nút, khóa riêng khi
  chờ và khóa khi mất kết nối. Kiểm thử ánh xạ và luồng gửi phím đạt;
  chưa thao tác lại cả 5 tổ hợp trên cửa sổ Windows thật trong lần này.
- Bản Windows đã cài cập nhật Android bằng APK đi kèm và tự tạo ADB reverse.
  Lần cài đầu Android được giữ nguyên, không gỡ app hoặc xóa dữ liệu.
- Samsung nhận CPU/GPU/RAM/ổ đĩa, đủ 30 mẫu CPU; dừng khi rời tab, tiếp tục
  khi quay lại và kết nối lại. Âm lượng, độ sáng và bố cục nút vẫn nhận được.
- Đối chiếu hash 23 file cấu hình/icon Windows trước/sau: không đổi.

## Trạng thái mic và camera

Theo lựa chọn của người dùng, chỉ đọc và so sánh trạng thái; không bật lại
thiết bị, không thu mic hoặc mở camera. Trước và sau khi cài, mở app và kết nối
USB: hai đầu vào mic vẫn mute; Integrated Webcam vẫn bị vô hiệu hóa
(`ConfigManagerErrorCode = 22`). Không có tiến trình helper Mic/Camera.

Link công khai v1.0.10 trong README vẫn là bản cũ. Bản 1.0.11 này mới được
build/cài cục bộ, chưa phát hành lên GitHub.
