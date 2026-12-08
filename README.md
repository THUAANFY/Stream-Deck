# USB Deck — bước 3

Hai app chạy cục bộ qua cáp USB, dùng ADB reverse và WebSocket tại `127.0.0.1:8765`. Android mở Notepad, đọc/chỉnh âm lượng tổng và bật/tắt tiếng của thiết bị phát mặc định Windows. Công cụ và thư viện đều miễn phí.

```text
desktop/src/main/usb-server.ts      Giao thức WebSocket, Notepad và lệnh âm lượng
desktop/src/main/volume-service.ts  Một helper dài hạn, JSON qua stdin/stdout
desktop/native/volume-helper/      Mã C# gọi Windows Core Audio
desktop/scripts/                   Build helper bằng csc.exe có sẵn trên Windows
android/                          Kotlin + Compose + Material 3 + OkHttp
```

## Build và chạy

Máy đã kiểm tra: Windows 11, Node.js 22.19.0 LTS, npm 10.9.3, .NET Framework 4.8, JDK 21, SDK Platform 35 và Build Tools 35.0.0. Giữ nguyên Execution Policy, dùng `npm.cmd`.

```powershell
cd D:\CaNhan\Stream-Deck\desktop
npm.cmd ci
npm.cmd run build:helper
npm.cmd run typecheck
npm.cmd run build
# Cần đóng app đang giữ cổng 8765 trước khi chạy các kiểm thử server.
npm.cmd test
Remove-Item Env:ELECTRON_RUN_AS_NODE -ErrorAction SilentlyContinue
npm.cmd run dev
```

`predev`, `prestart`, `prebuild` và `pretest` tự build helper trên Windows nếu mã nguồn thay đổi. Không cần chạy helper thủ công hoặc cài thêm .NET SDK: script tìm `csc.exe` trong .NET Framework 4.x của Windows. Kết quả ở `desktop/resources/volume-helper/UsbDeck.VolumeHelper.exe`, được Git bỏ qua. Đóng app trước khi build lại mã C# để tránh khóa file đang chạy.

Build Android ở terminal khác:

```powershell
cd D:\CaNhan\Stream-Deck\android
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
$env:GRADLE_USER_HOME = 'D:\CaNhan\.usb-deck-tools\gradle-cache'
.\gradlew.bat assembleDebug
```

APK: `android/app/build/outputs/apk/debug/app-debug.apk`.
Giữ AGP 8.9.2, Gradle Wrapper 8.11.1, Kotlin/Compose Compiler 2.1.20, minSdk 26 và compile/target SDK 35. `local.properties` là cấu hình SDK riêng của máy, không đưa vào Git. Giữ npm lockfile và toàn bộ Gradle Wrapper trong dự án.

## Kết nối và thử trên điện thoại

1. Chạy desktop bằng `npm.cmd run dev`, giữ cửa sổ mở. Chỉ chạy một phiên USB Deck.
2. Cắm cáp truyền dữ liệu, bật USB debugging, mở khóa Android và xác nhận khóa RSA.
3. Trong terminal PowerShell khác:

   ```powershell
   $env:Path = "$env:LOCALAPPDATA\Android\Sdk\platform-tools;$env:Path"
   adb devices -l
   adb -d reverse tcp:8765 tcp:8765
   adb -d reverse --list
   ```

   Thiết bị phải ở trạng thái `device`; danh sách reverse phải có `tcp:8765 tcp:8765`.

4. Cài APK mới và mở app:

   ```powershell
   cd D:\CaNhan\Stream-Deck
   adb -d install -r .\android\app\build\outputs\apk\debug\app-debug.apk
   adb -d shell am start -W -n com.phi.usbdeck/.MainActivity
   ```

