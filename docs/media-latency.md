# Giảm độ trễ Media — 12/12/2026

## Nguyên nhân và thay đổi

- Android trước đây chỉ đổi icon theo snapshot thật. Nay giữ một ý định Play/Pause riêng theo requestId và sessionId, cập nhật icon ngay trên main thread. Phản hồi snapshot cũ không làm icon nháy ngược. Chỉ kết thúc thành công khi có cả kết quả chấp nhận và playback xác nhận; lỗi, timeout 8 giây, lỗi đọc, đổi phiên hoặc mất USB đều xóa ý định tạm. Không thay đổi bố cục.
- Helper từng chờ mốc một giây tính từ khi đọc xong, có thể bỏ qua tick kế tiếp và chậm gần hai giây. Sự kiện playback/metadata nay đi độc lập, không chờ tiêu đề. Với broker không phát sự kiện, fallback 250 ms có giới hạn, không bị khóa bởi lượt metadata đang chờ; vẫn chỉ một RequestAsync chưa hoàn tất.
- Sự kiện nội dung mới vô hiệu hóa kết quả đọc cũ ngay và có thể khởi chạy lượt mới, tối đa hai lượt đang chạy. Chỉ kết quả đúng phiên/thế hệ mới được công bố. Trong lúc đọc, tiêu đề của cùng phiên vẫn giữ; chuyển phiên xóa metadata cũ.
- Mỗi snapshot native có sequence tăng khi dữ liệu thực thay đổi. Electron bỏ gói và phản hồi lệnh cũ, kể cả khi chúng tới sau sự kiện mới. Request vẫn nhận snapshot mới nhất để hoàn tất. Không thay đổi giao thức hành động, âm lượng hay độ sáng.
- Log đo thời gian helper/Electron bật bằng `USB_DECK_MEDIA_TRACE=1`, qua stderr/console; Android dùng tag `UsbDeckMedia`. Không so trực tiếp đồng hồ hai thiết bị (Samsung lệch khoảng 1,2 giây); đo từng chặng bằng cùng đồng hồ.

## Xác minh

- Helper, typecheck/build desktop: đạt. 41 kiểm tra desktop và 30 unit test Android đạt; assembleDebug và assembleDebugAndroidTest đạt.
- Samsung thật: icon đã đổi trong lần kiểm tra ngay sau chạm (184–217 ms, gồm thao tác pointer và đồng bộ Compose test). Trạng thái Windows xác nhận Pause 719–736 ms, Play 527–550 ms; không chờ xác nhận mới đổi icon. Windows nhận lệnh tới dispatch helper khoảng 1–5 ms, chấp nhận khoảng 12–25 ms cho Play/Pause.
- Play/Pause trực tiếp bằng probe GSMTC Windows độc lập: Samsung cập nhật hai chiều, khôi phục trạng thái phát ban đầu. Broker trên máy này không phát native event trong log lần thử; fallback nhận trạng thái thực sau khoảng 0,5–0,7 giây. Kiểm tra backend giả lập xác nhận playback event không phải chờ metadata chậm.
- Đổi video thật sang Matcha Latte: Chrome đổi title lúc 16:05:54.318; WebSocket gửi metadata lúc 16:05:54.431 (khoảng 113 ms). Các metadata mới khác cũng được xác nhận ở Compose, hai hàng nút không đổi bounds.
- Next từ Samsung đổi nội dung; Prev qua WebSocket khi nguồn cho phép quay về Matcha Latte. Thời gian tải/quảng cáo và metadata mà Chrome cung cấp vẫn thuộc nguồn phát, không dự đoán tiêu đề.
- Kiểm tra client: snapshot cũ, kết quả chấp nhận đến trước/sau xác nhận, lỗi lệnh, chấp nhận nhưng không xác nhận rồi timeout, đổi phiên và mất kết nối. Kiểm tra coordinator: sự kiện playback khi metadata treo, lượt metadata mới vượt lượt cũ, bỏ kết quả cũ cùng phiên/khác phiên. Gói phản hồi cũ không ghi đè bài hay phiên mới.
- Chưa thử chuyển phiên Spotify ↔ Chrome trên máy thật. Việc chọn phiên và bỏ dữ liệu phiên cũ đã được kiểm tra bằng backend giả lập. Không tạo ảnh hoặc screenshot.
