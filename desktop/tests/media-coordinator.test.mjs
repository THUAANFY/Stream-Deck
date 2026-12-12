import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
import { existsSync, mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join, resolve } from 'node:path'
import test from 'node:test'

const compiler = join(
  process.env.SystemRoot || 'C:\\Windows',
  'Microsoft.NET',
  'Framework64',
  'v4.0.30319',
  'csc.exe'
)
test(
  'native media coordinator keeps one manager, selects/controls the displayed session and rejects late metadata',
  { skip: process.platform !== 'win32' || !existsSync(compiler) },
  () => {
    const directory = mkdtempSync(join(tmpdir(), 'usbdeck-coordinator-'))
    try {
      const executable = join(directory, 'MediaWatcherTests.exe')
      const build = spawnSync(
        compiler,
        [
          '/nologo',
          '/codepage:65001',
          '/out:' + executable,
          resolve('native/volume-helper/MediaWatcher.cs'),
          resolve('tests/native/MediaWatcherTests.cs')
        ],
        { encoding: 'utf8', windowsHide: true }
      )
      assert.equal(build.status, 0, build.stdout + build.stderr)
      const run = spawnSync(executable, [], { encoding: 'utf8', windowsHide: true, timeout: 16000 })
      assert.equal(run.status, 0, run.stdout + run.stderr + (run.error?.message || ''))
      assert.match(run.stdout, /PASS:/)
    } finally {
      rmSync(directory, { recursive: true, force: true })
    }
  }
)
