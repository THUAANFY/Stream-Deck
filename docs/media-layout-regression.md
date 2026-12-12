# Kiểm tra lỗi Media sau đổi bố cục (12/12/2026)

- So sánh working diff với `074cb09` và reader ở `92e0949`: diff bố cục chỉ thay đổi MediaWidget Compose và các kiểm tra UI. MainActivity → DashboardScreen → MediaWidget vẫn truyền cùng state và callback `usbClient.runMediaAction`.
- Trước khi sửa: helper đang chạy đúng `desktop/resources/volume-helper/UsbDeck.VolumeHelper.exe --system-media`; WebSocket gửi `media_state ready` có tiêu đề FAPtv, nguồn Google Chrome, Playing. ADB reverse còn đúng và Samsung đã nhận cùng tiêu đề (log `MEDIA_INITIAL`).
- Kiểm thử Play/Pause trên Samsung bị timeout vì playback trong state không đổi. Probe WinRT độc lập: đối tượng phiên cũ giữ `Playing` sau Pause được chấp nhận, nhưng manager mới đọc `Paused`; đối tượng session mới khác tham chiếu (`SAME SESSION False`). Tái hiện chiều ngược lại: cũ giữ Paused trong khi snapshot mới là Playing.
- Điểm dữ liệu bị cũ: snapshot/đối tượng GSMTC sống lâu ở Windows, trước Electron và USB. Không phải state/callback Compose bị ngắt. Prev/Next của video hiện tại bị Windows báo không hỗ trợ, nên vô hiệu hóa là đúng.

## Bản sửa và xác minh

- `WindowsMediaPlatform` đối chiếu snapshot broker mới định kỳ khi theo dõi và trước/sau lệnh điều khiển. Chỉ giữ một RequestAsync đang chờ; không tạo thêm yêu cầu khi broker treo. Ghép phiên theo đối tượng thực hoặc raw app ID duy nhất, giữ token logic ổn định, hủy listener cũ khi thay snapshot và bỏ metadata trả về muộn. Khi có nhiều phiên cùng raw ID, không ghép tùy tiện.
- Dùng chung quy tắc chọn phiên của MediaWatcher để kiểm tra lại đích trước khi gọi Play/Pause/Prev/Next. Các pipe âm lượng/độ sáng giữ nguyên, độc lập với media. Log metadata chỉ ghi khi nội dung/trạng thái metadata thay đổi, qua stderr.
- Giữ nguyên Compose đang có: metadata hai dòng, hàng Media đã hạ xuống, separator và năm phím tắt neo đáy. Không sửa callback hay giao thức.
- Build helper, typecheck/build desktop và 40 kiểm tra desktop đạt. `assembleDebug` và `assembleDebugAndroidTest` đạt.
- Samsung thật qua ADB reverse: chạm Play/Pause bằng pointer thành công; icon/năng lực nút đổi theo playback thực, Pause 1952 ms, Play 1881 ms. Ngắt/kết nối lại client nhận đúng phiên đang phát từ trước.
- Đổi video thật từ FAPtv sang “Ehrling - Sthlm Sunset (Vlog No Copyright Music)”: Chrome đổi title lúc 15:47:15.495; WebSocket gửi metadata mới lúc 15:47:16.305; Compose xác nhận title mới lúc 15:47:17.707. Hai hàng nút giữ nguyên bounds. Đây là độ trễ đọc trạng thái thực, không cập nhật icon bằng trạng thái dự đoán.
- Next từ Samsung được chấp nhận và đổi nội dung. Phiên quảng cáo tạm báo không hỗ trợ Prev/Next nên nút bị khóa. Sau khi nguồn bật lại năng lực, Prev qua WebSocket thật trả `ok:true` và quay lại Ehrling. Năm kiểm tra UI (tiêu đề dài/ngắn, chưa có media, thiếu metadata, lỗi, mất USB, trạng thái chờ, vùng chạm, hàng phím tắt) đạt.
- Hai kiểm tra tích hợp Samsung bổ sung đạt: âm lượng/mute vẫn đồng bộ; đọc/ghi độ sáng 73 → 68 → khôi phục 73; reconnect giữ bố cục và lưới nút hiện có. Không tạo screenshot hay thay cấu hình nút Windows.
- Chưa thử lại Spotify hoặc rút/cắm cáp vật lý trong lần sửa này; reconnect đã thử qua client trên cáp thật.
