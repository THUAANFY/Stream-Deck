# USB Deck — bảng điều khiển USB

Hai app chạy cục bộ qua cáp USB, dùng ADB reverse + WebSocket tại `127.0.0.1:8765`. Tạo nút mở liên kết hoặc phần mềm trên Windows, chọn ảnh icon riêng rồi bấm trên Android. Tổng quan gồm đồng hồ, media Windows, âm lượng, độ sáng màn hình chính và pin điện thoại. Trang Điều khiển nhanh giữ lưới 24 vị trí, gồm nút đã gán và ô giữ chỗ. Lịch tháng đã được bỏ khỏi giao diện. Công cụ và thư viện đều miễn phí.

## Dùng bản Windows đã cài (không cần VS Code)

Bộ cài: [`desktop/dist/usb-deck-1.0.1-setup.exe`](desktop/dist/usb-deck-1.0.1-setup.exe). Chạy file này để cài hoặc cập nhật cho tài khoản Windows hiện tại, sau đó mở **USB Deck** từ Start Menu hoặc shortcut Desktop. Bản cài kèm ADB; không cần Node.js, Android SDK, `npm run dev` hay thư mục mã nguồn để sử dụng.

1. Mở **USB Deck** trên Windows. Chỉ chạy một bản Windows để tránh tranh cổng `8765`.
2. Cắm cáp dữ liệu, bật USB debugging và xác nhận tin cậy trên điện thoại.
3. App Windows tự nhận điện thoại và tạo ADB reverse. Khi thấy **USB đã sẵn sàng**, mở USB Deck trên Android và bấm **Kết nối USB**. Không cần chạy lệnh.
4. Sau khi rút/cắm lại, Windows tự khôi phục mapping; bấm **Kết nối USB** lại trên điện thoại.

Lần đầu phải bật USB debugging và chấp nhận tin cậy trên Android. Nếu báo chưa được cấp quyền, mở khóa điện thoại để xác nhận. Chỉ cắm một điện thoại USB khi sử dụng. Máy Windows mới vẫn cần driver USB của nhà sản xuất nếu Windows chưa nhận thiết bị.

Cấu hình và bản sao ảnh tiếp tục nằm trong `%APPDATA%\USB Deck`; bản cài giữ nguyên dữ liệu cũ. APK hiện tại: [`android/app/build/outputs/apk/debug/app-debug.apk`](android/app/build/outputs/apk/debug/app-debug.apk). Samsung đang có đúng APK này, không cần cài lại.

Chi tiết đóng gói và các mục đã kiểm tra: [bản Windows dùng hằng ngày](desktop/docs/windows-daily-release.md).

## Thư viện Nhạc

Windows có hai tab: **Điều khiển nhanh** giữ nguyên mọi nút cũ (kể cả URL), và **Nhạc** là thư viện liên kết độc lập, ban đầu trống. Bấm **Thêm nhạc**, nhập tên, URL HTTP/HTTPS và chọn ảnh PNG/JPG/WebP nếu muốn. Có thể sửa, xóa và đổi thứ tự trong tab Nhạc; danh sách dài được phân trang theo chiều cao cửa sổ.

Android có ba trang **Tổng quan · Điều khiển nhanh · Nhạc**. Trang Nhạc dùng thẻ và nút chuyển nhóm, không cuộn dọc. Chạm thẻ để mở liên kết bằng trình duyệt mặc định trên Windows; mất USB vẫn giữ thư viện nhưng khóa thao tác. Phạm vi chỉ mở liên kết, không đăng nhập hoặc tự phát nhạc.

Cấu hình Nhạc lưu riêng ở `app.getPath('userData')/music.json`, tối đa 64 mục, ID bắt đầu bằng `music-`. Ảnh gốc và thumbnail được sao chép vào `music-icons/`; di chuyển ảnh nguồn không làm mất icon. File `buttons.json`, ảnh và thứ tự nút cũ không bị chuyển đổi. Nhạc không chiếm 24 ô Điều khiển nhanh.

WebSocket gửi `music_layout` với `items` gồm `id`, `label`, `order`, `source`, `icon` và `imageData` tùy chọn ngay khi kết nối và sau khi lưu. Android gửi `{"type":"open_music","requestId":"...","musicId":"..."}`; Windows tra ID trong kho Nhạc riêng rồi trả `result`. URL đích luôn ở Windows. Link chia sẻ có tham số được giữ sau khi bỏ khoảng trắng hai đầu.

