import assert from 'node:assert/strict'
import test from 'node:test'
import { createOverviewShortcuts, isOverviewShortcut } from '../src/main/overview-shortcuts.ts'

test('five fixed Windows actions map only to their intended key combinations', async () => {
  const calls = []
  const shortcuts = createOverviewShortcuts(async (key, modifiers) =>
    calls.push({ key, modifiers })
  )
  for (const id of ['tab_previous', 'tab_next', 'switch_window', 'task_view', 'show_desktop'])
    await shortcuts.run(id)
  assert.deepEqual(calls, [
    { key: 'Tab', modifiers: ['Ctrl', 'Shift'] },
    { key: 'Tab', modifiers: ['Ctrl'] },
    { key: 'Tab', modifiers: ['Alt'] },
    { key: 'Tab', modifiers: ['Win'] },
    { key: 'D', modifiers: ['Win'] }
  ])
  for (const id of ['__proto__', 'constructor', 'cmd.exe', 'Ctrl+Tab', '', null, 42]) {
    assert.equal(isOverviewShortcut(id), false)
    await assert.rejects(shortcuts.run(id), /không được hỗ trợ/)
  }
  assert.equal(calls.length, 5)
})