5. Bấm **Kết nối USB**, chờ số đo trong **Âm lượng máy tính**. Kéo 30% lên 70%, kiểm tra Windows; thử **Tắt tiếng/Bật tiếng** ở cả điện thoại và Windows. Chỉnh bằng phím âm lượng hoặc thanh hệ thống Windows để kiểm tra Android cập nhật ngược. Thử nút **Mở Notepad** như bước 2.
6. Rút cáp khoảng 5 giây: Android báo mất kết nối và vô hiệu hóa điều khiển. Cắm lại, kiểm tra/tạo lại mapping, bấm kết nối lại; âm lượng phải lấy mới từ Windows. Khi app Android chuyển nền, kết nối cũng được đóng và phải kết nối lại thủ công.
7. Thử đổi đầu ra mặc định giữa loa/tai nghe trong Windows. Nếu không có thiết bị phát, Android phải hiện lỗi thay vì báo âm lượng 0%.

## Cơ chế và giao thức

Helper dùng `IMMDeviceEnumerator.GetDefaultAudioEndpoint(eRender, eMultimedia)` và `IAudioEndpointVolume` cho âm lượng tổng, không chỉnh âm lượng riêng từng ứng dụng. Electron giữ một tiến trình helper ẩn trong suốt phiên chạy; không sinh tiến trình theo từng nấc thanh trượt. Helper thoát khi stdin đóng hoặc Electron tắt.

Polling 500 ms chỉ bật khi có client WebSocket; tắt khi client cuối ngắt kết nối. Mỗi lần đọc đều tìm lại thiết bị phát mặc định nên cập nhật khi đổi đầu ra. Chỉ phát tự động khi trạng thái thay đổi; client mới luôn được đọc ngay. Sau mỗi lệnh đặt âm lượng/mute, helper đọc lại Core Audio trước khi báo thành công. Hai thao tác độc lập: đặt âm lượng không tự bật tiếng, đặt mute không đổi phần trăm.

| Android → Windows | Dữ liệu thêm |
| --- | --- |
| `open_notepad` | Không |
| `get_volume` | Không |
| `set_volume` | `level`: số nguyên 0–100 |
| `set_mute` | `muted`: boolean |

Mọi lệnh có `requestId` là chuỗi không trống, tối đa 128 ký tự. Server từ chối JSON/kiểu dữ liệu sai và lệnh ngoài danh sách; chỉ bind loopback. Notepad dùng executable cố định và `shell:false` như trước.

```json
{"type":"volume_state","level":35,"muted":false,"revision":12}
{"type":"volume_error","error":"Không có thiết bị phát mặc định khả dụng trên Windows."}
{"type":"result","requestId":"...","ok":true}
{"type":"result","requestId":"...","ok":false,"error":"Thông báo lỗi ngắn"}
```

`revision` tăng trong một phiên Electron để bỏ qua trạng thái cũ; Android đặt lại mốc khi kết nối lại. Trong lúc kéo, Android giữ giá trị dưới tay, gộp giá trị mới nhất và gửi tối đa khoảng mỗi 120 ms với một lệnh trung gian đang chờ. Khi thả, gửi ngay giá trị cuối rồi đọc mới từ Windows sau khi nhận kết quả. Phản hồi cũ không kéo ngược thanh trượt. Cập nhật do Windows gửi không tự sinh thêm lệnh. Chưa có số đo sẽ hiện chờ đồng bộ; mất kết nối hoặc lỗi thiết bị sẽ khóa điều khiển. Notepad và âm lượng có request/timeout riêng.

## Bản Windows đóng gói

```powershell
cd D:\CaNhan\Stream-Deck\desktop
npm.cmd run build:unpack
& '.\dist\win-unpacked\USB Deck.exe'
# Khi cần bộ cài Windows:
npm.cmd run build:win
```

Bản dev tìm helper trong `desktop/resources/volume-helper/`. Electron Builder dùng `extraResources` để đặt helper ở `dist/win-unpacked/resources/volume-helper/`, ngoài `app.asar`; bản đóng gói lấy đường dẫn từ `process.resourcesPath`. Không đưa mã C#, script build và kiểm thử vào app đóng gói.

## Xử lý nhanh