## Spectrum âm thanh

Tổng quan có 20 cột phổ âm thanh dưới đồng hồ, phía trên pin/USB. Helper `--spectrum` đọc WASAPI loopback từ đầu ra mặc định (`eRender/eMultimedia`), tính FFT Hann chồng lấp theo sample rate: ở 48 kHz dùng 2048 mẫu (42,7 ms), bước 600 mẫu (12,5 ms). Các kênh được cộng theo năng lượng để stereo ngược pha không bị triệt tiêu. Bộ phát hiện tăng năng lượng bass/low-mid dùng nền thích ứng và chống lặp với bass kéo dài. Chỉ 20 mức 0–1 được gửi, khoảng 35 khung/giây; không dùng microphone, không ghi tệp hoặc truyền âm thanh thô.

Android gửi `{"type":"watch_spectrum","requestId":"...","enabled":true}` khi Tổng quan thực sự ở tiền cảnh và dừng khi vuốt tab, rời app hoặc mất USB. Windows gửi `{"type":"spectrum_state","bands":[...]}` cho các kết nối đã đăng ký. Helper, Electron và Android chỉ giữ mẫu mới nhất; tunnel chậm bỏ khung spectrum để không làm chậm lệnh điều khiển. Electron chuyển tiếp ngay khi có khung mới (tối đa 40 Hz), không chờ một vòng polling nữa. Canvas dùng một vòng theo nhịp màn hình cho cả 20 cột: tăng 90% trong 8 ms, hạ 90% trong khoảng 100 ms (nhanh ở đầu, dịu gần đáy). Mẫu quá 120 ms trở về mục tiêu 0; mất USB thì hạ về nghỉ, rời Tổng quan thì dừng vòng vẽ. Spectrum có tiến trình riêng với Media/âm lượng/độ sáng; đầu ra mặc định được kiểm tra lại mỗi 500 ms trong lúc thu. Cách đo timestamp và kết quả lần kiểm tra luồng Windows nằm trong [chẩn đoán độ trễ](desktop/docs/spectrum-latency.md).

## Cấu trúc mã nguồn

```text
desktop/src/main/button-store.ts       Kiểm tra, lưu JSON và giữ ID nút
desktop/src/main/icon-store.ts         Kho ảnh gốc và thumbnail PNG
desktop/src/main/native-images.ts      Sharp: kiểm tra/thu nhỏ PNG, JPG, WebP
desktop/src/main/action-runner.ts      Thực thi cấu hình đã lưu
desktop/src/main/windows-actions.ts    Kiểm tra và mở shortcut Windows
desktop/src/main/usb-server.ts         WebSocket, bố cục, Notepad và âm lượng
desktop/src/preload/                   API IPC cụ thể cho React
desktop/src/renderer/src/components/   Danh sách và form chỉnh nút
desktop/src/main/system-service.ts    Kênh helper màn hình/media, độc lập với âm lượng
desktop/native/volume-helper/          C# Core Audio, SendInput, WMI/DDC/CI và GSMTC
android/                              Kotlin + Compose + Material 3 + OkHttp
android/app/src/main/java/com/phi/usbdeck/controls/  Lưới nút và ảnh icon
```

## Build và chạy

Môi trường đã kiểm tra: Windows 11, Node.js 22.19.0 LTS, npm 10.9.3, JDK 21, Android SDK 35/Build Tools 35.0.0. Giữ Execution Policy và dùng `npm.cmd`.

```powershell
cd D:\CaNhan\Stream-Deck\desktop
npm.cmd ci
npm.cmd run typecheck
npm.cmd run build
# Đóng phiên desktop đang giữ cổng 8765 trước khi chạy test server.
npm.cmd test
npm.cmd run lint
Remove-Item Env:ELECTRON_RUN_AS_NODE -ErrorAction SilentlyContinue
npm.cmd run dev
```

