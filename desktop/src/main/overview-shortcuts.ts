import type { KeyModifier } from '../shared/buttons'

const shortcuts: Record<string, { key: string; modifiers: KeyModifier[] }> = {
  tab_previous: { key: 'Tab', modifiers: ['Ctrl', 'Shift'] },
  tab_next: { key: 'Tab', modifiers: ['Ctrl'] },
  switch_window: { key: 'Tab', modifiers: ['Alt'] },
  task_view: { key: 'Tab', modifiers: ['Win'] },
  show_desktop: { key: 'D', modifiers: ['Win'] }
}

export interface OverviewShortcuts {
  run: (actionId: string) => Promise<void>
}

export function isOverviewShortcut(id: unknown): id is string {
  return typeof id === 'string' && Object.hasOwn(shortcuts, id)
}

export function createOverviewShortcuts(
  send: (key: string, modifiers: KeyModifier[]) => Promise<void>
): OverviewShortcuts {
  return {
    run: async (actionId) => {
      if (!isOverviewShortcut(actionId)) throw new Error('Phím tắt không được hỗ trợ.')
      const shortcut = shortcuts[actionId]
      // Nothing from the phone becomes a key, executable or argument.
      await send(shortcut.key, [...shortcut.modifiers])
    }
  }
}
