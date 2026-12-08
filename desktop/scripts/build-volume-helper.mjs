import { existsSync, mkdirSync, readdirSync, statSync } from 'node:fs'
import { join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { spawnSync } from 'node:child_process'

if (process.platform !== 'win32') {
  console.log('Core Audio helper cần build trên Windows bằng .NET Framework 4.x.')
  process.exit(0)
}
const root = fileURLToPath(new URL('../', import.meta.url))
const sourceDirectory = join(root, 'native', 'volume-helper')
const sources = readdirSync(sourceDirectory)
  .filter((file) => file.endsWith('.cs'))
  .map((file) => join(sourceDirectory, file))
const output = join(root, 'resources', 'volume-helper', 'UsbDeck.VolumeHelper.exe')
const compiler = ['Framework64', 'Framework']
  .map((arch) =>
    join(process.env.SystemRoot || 'C:\\Windows', 'Microsoft.NET', arch, 'v4.0.30319', 'csc.exe')
  )
  .find(existsSync)
if (!compiler) throw new Error('Thiếu trình biên dịch .NET Framework 4.x csc.exe trên Windows.')
if (
  existsSync(output) &&
  statSync(output).mtimeMs >=
    Math.max(
      ...sources.map((source) => statSync(source).mtimeMs),
      statSync(fileURLToPath(import.meta.url)).mtimeMs
    )
) {
  console.log('Core Audio helper đã được build: ' + output)
  process.exit(0)
}
mkdirSync(resolve(output, '..'), { recursive: true })
const result = spawnSync(
  compiler,
  [
    '/nologo',
    '/target:exe',
    '/optimize+',
    '/platform:anycpu',
    '/codepage:65001',
    '/reference:System.Web.Extensions.dll',
    '/out:' + output,
    ...sources
  ],
  { shell: false, windowsHide: true, stdio: 'inherit' }
)
if (result.error) throw result.error
if (result.status !== 0) process.exit(result.status || 1)
console.log('Đã build Core Audio helper: ' + output)