Các script `predev`, `prestart`, `prebuild`, `pretest` tự build helper nếu cần. Script dùng `csc.exe` của .NET Framework 4.x trên Windows; không cần .NET SDK. Đóng desktop trước khi sửa/build lại C# để tránh khóa file helper. Helper ở `desktop/resources/volume-helper/`, được Git bỏ qua. Đóng gói Windows bằng `npm.cmd run build:win`; kết quả kiểm tra bản cài nằm trong [hướng dẫn bản Windows](desktop/docs/windows-daily-release.md).

```powershell
cd D:\CaNhan\Stream-Deck\android
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
$env:GRADLE_USER_HOME = 'D:\CaNhan\.usb-deck-tools\gradle-cache'
.\gradlew.bat assembleDebug
```

APK: `android/app/build/outputs/apk/debug/app-debug.apk`. Giữ Kotlin/Compose Compiler 2.1.20, AGP 8.9.2, Gradle Wrapper 8.11.1, minSdk 26, compile/targetSdk 35. `local.properties`, cache và khóa ký riêng của máy được Git bỏ qua; giữ npm lockfile và toàn bộ Gradle Wrapper.

## Kết nối USB

1. Mở bản cài USB Deck từ Start Menu. Khi phát triển mã nguồn mới dùng `npm.cmd run dev`; chỉ mở một phiên USB Deck.
2. Cắm cáp truyền dữ liệu, bật USB debugging, mở khóa Android và xác nhận khóa RSA.
3. Windows tự nhận điện thoại và tạo mapping `tcp:8765`. Không cần mở PowerShell.

4. Mở USB Deck trên Android. Chỉ khi cần cài lại APK thủ công mới dùng các lệnh dành cho phát triển sau:

   ```powershell
   cd D:\CaNhan\Stream-Deck
   $adb = "$env:LOCALAPPDATA\Programs\usb-deck\resources\platform-tools\adb.exe"
   & $adb -d install --no-streaming -r .\android\app\build\outputs\apk\debug\app-debug.apk
   & $adb -d shell am start -W -n com.phi.usbdeck/.MainActivity
   ```

5. Bấm **Kết nối USB**, chờ trạng thái kết nối và âm lượng được đồng bộ. Vuốt sang trang **Điều khiển nhanh** rồi bấm nút đã tạo trên Windows.
6. Khi rút cáp, bố cục được giữ nhưng các nút bị khóa. Cắm lại, Windows tự tạo lại mapping rồi bạn bấm **Kết nối USB** trên điện thoại. Chuyển app Android sang nền cũng đóng kết nối. Các widget điện thoại vẫn chạy độc lập.

## Tạo và sửa nút

Trong **Nút điều khiển**, bấm **Thêm nút**, nhập tên và tùy chọn **Chọn ảnh**. Hỗ trợ PNG, JPG/JPEG, WebP tối đa 8 MB và 4096 × 4096 pixel. Có xem trước, **Đổi ảnh**, **Xóa ảnh**; không có ảnh thì dùng icon mặc định theo loại nút.

Form chỉ có hai loại hành động:

- **Mở liên kết**: nhập URL `http://` hoặc `https://`, ví dụ `https://www.youtube.com/`. Form báo lỗi ngay khi sai. Windows mở bằng trình duyệt mặc định.
- **Mở phần mềm**: chọn sẵn **File Explorer**, hoặc dùng **Chọn ứng dụng** để chọn `.exe` / `.lnk` bằng hộp thoại Windows. App không ghi cứng đường dẫn VS Code, Zalo hay Chrome. `.exe` được chạy trực tiếp với `shell:false`; `.lnk` được kiểm tra đích và mở bằng Electron `shell.openPath`. Nếu phần mềm bị di chuyển/gỡ, chọn lại file.

**Lưu** ghi và đồng bộ ngay, **Hủy** bỏ thay đổi của nút. Dùng **Sửa**, **Xóa**, **Lên/Xuống** trên mỗi dòng. Thứ tự Windows là thứ tự Android; tối đa 64 nút, tên tối đa 60 ký tự.

Nút từ bước 5 cũ giữ nguyên ID, dữ liệu và hành động, không tự chuyển đổi hay xóa. Nút thư mục/phím tắt cũ vẫn chạy. Khi sửa chúng, có thể chỉ đổi tên/ảnh và giữ hành động cũ, hoặc chủ động chọn một trong hai loại mới. Đặc biệt nút “Youtube” cũ vẫn là Ctrl+Y cho đến khi bạn tự đổi sang **Mở liên kết**.

