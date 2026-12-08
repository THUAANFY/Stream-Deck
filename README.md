# USB Deck — bước 5

Hai app chạy cục bộ qua cáp USB, dùng ADB reverse + WebSocket tại `127.0.0.1:8765`. Tạo nút mở liên kết hoặc phần mềm trên Windows, chọn ảnh icon riêng rồi bấm trên Android. Giữ các nút cũ, Notepad, âm lượng Windows, pin điện thoại, đồng hồ và lịch tháng. Công cụ và thư viện đều miễn phí.

## Cấu trúc

```text
desktop/src/main/button-store.ts       Kiểm tra, lưu JSON và giữ ID nút
desktop/src/main/icon-store.ts         Kho ảnh gốc và thumbnail PNG
desktop/src/main/native-images.ts      Sharp: kiểm tra/thu nhỏ PNG, JPG, WebP
desktop/src/main/action-runner.ts      Thực thi cấu hình đã lưu
desktop/src/main/windows-actions.ts    Kiểm tra và mở shortcut Windows
desktop/src/main/usb-server.ts         WebSocket, bố cục, Notepad và âm lượng
desktop/src/preload/                   API IPC cụ thể cho React
desktop/src/renderer/src/components/   Danh sách và form chỉnh nút
desktop/native/volume-helper/          Helper C# Core Audio/SendInput của các bước trước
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

Các script `predev`, `prestart`, `prebuild`, `pretest` tự build helper nếu cần. Script dùng `csc.exe` của .NET Framework 4.x trên Windows; không cần .NET SDK. Đóng desktop trước khi sửa/build lại C# để tránh khóa file helper. Helper ở `desktop/resources/volume-helper/`, được Git bỏ qua. Không thay các script đóng gói hiện có; chưa kiểm tra lại đóng gói trong lần cập nhật này.

```powershell
cd D:\CaNhan\Stream-Deck\android
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
$env:GRADLE_USER_HOME = 'D:\CaNhan\.usb-deck-tools\gradle-cache'
.\gradlew.bat assembleDebug
```

APK: `android/app/build/outputs/apk/debug/app-debug.apk`. Giữ Kotlin/Compose Compiler 2.1.20, AGP 8.9.2, Gradle Wrapper 8.11.1, minSdk 26, compile/targetSdk 35. `local.properties`, cache và khóa ký riêng của máy được Git bỏ qua; giữ npm lockfile và toàn bộ Gradle Wrapper.

## Kết nối USB

1. Chạy desktop bằng `npm.cmd run dev`, chỉ mở một phiên USB Deck.
2. Cắm cáp truyền dữ liệu, bật USB debugging, mở khóa Android và xác nhận khóa RSA.
3. Trong PowerShell khác:

   ```powershell
   $env:Path = "$env:LOCALAPPDATA\Android\Sdk\platform-tools;$env:Path"
   adb devices -l
   adb -d reverse tcp:8765 tcp:8765
   adb -d reverse --list
   ```

4. Cài APK và mở app:

   ```powershell
   cd D:\CaNhan\Stream-Deck
   adb -d install --no-streaming -r .\android\app\build\outputs\apk\debug\app-debug.apk
   adb -d shell am start -W -n com.phi.usbdeck/.MainActivity
   ```

5. Bấm **Kết nối USB**, chờ trạng thái kết nối và âm lượng được đồng bộ. Cuộn đến **Điều khiển nhanh** rồi bấm nút đã tạo trên Windows.
6. Khi rút cáp, bố cục được giữ nhưng các nút bị khóa. Cắm lại, kiểm tra/tạo lại mapping rồi kết nối thủ công. Chuyển app Android sang nền cũng đóng kết nối. Các widget điện thoại vẫn chạy độc lập.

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

## Đã xác minh trong lần cập nhật này

- TypeScript, build desktop/helper, ESLint và Android `assembleDebug` thành công. 26 test desktop, 9 unit test Android và 3 test giao diện trên Samsung SM-N9500/API 28 đạt.
- Samsung thật: YouTube có ảnh riêng mở đúng website bằng trình duyệt mặc định; File Explorer mở được; VS Code chạy được qua cả `.exe` và `.lnk` đã chọn trên máy.
- PNG, JPG và WebP chọn/hiện/lưu được. Đổi tên/icon/thứ tự giữ ID và đồng bộ sang Android. Mở lại Electron sau khi di chuyển ảnh JPG gốc: nút và thumbnail giữ nguyên.
- Shortcut kiểm thử có đích không còn tồn tại trả lỗi trên Android; khôi phục đích thì chạy lại được. Dữ liệu nút cũ được giữ nguyên. Đã kiểm tra bố cục 64 ảnh vượt giới hạn nhận cũ, dữ liệu lỗi và thao tác ghi thất bại.
- Các widget địa phương và lưới chữ lớn được kiểm tra trên Samsung. Đóng/mở lại desktop và kết nối lại USB nhận đúng bố cục.
- Nút Notepad cũ, thanh âm lượng và mute vẫn điều khiển Windows được; đã trả âm lượng về mức đo trước lượt thử. Đã xóa các nút kiểm thử qua UI và đối chiếu cấu hình còn lại với bản gốc: ID, tên, thứ tự và hành động cũ giữ nguyên.

Dừng ở gán nút mở liên kết/phần mềm. Độ sáng, pin laptop, lịch hẹn và đóng gói dùng hằng ngày để bước sau.