- **`unauthorized`**: mở khóa điện thoại và xác nhận khóa RSA; nếu cần, thu hồi USB debugging authorizations rồi cắm lại.
- **Không thấy `adb`**: thêm `platform-tools` vào PATH như trên, hoặc dùng `& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" devices -l` với đường dẫn SDK thực tế.
- **Nhiều thiết bị**: `-d` chọn điện thoại USB; nếu có nhiều điện thoại, thay bằng `-s SERIAL` ở mọi lệnh reverse/install/shell.
- **Cổng 8765 bận**: đóng phiên USB Deck trùng. Kiểm tra bằng `Get-NetTCPConnection -LocalPort 8765 -State Listen | Select-Object LocalAddress,OwningProcess`, rồi `Get-Process -Id PID`. Chỉ đóng tiến trình bạn nhận diện được.
- **Mất kết nối/mapping**: kiểm tra cáp có truyền dữ liệu, USB debugging, `adb devices -l`; tạo lại reverse rồi bấm kết nối lại. Giữ cáp ổn định trong lúc cài APK. Nếu cài streaming lỗi, thử `adb -d install --no-streaming -r .\android\app\build\outputs\apk\debug\app-debug.apk`.
- **Helper không khởi chạy**: đóng desktop, chạy `npm.cmd run build:helper`, xác nhận file exe tồn tại rồi mở lại. Cần Windows có .NET Framework 4.x và csc.exe. Máy khác chỉ cần runtime Framework tương thích để chạy helper đã đóng gói.
- **Không có thiết bị phát/Core Audio lỗi**: chọn thiết bị đầu ra khả dụng trong Windows và kiểm tra dịch vụ Windows Audio. Khi thiết bị trở lại, polling cập nhật UI; nếu helper đã chết, mở lại desktop.

## Đã xác minh ngày 08/12/2026

- TypeScript, build desktop, build C# helper, lint các file thay đổi và `assembleDebug` đều thành công.
- 12 kiểm thử: giao thức cũ, dữ liệu âm lượng sai, giá trị đo khác yêu cầu, mute độc lập, phản hồi muộn, lỗi thiết bị/helper, polling theo client và đường dẫn helper.
- Windows thật: 30→70%, chỉnh mức khi đang mute, phím tăng âm lượng/mute cập nhật qua WebSocket; trạng thái không đổi không phát polling thừa. Helper giữ nguyên PID qua nhiều lệnh và qua kết nối lại, được dọn khi app thoát.
- Bản Windows `win-unpacked` đã build và chạy; xác nhận helper ở resources ngoài app.asar và server trả số đo Core Audio thật. Chưa tạo/kiểm tra bộ cài NSIS.
- Samsung SM-N9500/API 28: cài APK, nhận đúng 30%, kéo 30→70% làm Windows đổi đúng 70%; mute/unmute hai chiều; phím Windows đổi sang 72% thì Android cũng hiện 72%. Nút Notepad vẫn mở được và điện thoại nhận kết quả.
- Người dùng đã rút/cắm cáp thật; Android báo mất kết nối, mapping mất. Sau tạo lại mapping/kết nối, Android lấy mức mới 55% từ Windows.
- Chưa kiểm tra đổi đầu ra vật lý giữa nhiều loa/tai nghe hoặc máy hoàn toàn không có thiết bị phát; các nhánh lỗi/khôi phục đã có kiểm thử giả lập. Có thể thử theo mục 7.

Dừng ở âm lượng; pin, lịch, độ sáng và gán nút để bước sau.

Tham khảo: [Core Audio Endpoint Volume](https://learn.microsoft.com/en-us/windows/win32/api/endpointvolume/nn-endpointvolume-iaudioendpointvolume), [thiết bị phát mặc định](https://learn.microsoft.com/en-us/windows/win32/api/mmdeviceapi/nf-mmdeviceapi-immdeviceenumerator-getdefaultaudioendpoint), [ws](https://github.com/websockets/ws), [OkHttp](https://github.com/square/okhttp).
