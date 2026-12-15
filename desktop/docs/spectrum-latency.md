# Đo và chỉnh độ trễ spectrum

## Bản trước khi sửa

Đo trên thiết bị mặc định thật, ngày 14/12/2026 (log UTC):

- `14:09:20.701Z`: đầu ra `eRender/eMultimedia` khớp thiết bị mặc định, stereo 48 kHz; buffer cấp phát 100 ms, chu kỳ engine 10 ms, FFT 4096 mẫu = 85,33 ms.
- `14:09:21.910Z`: 120 gói WASAPI có tuổi cuối gói trung bình 8,12 ms, tối đa 16,09 ms. Buffer cấp phát 100 ms không đồng nghĩa mọi gói bị giữ 100 ms.
- `14:11:04.667Z`: helper đưa 34 khung, Electron phát 33; lớp timer Electron giữ khung trung bình 29,33 ms, tối đa 31,04 ms. Native cũng có nhịp riêng 40 ms. Không thấy hàng đợi tích lũy: các lớp đã thay mẫu cũ bằng mẫu mới.
- Android cũ làm mượt chiều tăng với hằng số 35 ms, cần khoảng 81 ms để đạt 90% một bước tăng. Chiều hạ 220 ms làm các cú đánh sát nhau khó phân biệt.

## Thiết kế điều chỉnh