## Dữ liệu và giao thức

Cấu hình ở `buttons.json` trong Electron `app.getPath('userData')`; trên máy này là `%APPDATA%\USB Deck\buttons.json`. ID được giữ khi sửa/di chuyển. Main ghi file tạm và đồng bộ xuống đĩa trước khi thay file chính; chỉ kích hoạt/gửi bố cục sau khi ghi thành công. Nếu JSON lỗi, app giữ nguyên file, hiện đường dẫn và khóa ghi. Sao lưu rồi sửa/đổi tên file, mở lại app để khôi phục.

Ảnh gốc được sao chép vào `button-icons/` cạnh JSON, kèm thumbnail PNG tối đa 96 × 96 pixel / 48 KiB. JSON lưu `imageRef` theo nội dung ảnh; di chuyển/xóa ảnh gốc không làm mất icon. [Sharp](https://sharp.pixelplumbing.com/install/) xử lý ảnh trong main, cài cùng dependencies bằng `npm.cmd ci`. Nếu ảnh lưu bị hỏng/mất, app báo rõ và dùng icon mặc định, giữ lại nút để bạn chọn lại ảnh.

Windows gửi bố cục ngay sau `hello` và sau mỗi lần lưu, kể cả danh sách rỗng. Android chỉ nhận ID, tên, thứ tự, loại hành động, mã icon và thumbnail. URL, đường dẫn và các phím tắt cũ ở lại Windows.

```json
{"type":"button_layout","buttons":[{"id":"...","label":"YouTube","icon":"browser","order":0,"actionType":"link","imageData":"data:image/png;base64,..."}]}
{"type":"run_action","requestId":"...","buttonId":"..."}
{"type":"result","requestId":"...","ok":true}
{"type":"result","requestId":"...","ok":false,"error":"Thông báo ngắn"}
```

Bố cục giới hạn 5 MiB; Android đã tăng giới hạn nhận tương ứng, đủ 64 thumbnail ở kích thước tối đa. Giới hạn thông điệp Android → Windows vẫn là 4096 byte vì chỉ cần ID/lệnh. JSON và kiểu dữ liệu luôn được kiểm tra. Mỗi nút chờ tối đa 8 giây, khóa riêng trong lúc chờ; mất kết nối/hết hạn thì kết thúc chờ. Khi hết hạn, kiểm tra Windows trước khi bấm lại.

Các lệnh Notepad và âm lượng giữ giao thức cũ (`open_notepad`, `get_volume`, `set_volume`, `set_mute`, `volume_state`, `volume_error`). Helper Core Audio dùng đầu ra mặc định, đo lại sau lệnh, chỉ polling 500 ms khi có client. Âm lượng và mute độc lập. Phím tắt cũ dùng SendInput trên cửa sổ Windows đang có tiêu điểm; không có phần tạo phím tắt mới trong form.

## Xử lý nhanh

- **`unauthorized`**: mở khóa điện thoại, xác nhận tin cậy máy tính/khóa RSA.
- **Không thấy `adb`**: thêm `platform-tools` vào PATH như trên, hoặc dùng đường dẫn đầy đủ đến `adb.exe` trong SDK.
- **Nhiều thiết bị**: dùng `-s SERIAL` thay `-d` ở các lệnh reverse/install/shell.
- **Cổng 8765 bận**: đóng phiên USB Deck trùng. Dùng `Get-NetTCPConnection -LocalPort 8765 -State Listen | Select-Object LocalAddress,OwningProcess` để xác định tiến trình.
- **Mất mapping**: kiểm tra cáp/USB debugging, chạy lại reverse rồi bấm kết nối.
- **APK khác chữ ký**: build bằng cùng khóa debug của tài khoản Windows đã dùng để cài. APK bàn giao lần này dùng khóa có sẵn của ADMIN.
- **Helper/Core Audio lỗi**: chọn đầu ra Windows khả dụng; nếu helper dừng, đóng app, chạy `npm.cmd run build:helper` rồi mở lại.

## Kiểm tra các bước trước

- TypeScript, build desktop/helper, ESLint và Android `assembleDebug` thành công. 26 test desktop, 9 unit test Android và 3 test giao diện trên Samsung SM-N9500/API 28 đạt.
- Samsung thật: YouTube có ảnh riêng mở đúng website bằng trình duyệt mặc định; File Explorer mở được; VS Code chạy được qua cả `.exe` và `.lnk` đã chọn trên máy.
- PNG, JPG và WebP chọn/hiện/lưu được. Đổi tên/icon/thứ tự giữ ID và đồng bộ sang Android. Mở lại Electron sau khi di chuyển ảnh JPG gốc: nút và thumbnail giữ nguyên.
- Shortcut kiểm thử có đích không còn tồn tại trả lỗi trên Android; khôi phục đích thì chạy lại được. Dữ liệu nút cũ được giữ nguyên. Đã kiểm tra bố cục 64 ảnh vượt giới hạn nhận cũ, dữ liệu lỗi và thao tác ghi thất bại.
- Các widget địa phương và lưới chữ lớn được kiểm tra trên Samsung. Đóng/mở lại desktop và kết nối lại USB nhận đúng bố cục.
- Nút Notepad cũ, thanh âm lượng và mute vẫn điều khiển Windows được; đã trả âm lượng về mức đo trước lượt thử. Đã xóa các nút kiểm thử qua UI và đối chiếu cấu hình còn lại với bản gốc: ID, tên, thứ tự và hành động cũ giữ nguyên.

Pin laptop, lịch hẹn và đóng gói dùng hằng ngày để bước sau.


## Tổng quan: độ sáng và media Windows

Trang 1 dùng hai vùng: đồng hồ/ngày và media bên trái; âm lượng/độ sáng bên phải. Hàng dưới giữ pin điện thoại, USB và nút kết nối lại. Hai thanh trượt khóa thao tác vuốt trang khi kéo. Trang 2 vẫn là lưới 8 × 3, không cuộn; ô trống chỉ có viền nét đứt và dấu cộng, không gửi lệnh.

Độ sáng áp dụng cho **màn hình chính hiện tại**, không phải lớp phủ màu. Helper kiểm tra màn hình bằng WMI cho panel tích hợp, hoặc DDC/CI (High-Level Monitor API/VCP 0x10) cho màn hình rời. Đọc được mức thật mới bật thanh trượt; màn hình không hỗ trợ hiện thông báo và bị khóa. Với màn hình rời, bật DDC/CI trong menu màn hình nếu thiết bị có hỗ trợ. Một số panel chỉ nhận mức theo nấc nên số đo lại có thể khác mức kéo.

Khi kéo, Android cập nhật ngay và gộp lệnh tối đa khoảng 5 lần/giây; thả tay gửi mức cuối rồi đọc lại. Windows chỉ theo dõi độ sáng mỗi 2 giây khi có client USB. Thao tác WMI/DDC/CI và metadata chạy ở tiến trình helper riêng (`--system`) để không chặn Core Audio hoặc phím tắt. Đóng Electron sẽ đóng cả hai tiến trình helper.

Media đọc và điều khiển phiên hiện tại qua **Windows Global System Media Transport Controls**: tiêu đề, nghệ sĩ/kênh nếu được cung cấp, nguồn và trạng thái phát/tạm dừng. Cập nhật theo sự kiện đổi metadata, playback và phiên; kết nối lại đọc trạng thái mới. Chrome/Edge được hiển thị bằng tên trình duyệt nếu Windows chỉ cung cấp nguồn trình duyệt. Không có phiên thì hiện “Chưa có nội dung đang phát”. Không đăng nhập dịch vụ hoặc tải ảnh bìa. Ba nút Prev, Play/Pause và Next chỉ được bật khi phiên hiện tại hỗ trợ thao tác tương ứng.

Build helper dùng .NET Framework 4.x và WinMetadata có sẵn trong Windows; không cần cài Windows SDK hoặc .NET SDK. GSMTC cần Windows 10 1809 trở lên. Lệnh build desktop/helper và Android ở trên giữ nguyên.

```json
{"type":"set_brightness","requestId":"...","level":75}
{"type":"get_brightness","requestId":"..."}
{"type":"brightness_state","supported":true,"level":75,"monitor":"Màn hình chính","revision":1}
{"type":"brightness_state","supported":false,"level":null,"monitor":"Màn hình chính","reason":"Màn hình này không hỗ trợ chỉnh độ sáng","revision":2}
{"type":"media_state","hasSession":true,"sessionId":"opaque-session-id","title":"Tên nội dung","artist":"Tên kênh","source":"Google Chrome","playback":"playing","canPlay":false,"canPause":true,"canPrevious":false,"canNext":false,"revision":1}
```

`level` chỉ nhận số nguyên 0–100. Kết quả lệnh giữ `result`/`requestId` như trước. `brightness_error`/`media_error` báo lỗi riêng, không làm mất điều khiển âm lượng hoặc nút đã gán. Android dùng revision để bỏ trạng thái cũ; nhận trạng thái không tạo lệnh ngược. Mất USB hủy chờ, khóa điều khiển và giữ bố cục nút; cắm lại và bấm kết nối để lấy snapshot mới.

API tham khảo: [WMI brightness](https://learn.microsoft.com/en-us/windows/win32/wmicoreprov/wmimonitorbrightness), [DDC/CI brightness](https://learn.microsoft.com/en-us/windows/win32/api/highlevelmonitorconfigurationapi/nf-highlevelmonitorconfigurationapi-getmonitorbrightness), [GSMTC session manager](https://learn.microsoft.com/en-us/uwp/api/windows.media.control.globalsystemmediatransportcontrolssessionmanager).


## Kiểm tra lần cập nhật Tổng quan

- Helper, typecheck/build desktop và ESLint đạt; 31 test desktop đạt. Android `assembleDebug`, 26 unit test và 11 kiểm thử giao diện/giao thức trên Samsung SM-N9500/API 28 đạt.
- Thử thật qua WebSocket và Samsung: độ sáng WMI 100% → 95% rồi khôi phục 100%; âm lượng/mute, nút website/phần mềm và kết nối lại nhận snapshot mới hoạt động. Không sửa cấu hình nút đang lưu.
- GSMTC đã đọc được tiêu đề/kênh từ Chrome; sự kiện tạm dừng/phát lại được xác minh ở helper Windows và đã khôi phục playback. Kiểm thử sự kiện media trực tiếp trên Samsung bị bỏ qua vì lúc chạy không có phiên đang phát.
- Màn hình không hỗ trợ, chưa có media, chuyển phiên, metadata dài, revision cũ và dữ liệu sai được kiểm tra bằng dữ liệu kiểm thử. Chữ thứ/ngày được thống nhất để Android và JDK không khác cách viết hoa.
- Còn cần thử màn hình rời DDC/CI thật, đổi bài/video và trạng thái media trên điện thoại khi nội dung đang phát, cùng rút/cắm cáp thật. Sau khi ADB nối lại, tạo lại reverse rồi bấm Kết nối USB.


## Điều khiển ô Media

### Phím tắt Windows bên dưới Media

Hàng nút cố định theo thứ tự: **Tab trước** (Ctrl + Shift + Tab), **Tab kế** (Ctrl + Tab),
**Đổi cửa sổ** (Alt + Tab), **Task View** (Win + Tab), **Hiện desktop** (Win + D).
Chọn cửa sổ đích trên Windows trước khi bấm ở điện thoại. USB Deck gửi phím tới cửa sổ đang có tiêu điểm,
không đưa app desktop của USB Deck lên trước. Alt được nhả sau một lần đổi cửa sổ.

Hàng phím tắt hoạt động ngay cả khi chưa có phiên Media. Mất USB thì cả hàng bị khóa và giữ vị trí.
Mỗi nút khóa riêng trong lúc chờ kết quả; lỗi hoặc quá 8 giây sẽ mở lại nút và hiện thông báo ngắn.
Giao thức chỉ nhận ID cố định, không nhận tổ hợp phím tùy ý từ Android:

```json
{"type":"windows_shortcut","actionId":"task_view","requestId":"..."}
{"type":"result","requestId":"...","ok":true}
```

Các ID còn lại là `tab_previous`, `tab_next`, `switch_window`, `show_desktop`.
Windows ánh xạ ID và dùng lại helper `SendInput` hiện có, gửi đủ sự kiện nhấn/nhả.
Nếu cửa sổ đích chạy quyền quản trị hoặc đang giữ phím bổ trợ trên bàn phím vật lý, Windows/helper có thể từ chối;
thông báo được trả về điện thoại để thử lại.

Kiểm tra cập nhật này: 40 kiểm tra desktop, typecheck/build desktop và helper, Android `assembleDebug` đạt;
6 kiểm tra UI/client trên Samsung đạt. Lượt kiểm tra USB thật đã bấm cả 5 nút từ Samsung:
Chrome đổi đúng giữa hai tab thử, Alt + Tab chuyển sang Notepad và nhả Alt,
Win + Tab mở **Task View**, Win + D hiện desktop; đã khôi phục các cửa sổ sau khi thử.

### Điều khiển phiên phát

Ô Media giữ vùng tiêu đề tối đa 2 dòng, dòng phụ 1 dòng và ba nút ở bên phải. Nút giữa hiện Pause khi Windows đang phát và Play khi tạm dừng; giao diện chỉ đổi theo trạng thái thật. Vùng nút và chiều cao khối được giữ khi đổi nội dung, chờ phản hồi, lỗi hoặc không có phiên. Nút bị khóa riêng trong lúc chờ, khi mất USB hoặc khi ứng dụng phát không hỗ trợ thao tác đó.

```json
{"type":"media_control","requestId":"...","sessionId":"opaque-session-id","action":"pause"}
{"type":"result","requestId":"...","ok":true}
```

`action` chỉ nhận `previous`, `play`, `pause`, `next`. Android gửi mã phiên đã gắn với ô đang hiển thị. Helper Windows kiểm tra lại đúng phiên COM và các cờ `IsPlayEnabled`, `IsPauseEnabled`, `IsPreviousEnabled`, `IsNextEnabled` ngay trước khi gọi GSMTC. Mã phiên thay đổi khi đổi phiên hoặc khởi động lại helper; lệnh cũ bị từ chối và đồng bộ lại, không được chuyển sang ứng dụng khác. Nút giữa gửi Play/Pause tường minh, không gửi phím media toàn hệ thống.

Kết quả giữ quy ước `requestId`/`result`. Android chờ tối đa 8 giây, sau đó bỏ trạng thái chờ và cho thử lại; mất USB hoặc đổi phiên cũng kết thúc chờ. Lỗi/hết hạn hiển thị ngắn trong ô. Hết hạn lệnh media không dừng tiến trình helper; metadata và các phần còn lại tiếp tục hoạt động. Khi Windows hoặc trình duyệt đổi nội dung, playback hay khả năng điều khiển, trạng thái mới tự gửi qua USB.

API tham khảo: [GSMTC session actions](https://learn.microsoft.com/en-us/uwp/api/windows.media.control.globalsystemmediatransportcontrolssession), [capabilities](https://learn.microsoft.com/en-us/uwp/api/windows.media.control.globalsystemmediatransportcontrolssessionplaybackcontrols).


### Kiểm tra nâng cấp Media

- Helper Windows, desktop typecheck/build, ESLint và Android `assembleDebug` đạt. 33 test desktop ban đầu và 6 test system-service sau khi bổ sung kiểm thử timeout đều đạt; Android có 29 unit test, 9 kiểm thử UI/client và 2 kiểm thử USB thật đạt.
- Samsung SM-N9500/API 28 điều khiển Play/Pause của phiên Chrome đang hiển thị; thao tác trực tiếp trên Windows cũng tự đổi icon/trạng thái trên Samsung. Đã khôi phục trạng thái phát ban đầu sau kiểm thử.
- Phiên video Chrome đang dùng báo không hỗ trợ Prev/Next, hai nút bị khóa đúng. Mã phiên giả/cũ bị helper từ chối. Dữ liệu kiểm thử xác minh đổi phiên, khả năng hỗ trợ từng nút, nhấn trùng, phản hồi lỗi, timeout, mất USB, tiêu đề dài và chữ hệ thống 2×.
- Chưa tìm thấy Spotify ở gói Appx, danh sách gỡ cài đặt hoặc vị trí cài thông thường. Còn cần thử Spotify và Prev/Next thật với một playlist/ứng dụng hỗ trợ; chuyển qua lại giữa hai ứng dụng media thật cũng cần kiểm tra thêm.
