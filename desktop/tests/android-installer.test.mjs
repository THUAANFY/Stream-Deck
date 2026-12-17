import assert from 'node:assert/strict'
import test from 'node:test'
import { createHash } from 'node:crypto'
import { mkdir, mkdtemp, readFile, rm, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { AndroidInstaller, androidApkPath, parseUsbDevices } from '../src/main/android-installer.ts'
import { ANDROID_APP_ID, ANDROID_SIGNER_SHA256 } from '../src/shared/android-installer.ts'

async function fixture(t) {
  const root = await mkdtemp(join(tmpdir(), 'usb-deck-android-install-'))
  t.after(() => rm(root, { recursive: true, force: true }))
  const adbPath = join(root, 'ADB có khoảng trắng', 'adb.exe')
  const apkPath = join(root, 'tài nguyên Android', 'usb-deck-android.apk')
  await mkdir(join(adbPath, '..'), { recursive: true })
  await mkdir(join(apkPath, '..'), { recursive: true })
  await writeFile(adbPath, 'fixture')
  await writeFile(apkPath, 'fixture-apk')
  const metadata = {
    applicationId: ANDROID_APP_ID,
    certificateSha256: ANDROID_SIGNER_SHA256,
    sha256: createHash('sha256').update('fixture-apk').digest('hex'),
    versionName: '1.0',
    versionCode: 1,
    minSdk: 26,
    debug: true
  }
  await writeFile(join(apkPath, '..', 'bundle.json'), JSON.stringify(metadata))
  const calls = [],
    snapshots = []
  const values = {
    devices: 'phone-one device model:Samsung_Note transport_id:1\n',
    output: 'Performing Push Install\r\nSuccess\r\n',
    reverse: true
  }
  const options = {
    adbPath,
    apkPath,
    settingsPath: join(root, 'android-install-settings.json'),
    run: async (path, args, timeout) => {
      calls.push({ path, args, timeout })
      if (args[0] === 'start-server') return ''
      if (args[0] === 'version') return 'Android Debug Bridge version 1.0.41'
      if (args[0] === 'devices') return 'List of devices attached\n' + values.devices
      if (args.includes('install')) {
        if (values.wait) await values.wait
        if (values.error) throw new Error(values.error)
        return values.output
      }
      if (args.includes('--list')) return values.reverse ? 'UsbFfs tcp:8765 tcp:8765\n' : ''
      if (args.includes('reverse')) return ''
      if (args.includes('shell')) return 'Status: ok\n'
      throw new Error('Unexpected ADB operation')
    }
  }
  const service = new AndroidInstaller(options)
  service.subscribe((state) => snapshots.push(state))
  t.after(() => service.close())
  return { service, options, values, calls, snapshots, metadata, root }
}

test('APK resolves in installed resources; device parser excludes emulators and wireless', () => {
  assert.match(
    androidApkPath(true, 'unused', 'C:/installed with spaces/resources'),
    /resources[\\/]android[\\/]usb-deck-android\.apk$/
  )
  assert.match(
    androidApkPath(false, 'D:/source/desktop', 'unused'),
    /desktop[\\/]resources[\\/]android[\\/]usb-deck-android\.apk$/
  )
  assert.deepEqual(
    parseUsbDevices(
      'List of devices attached\nphone device model:Samsung_Note\nunauthorized-phone unauthorized\noffline-phone offline\n192.168.1.2:5555 device\nemulator-5554 device\nadb-abc._adb-tls-connect._tcp device\n--evil device\n'
    ),
    [
      { serial: 'phone', state: 'device', name: 'Samsung Note' },
      { serial: 'unauthorized-phone', state: 'unauthorized', name: 'unauthorized-phone' },
      { serial: 'offline-phone', state: 'offline', name: 'offline-phone' }
    ]
  )
})

test('install/copy confirmation, USB setup and open are separate; arguments preserve spaces and accents', async (t) => {
  const { service, calls, snapshots, options } = await fixture(t)
  await service.inspect()
  assert.equal(service.selectedSerial, 'phone-one')
  assert.equal(service.snapshot().installed, false)
  const result = await service.install('phone-one')
  assert.equal(result.installed, true)
  assert.equal(result.usbReady, true)
  assert.equal(result.phase, 'complete')
  const install = calls.find((call) => call.args.includes('install'))
  assert.deepEqual(install.args, [
    '-s',
    'phone-one',
    'install',
    '-r',
    '--no-streaming',
    options.apkPath
  ])
  assert.equal(install.timeout, 180000)
  assert.equal(install.path, options.adbPath)
  assert.ok(
    snapshots.find((state) => state.phase === 'installing' && !state.installed && state.busy)
  )
  assert.ok(
    snapshots.find((state) => state.phase === 'setting-usb' && state.installed && !state.usbReady)
  )
  assert.ok(!('connected' in result), 'ADB install never claims a WebSocket connection')
  await service.launch('phone-one')
  assert.deepEqual(calls.at(-1).args, [
    '-s',
    'phone-one',
    'shell',
    'am',
    'start',
    '-W',
    '-n',
    ANDROID_APP_ID + '/.MainActivity'
  ])
  assert.ok(
    calls.every(
      (call) =>
        !call.args.includes('uninstall') &&
        !call.args.includes('clear') &&
        !call.args.includes('kill-server')
    )
  )
})

test('busy installation rejects duplicate install and never reports success before ADB Success', async (t) => {
  const { service, calls, values } = await fixture(t)
  let finish
  values.wait = new Promise((resolve) => {
    finish = resolve
  })
  const installing = service.install('phone-one')
  while (!calls.some((call) => call.args.includes('install')))
    await new Promise((resolve) => setTimeout(resolve, 5))
  assert.equal(service.snapshot().busy, true)
  assert.equal(service.snapshot().installed, false)
  await assert.rejects(service.install('phone-one'), /Vui lòng chờ/)
  assert.equal((await service.inspect()).busy, true)
  finish()
  await installing
  assert.equal(calls.filter((call) => call.args.includes('install')).length, 1)
  assert.equal(service.snapshot().busy, false)
})

test('signature/version failures and unconfirmed output preserve existing app and do not reverse', async (t) => {
  const { service, calls, values } = await fixture(t)
  for (const code of [
    'INSTALL_FAILED_UPDATE_INCOMPATIBLE',
    'INSTALL_FAILED_VERSION_DOWNGRADE',
    'INSTALL_FAILED_USER_RESTRICTED'
  ]) {
    values.error = 'Failure [' + code + ']'
    await assert.rejects(service.install('phone-one'), new RegExp(code))
    assert.equal(service.snapshot().installed, false)
    assert.equal(service.snapshot().usbReady, false)
    assert.ok(
      !calls.some(
        (call) =>
          call.args.includes('reverse') ||
          call.args.includes('uninstall') ||
          call.args.includes('clear')
      )
    )
  }
  values.error = undefined
  values.output = 'Performing install without confirmation'
  await assert.rejects(service.install('phone-one'), /without confirmation/)
  assert.equal(service.snapshot().installed, false)
  values.output = 'Success\nFailure [INSTALL_FAILED_UPDATE_INCOMPATIBLE]\n'
  await assert.rejects(service.install('phone-one'), /INSTALL_FAILED_UPDATE_INCOMPATIBLE/)
  assert.equal(service.snapshot().installed, false)
})

test('missing/unauthorized/offline/stale or ambiguous devices are never installed; selection is explicit', async (t) => {
  const { service, calls, values } = await fixture(t)
  for (const output of ['', 'phone-one unauthorized\n', 'phone-one offline\n']) {
    values.devices = output
    await service.inspect()
    await assert.rejects(service.install('phone-one'))
    assert.ok(!calls.some((call) => call.args.includes('install')))
  }
  values.devices = 'first device model:One\nsecond device model:Two\n'
  await service.inspect()
  assert.equal(service.selectedSerial, null)
  await assert.rejects(service.install(null), /Chọn/)
  await service.selectDevice('second')
  await service.install('second')
  assert.ok(
    calls
      .filter((call) => call.args.includes('install') || call.args.includes('reverse'))
      .every((call) => call.args[1] === 'second')
  )
  await service.selectDevice('first')
  assert.equal(service.snapshot().installed, false)
})

test('APK integrity/identity and missing ADB fail before install; alternate ADB persists', async (t) => {
  const { service, options, metadata, root, calls } = await fixture(t)
  await rm(options.adbPath)
  await assert.rejects(service.inspect(), /Không tìm thấy ADB/)
  assert.equal(service.snapshot().adbAvailable, false)
  const replacement = join(root, 'Google tools có dấu', 'adb.exe')
  await mkdir(join(replacement, '..'))
  await writeFile(replacement, 'replacement')
  await service.selectAdb(replacement)
  assert.equal(JSON.parse(await readFile(options.settingsPath, 'utf8')).adbPath, replacement)
  const reopened = new AndroidInstaller(options)
  await reopened.load()
  await reopened.inspect()
  assert.equal(calls.at(-1).path, replacement)
  await reopened.close()
  await writeFile(
    join(options.apkPath, '..', 'bundle.json'),
    JSON.stringify({ ...metadata, certificateSha256: '0'.repeat(64) })
  )
  await assert.rejects(service.install('phone-one'), /APK đi kèm/)
  assert.ok(!calls.some((call) => call.args.includes('install')))
  await writeFile(join(options.apkPath, '..', 'bundle.json'), JSON.stringify(metadata))
  await writeFile(options.apkPath, 'tampered')
  await assert.rejects(service.install('phone-one'), /APK đi kèm/)
})

test('reverse failure keeps confirmed install and supports USB-only retry without reinstall', async (t) => {
  const { service, values, calls } = await fixture(t)
  values.reverse = false
  await assert.rejects(service.install('phone-one'), /Thiết lập USB lại/)
  assert.equal(service.snapshot().installed, true)
  assert.equal(service.snapshot().usbReady, false)
  values.reverse = true
  await service.setupUsb('phone-one')
  assert.equal(service.snapshot().usbReady, true)
  assert.equal(calls.filter((call) => call.args.includes('install')).length, 1)
})