- FFT chọn theo sample rate (2048 mẫu = 42,67 ms ở 48 kHz), hop theo mẫu 12,5 ms, cửa sổ Hann chồng lấp. WASAPI xin buffer hai chu kỳ engine (tối thiểu 20 ms), trả buffer trước khi xử lý FFT và đánh thức luồng thu bằng sự kiện audio thay vì polling bằng timer Windows. [WASAPI hỗ trợ event-driven loopback từ Windows 10 1703](https://learn.microsoft.com/en-us/windows/win32/coreaudio/loopback-recording).
- Phát hiện onset từ tăng năng lượng bass/low-mid theo khối 2 ms, nền thích ứng 160 ms, điều kiện re-arm và khoảng chống lặp 100 ms. Có sàn năng lượng để nhiễu dither dưới ngưỡng hiển thị không chiếm khoảng chống lặp trước tiếng trống. Chỉ nhóm thấp được nhấn theo năng lượng đo thật; phần phổ còn lại không dùng một nhịp giả chung.
- Native phát mục tiêu 35 Hz. Electron chuyển trực tiếp khung đã đến hạn, chỉ giữ mẫu mới nhất và chặn quá 40 Hz. Chỉ burst đến sớm mới dùng timer. Thử thật phát hiện ngay cả `setTimeout(0)` cũng có thể đợi một nhịp timer Windows, nên đường bình thường không dùng nó. Khi nghẽn socket vẫn bỏ khung cũ.
- Android tăng ngay lên mẫu mới; làm mượt chiều giảm (100 ms cho bass, 160 ms cho phần còn lại). Vị trí, kích thước, màu và điều kiện thu theo trang/vòng đời giữ nguyên.

## Log theo chặng

Đặt `USB_DECK_SPECTRUM_TRACE=1` khi chạy desktop để bật metadata chẩn đoán (không có âm thanh thô). Log native/Electron có UTC, số khung, tuổi gói, thời gian FFT, tuổi FFT và thời gian giữ khung. Android dùng tag `UsbDeckSpectrumTiming`, ghi thời gian dispatch/vẽ bằng đồng hồ đơn điệu. Mốc Windows→Android ước lượng qua midpoint của RTT đăng ký spectrum; lấy thời điểm nhận ACK ở luồng socket, tránh tính nhầm thời gian chờ main thread thành sai lệch đồng hồ. Sai số còn gồm bất đối xứng RTT, độ phân giải đồng hồ Windows và thời gian xử lý ACK; không coi mốc liên thiết bị là phép đo độ trễ chính xác. Tuổi gói khi đầu ra đã im lặng không đại diện độ trễ xử lý một tín hiệu mới.

## Kết quả sau sửa — 14/12/2026

- Kiểm thử DSP: 8 kick mỗi đoạn ở 90 và 160 BPM, gain 0,25 / 0,01 / 0,0015 đều bắt đủ, không lặp; độ trễ phát hiện theo chỉ số mẫu tối đa 3,33 ms. Bass 60 Hz kéo dài 3 giây chỉ có một onset. Nhiễu dither nhỏ không phát sinh onset. Kiểm tra stereo ngược pha, im lặng và sample rate 44,1/48/96 kHz đạt.
- Đầu ra thật stereo 48 kHz: WASAPI cấp buffer 22 ms cho yêu cầu 20 ms; FFT 42,67 ms, hop 12,5 ms. Tín hiệu kick PCM tạo trong bộ nhớ đi qua thiết bị phát mặc định rồi vào loopback, không thu microphone hay ghi âm ra tệp.
- `14:42:30.300Z`: 90 BPM, đúng 8/8 cú, sai lệch khoảng cách lớn nhất 3,33 ms, tuổi cuối gói trung bình 0,48 ms. `14:42:35.429Z`: 160 BPM, đúng 8/8 cú, sai lệch khoảng cách lớn nhất 7 ms, tuổi gói trung bình 0,52 ms. Đã tách các nguồn phát khác trước lần đo này. Khi nguồn khác cùng phát, phổ tổng không thể dùng để đếm riêng metronome.
- Samsung SM-N9500 qua ADB reverse: Canvas ghi nhận đủ 16 onset của hai đoạn, không nhảy lặp. Ước lượng onset → lần vẽ đầu có phản ứng: 16–64 ms (RTT đồng bộ 26 ms, có sai số đồng hồ). Đây là timestamp phần mềm, không đo thời điểm âm thanh đến tai người nghe.
- Lượt quan sát WebSocket có 3732 khung, trung bình 33,11 Hz; Electron giữ khung trung bình 2,23 ms, median 0,004 ms, p95 19,34 ms, thay cho khoảng chờ 29,33 ms ở bản cũ. Khi có tín hiệu, FFT trung bình 0,27 ms. Không thấy tuổi khung tăng dần do hàng đợi.
- Khi YouTube phát lại, đổi mức âm lượng 24% → 16% → 8% → 24%, phổ vẫn cập nhật theo đầu ra. 12 lệnh đọc âm lượng trả sau 4–10 ms; 3 lệnh ghi trả sau 14–19 ms. Nút Media vẫn được xử lý qua tiến trình riêng.
- Helper + typecheck + desktop build đạt; 50 kiểm thử desktop đạt trong phiên Windows có phần cứng. Android `assembleDebug`, `assembleDebugAndroidTest`, 33 unit test đạt. Kiểm thử thiết bị về bố cục ngang thấp/font lớn, đóng/mở đăng ký spectrum và coalescing: 3/3 đạt. Kiểm thử latency dùng Canvas với đồng hồ hiển thị thật: 749 khung trong 24 giây, đạt (tắt luồng trước khi đóng ActivityScenario để teardown không chờ Canvas đang chuyển động).
- Hai kiểm thử USB trực tiếp cuối cùng đạt: Canvas nhận luồng mới nhất; chuyển sang Điều khiển nhanh/Nhạc dừng nhận phổ; quay lại Tổng quan khôi phục; Pause trên phiên Chrome đưa phổ về 0, Play có tín hiệu trở lại; Home dừng kết nối, quay lại và kết nối lại có dữ liệu, danh sách nút/Nhạc còn nguyên. Không phát sinh lỗi Media hoặc âm lượng trong các lượt thử này. Đã cài APK cuối và mở lại hai app với trace tắt.

Log chi tiết cục bộ nằm ở `D:\CaNhan\.usb-deck-tools\spectrum-*` (timestamp, mức dải tần và kết quả thử, không có dữ liệu âm thanh thô). Chế độ bình thường không bật trường `trace` hay log đo từng khung.
