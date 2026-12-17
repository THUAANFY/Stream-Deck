import { spawnSync } from 'node:child_process'
import { createHash } from 'node:crypto'
import { copyFile, mkdir, readFile, access, writeFile } from 'node:fs/promises'
import { homedir } from 'node:os'
import { join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { ANDROID_APP_ID, ANDROID_SIGNER_SHA256 } from '../src/shared/android-installer.ts'

if (process.platform !== 'win32')
  throw new Error('Build APK đi kèm bộ Windows trên Windows với JDK/Android SDK đã cài.')
const desktop = fileURLToPath(new URL('../', import.meta.url))
const android = resolve(desktop, '../android')
const sdk =
  process.env.ANDROID_HOME ||
  process.env.ANDROID_SDK_ROOT ||
  join(process.env.LOCALAPPDATA, 'Android', 'Sdk')
const java = process.env.JAVA_HOME ? join(process.env.JAVA_HOME, 'bin', 'java.exe') : 'java.exe'
const buildTools = join(sdk, 'build-tools', '35.0.0')
const signerJar = join(buildTools, 'lib', 'apksigner.jar')
const keystore =
  process.env.USB_DECK_ANDROID_KEYSTORE || join(homedir(), '.android', 'debug.keystore')
await access(keystore)
await access(signerJar)
// Invoke scripts through PowerShell's literal argument binding, not a composed cmd /c string.
const built = spawnSync(
  'powershell.exe',
  [
    '-NoProfile',
    '-Command',
    "$ErrorActionPreference = 'Stop'; & './gradlew.bat' --console=plain assembleDebug '-Pkotlin.compiler.execution.strategy=in-process'; exit $LASTEXITCODE"
  ],
  { cwd: android, stdio: 'inherit', windowsHide: true, shell: false }
)
if (built.error) throw built.error
if (built.status !== 0) throw new Error('Gradle assembleDebug failed')
const apk = join(android, 'app', 'build', 'outputs', 'apk', 'debug', 'app-debug.apk')
const signingEnvironment = {
  ...process.env,
  USB_DECK_ANDROID_STORE_PASSWORD: process.env.USB_DECK_ANDROID_STORE_PASSWORD || 'android',
  USB_DECK_ANDROID_KEY_PASSWORD:
    process.env.USB_DECK_ANDROID_KEY_PASSWORD ||
    process.env.USB_DECK_ANDROID_STORE_PASSWORD ||
    'android'
}
function signCommand(args) {
  const result = spawnSync(java, ['-jar', signerJar, ...args], {
    encoding: 'utf8',
    env: signingEnvironment,
    shell: false,
    windowsHide: true
  })
  if (result.error) throw result.error
  if (result.status !== 0)
    throw new Error('APK signing/verification failed: ' + result.stderr.slice(0, 500))
  return result.stdout
}
signCommand([
  'sign',
  '--ks',
  keystore,
  '--ks-key-alias',
  process.env.USB_DECK_ANDROID_KEY_ALIAS || 'androiddebugkey',
  '--ks-pass',
  'env:USB_DECK_ANDROID_STORE_PASSWORD',
  '--key-pass',
  'env:USB_DECK_ANDROID_KEY_PASSWORD',
  apk
])
const certificate = signCommand(['verify', '--print-certs', apk])
  .match(/certificate SHA-256 digest: ([a-f0-9]{64})/i)?.[1]
  ?.toLowerCase()
if (certificate !== ANDROID_SIGNER_SHA256)
  throw new Error(
    'Khóa ký khác APK đã phân phối. Không đóng gói; dùng đúng USB_DECK_ANDROID_KEYSTORE/KEY_ALIAS và mật khẩu trong biến môi trường.'
  )
const badging = spawnSync(join(buildTools, 'aapt.exe'), ['dump', 'badging', apk], {
  encoding: 'utf8',
  shell: false,
  windowsHide: true
})
if (badging.status !== 0) throw new Error('Không kiểm tra được Android manifest của APK')
const identity = badging.stdout.match(
  /^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'/m
)
const minSdk = Number(badging.stdout.match(/^sdkVersion:'(\d+)'/m)?.[1])
if (identity?.[1] !== ANDROID_APP_ID || !Number.isInteger(minSdk) || minSdk !== 26)
  throw new Error('Sai application ID hoặc minSdk của APK')
const output = join(desktop, 'resources', 'android')
await mkdir(output, { recursive: true })
await copyFile(apk, join(output, 'usb-deck-android.apk'))
const sha256 = createHash('sha256')
  .update(await readFile(apk))
  .digest('hex')
await writeFile(
  join(output, 'bundle.json'),
  JSON.stringify(
    {
      applicationId: identity[1],
      versionCode: Number(identity[2]),
      versionName: identity[3],
      minSdk,
      debug: /application-debuggable/m.test(badging.stdout),
      certificateSha256: certificate,
      sha256
    },
    null,
    2
  ) + '\n'
)
console.log(
  `Android APK bundled: ${ANDROID_APP_ID} ${identity[3]}, minSdk=${minSdk}, certificate=${certificate}, sha256=${sha256}`
)
