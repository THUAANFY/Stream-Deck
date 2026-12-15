import { access, copyFile, mkdir, readFile, writeFile } from 'node:fs/promises'
import { join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { createHash } from 'node:crypto'

const desktop = fileURLToPath(new URL('../', import.meta.url))
const destination = join(desktop, 'resources', 'platform-tools')
if (process.platform !== 'win32') process.exit(0)
const files = ['adb.exe', 'AdbWinApi.dll', 'AdbWinUsbApi.dll', 'NOTICE.txt', 'source.properties']
const candidates = [
  process.env.USB_DECK_PLATFORM_TOOLS,
  process.env.ANDROID_HOME && join(process.env.ANDROID_HOME, 'platform-tools'),
  process.env.ANDROID_SDK_ROOT && join(process.env.ANDROID_SDK_ROOT, 'platform-tools'),
  process.env.LOCALAPPDATA && join(process.env.LOCALAPPDATA, 'Android', 'Sdk', 'platform-tools'),
  destination
].filter(Boolean)
let source
for (const candidate of candidates) {
  try {
    await Promise.all(files.map((file) => access(join(candidate, file))))
    source = candidate
    break
  } catch {
    /* Try the next official SDK installation or previously prepared bundle. */
  }
}
if (!source)
  throw new Error(
    'Không tìm thấy Platform-Tools. Cài bằng Android SDK Manager hoặc đặt USB_DECK_PLATFORM_TOOLS trước khi build.'
  )
await mkdir(destination, { recursive: true })
const hashes = {}
for (const file of files) {
  const original = await readFile(join(source, file))
  hashes[file] = createHash('sha256').update(original).digest('hex')
  let same = false
  try {
    same = (await readFile(join(destination, file))).equals(original)
  } catch {
    /* New bundle. */
  }
  if (!same && resolve(source) !== resolve(destination))
    await copyFile(join(source, file), join(destination, file))
}
const version = (await readFile(join(destination, 'source.properties'), 'utf8'))
  .match(/Pkg.Revision\s*=\s*(.+)/)?.[1]
  ?.trim()
await writeFile(
  join(destination, 'bundle.json'),
  JSON.stringify({ source: 'Android SDK Platform-Tools', version, hashes }, null, 2) + '\n'
)
console.log(
  `ADB ${version}: executable, two USB DLLs and NOTICE prepared for the Windows installer.`
)
