import test from 'node:test'
import assert from 'node:assert/strict'
import { AdbService, adbExecutablePath } from '../src/main/adb-service.ts'

function setup() {
  const calls = [],
    statuses = []
  const values = { serial: 'usb-phone', device: 'device', mapping: '' }
  const service = new AdbService(
    async (args) => {
      calls.push(args)
      if (args[0] === 'start-server') return ''
      if (args.join(' ') === '-d get-serialno') {
        if (values.error) throw Error(values.error)
        return values.serial + '\r\n'
      }
      if (args[0] === 'devices')
        return `List of devices attached\r\nusb-phone ${values.device} product:samsung\r\n192.168.1.5:5555 device\r\nemulator-5554 device\r\n`
      if (args.at(-1) === '--list') return values.mapping
      if (args.join(' ') === '-s usb-phone reverse tcp:8765 tcp:8765') {
        values.mapping = 'UsbFfs tcp:8765 tcp:8765\n'
        return ''
      }
      throw Error('Unexpected ADB command: ' + args.join(' '))
    },
    (status) => statuses.push(status)
  )
  return { service, calls, statuses, values }
}

test('bundled executable resolves outside ASAR for packaged Windows', () => {
  assert.match(
    adbExecutablePath(true, 'unused', 'C:/installed/resources'),
    /installed[\\/]resources[\\/]platform-tools[\\/]adb\.exe$/
  )
  assert.match(
    adbExecutablePath(false, 'D:/source/desktop', 'unused'),
    /desktop[\\/]resources[\\/]platform-tools[\\/]adb\.exe$/
  )
})

test('USB-only selection creates mapping once and restores it when removed', async () => {
  const { service, calls, statuses, values } = setup()
  await service.refresh()
  assert.equal(statuses.at(-1).state, 'ready')
  assert.deepEqual(calls.at(-1), ['-s', 'usb-phone', 'reverse', 'tcp:8765', 'tcp:8765'])
  await service.refresh()
  assert.equal(
    calls.filter((c) => c.at(-1) === 'tcp:8765').length,
    1,
    'keep active mappings intact'
  )
  values.mapping = 'UsbFfs tcp:9999 tcp:9999\nUsbFfs tcp:8765 tcp:1234\n'
  await service.refresh()
  assert.equal(calls.filter((c) => c.at(-1) === 'tcp:8765').length, 2)
  assert.ok(calls.every((c) => !c.includes('kill-server') && !c.includes('--remove-all')))
  await service.close()
})

test('no device, authorization, offline and ambiguous USB selection never create a tunnel', async () => {
  for (const [error, state] of [
    ['error: no devices/emulators found', 'waiting'],
    ['error: device unauthorized', 'unauthorized'],
    ['error: device offline', 'offline'],
    ['error: more than one device', 'multiple'],
    ['spawn adb.exe ENOENT', 'error']
  ]) {
    const { service, calls, statuses, values } = setup()
    values.error = error
    await service.refresh()
    assert.equal(statuses.at(-1).state, state)
    assert.equal(calls.length, 2)
    await service.close()
  }
  for (const state of ['unauthorized', 'offline']) {
    const { service, calls, statuses, values } = setup()
    values.device = state
    await service.refresh()
    assert.equal(statuses.at(-1).state, state)
    assert.ok(!calls.some((c) => c.includes('reverse')))
    await service.close()
  }
})

test('concurrent polls share a single request, and shutdown ignores late data', async () => {
  let complete
  const calls = [],
    statuses = []
  const service = new AdbService(
    (args) => {
      calls.push(args)
      return new Promise((resolve) => {
        complete = resolve
      })
    },
    (status) => statuses.push(status)
  )
  const a = service.refresh(),
    b = service.refresh()
  assert.equal(a, b)
  const closing = service.close()
  complete('usb-phone')
  await Promise.all([a, b, closing])
  assert.equal(calls.length, 1)
  assert.equal(statuses.length, 0)
  await service.refresh()
  assert.equal(calls.length, 1)
})

test('installer device selection is used for auto USB and no ADB polling occurs during installation', async () => {
  let paused = true
  const calls = [],
    statuses = []
  const service = new AdbService(
    async (args) => {
      calls.push(args)
      if (args[0] === 'devices') return 'phone-one device\nphone-two device\n'
      if (args.at(-1) === '--list') return 'UsbFfs tcp:8765 tcp:8765\n'
      return ''
    },
    (state) => statuses.push(state),
    { selectedSerial: () => 'phone-two', paused: () => paused }
  )
  await service.refresh()
  assert.equal(calls.length, 0)
  paused = false
  await service.refresh()
  assert.ok(!calls.some((args) => args.includes('-d')))
  assert.deepEqual(calls.at(-1), ['-s', 'phone-two', 'reverse', '--list'])
  assert.equal(statuses.at(-1).state, 'ready')
  await service.close()
})
