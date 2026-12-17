# Hiệu năng — kiểm tra ngày 17/12/2026

Đã cập nhật bản cài Windows **1.0.9** và APK Samsung SM-N9500 (Android 9). Bản cài dùng helper tại `resources/volume-helper/UsbDeck.VolumeHelper.exe`, SHA-256 trùng bản vừa build. Cấu hình và ảnh người dùng: 42 file giữ nguyên hash.

## Luồng và giới hạn

- `--performance` là chế độ tùy chọn của helper hiện có, khởi động theo đăng ký `watch_performance`; không chạy PowerShell để lấy mẫu. CPU/GPU/RAM khoảng 1 giây, ổ đĩa 30 giây, mỗi nhóm có worker riêng. Dừng tiến trình này khi hết đăng ký.
- CPU dùng PDH Processor Utility tổng, dự phòng Processor Time. RAM dùng GlobalMemoryStatusEx. Dung lượng ổ cố định dùng DriveInfo. Đơn vị hiển thị GB theo 1024³.
- GPU ghép DXGI adapter LUID với GPU Engine. Cộng các tiến trình cùng một engine, sau đó lấy engine bận nhất. Không cộng các engine hoặc đoán tên GPU. Bộ đếm không ghép được báo không khả dụng.
- Android chỉ đăng ký khi Hiệu năng đang hiển thị ở tiền cảnh. Mất USB giữ số liệu cũ và biểu đồ; mỗi mẫu CPU mới chỉ thêm một lần, tối đa 30 điểm.

## Đã xác minh

- Typecheck, build desktop, build helper, đóng gói NSIS và Gradle assembleDebug thành công.
- Kiểm thử desktop: 61 bài đạt, 1 bài kiểm tra mic chủ động không bật trong lần chạy này. Bao gồm GPU giả lập nhiều LUID/engine, 0% thật, trạng thái thiếu dữ liệu, lỗi từng chỉ số, mẫu cũ và đăng ký WebSocket theo từng client.
- Samsung: giải mã độc lập từng chỉ số; bỏ mẫu trùng/cũ; giữ 30 điểm; bố cục 2 × 2 ở 640 × 240 dp với font scale 1,2; GPU không khả dụng; phân nhóm 5 GPU và 5 ổ giả lập; không lấn footer.
- Tổng cộng 13 kiểm thử Android đã đạt: 3 kiểm thử dữ liệu/bố cục Hiệu năng, 1 luồng USB thật và 9 kiểm thử hồi quy điều hướng/bố cục. Các kiểm thử cũ đã cập nhật kỳ vọng bốn trang. Đã thử vuốt tới Hiệu năng và hai hướng ngang; lưới 24 ô, Media, mic, pin và các thanh điều khiển giữ nguyên vị trí.
- Luồng thật từ bản đã cài qua USB: CPU, RAM, Intel Iris Xe và ổ C:/D:; nhận đủ 30 mẫu; đổi tab, ngắt/kết nối lại. Về Home làm số tiến trình `--performance` từ 1 về 0. Người dùng xác nhận rút cáp có báo mất kết nối và kết nối lại tiếp tục cập nhật.
- Đối chiếu độc lập bằng Get-Counter, Win32_OperatingSystem và Win32_LogicalDisk: tổng RAM **16.849.293.312 byte**, tổng/đã dùng C:/D: khớp tại thời điểm đo. GPU khoảng 6,7–7,8% so với tham chiếu 6–8%. Tải thử bốn worker trong 4,5 giây làm CPU tăng từ khoảng 8–10% lên 51–67%, sau đó giảm; các mẫu tham chiếu lấy lệch khoảng 0,4 giây nên khác nhau tại thời điểm chuyển tải. Đây là đối chiếu bộ đếm Windows, chưa phải đối chiếu trực tiếp giao diện Task Manager.

## Chưa xác minh trên phần cứng khác

- Máy này chỉ có GPU vật lý Intel Iris Xe; thêm một DXGI adapter cùng tên không có bộ đếm ghép được đã hiển thị không khả dụng. Chưa thử máy có GPU rời hoặc nhiều GPU vật lý.
- Đã thử hai ổ thật C:/D:. Trường hợp nhiều hơn hai GPU/ổ và chuyển nhóm được kiểm tra bằng dữ liệu giả lập, chưa có phần cứng tương ứng.
