import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
import { existsSync } from 'node:fs'
import { mkdtemp, rm } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join, resolve } from 'node:path'
import test from 'node:test'

const framework = join(
  process.env.SystemRoot || 'C:\\Windows',
  'Microsoft.NET',
  'Framework64',
  'v4.0.30319'
)
const compiler = join(framework, 'csc.exe')
test(
  'native media platform reuses one manager across session polling',
  {
    skip: process.platform !== 'win32' || !existsSync(compiler),
    timeout: 25000
  },
  async (t) => {
    const directory = await mkdtemp(join(tmpdir(), 'usbdeck-media-lifetime-'))
    try {
      const metadata = join(process.env.SystemRoot, 'System32', 'WinMetadata')
      const executable = join(directory, 'MediaPlatformLifetimeTests.exe')
      const compilation = spawnSync(
        compiler,
        [
          '/nologo',
          '/target:exe',
          '/codepage:65001',
          `/out:${executable}`,
          `/reference:${join(framework, 'System.Runtime.dll')}`,
          `/reference:${join(framework, 'System.Runtime.InteropServices.WindowsRuntime.dll')}`,
          `/reference:${join(metadata, 'Windows.Foundation.winmd')}`,
          `/reference:${join(metadata, 'Windows.Media.winmd')}`,
          `/reference:${join(metadata, 'Windows.Storage.winmd')}`,
          '/reference:System.Drawing.dll',
          resolve('native/volume-helper/MediaWatcher.cs'),
          resolve('native/volume-helper/WindowsMediaPlatform.cs'),
          resolve('native/volume-helper/MediaArtwork.cs'),
          resolve('tests/native/MediaPlatformLifetimeTests.cs')
        ],
        { encoding: 'utf8', windowsHide: true }
      )
      assert.equal(compilation.status, 0, compilation.stdout + compilation.stderr)
      const run = spawnSync(executable, [], { timeout: 17000, encoding: 'utf8', windowsHide: true })
      if (run.status === 77) {
        t.skip(run.stdout.trim())
        return
      }
      assert.equal(run.status, 0, run.stdout + run.stderr)
      assert.match(run.stdout, /MANAGER_REQUESTS=1/)
      assert.match(run.stdout, /CONTROL_RECOVERY_REQUESTS=2/)
      assert.match(run.stdout, /MEDIA_LIFETIME_PASS/)
    } finally {
      await rm(directory, { recursive: true, force: true })
    }
  }
)
