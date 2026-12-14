import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { Check, ChevronDown } from 'lucide-react'

interface Props<Value extends string> {
  id: string
  label: string
  value: Value | ''
  options: readonly { value: Value; label: string }[]
  placeholder?: string
  disabled: boolean
  onChange: (value: Value) => void
}

/** Focus stays on the combobox; the popover is in the top layer, inside the editor's DOM. */
export default function FieldSelect<Value extends string>({
  id,
  label,
  value,
  options,
  placeholder = 'Chọn một mục',
  disabled,
  onChange
}: Props<Value>): React.JSX.Element {
  const trigger = useRef<HTMLButtonElement>(null)
  const menu = useRef<HTMLDivElement>(null)
  const wrapper = useRef<HTMLDivElement>(null)
  const [open, setOpen] = useState(false)
  const selected = options.findIndex((option) => option.value === value)
  const [active, setActive] = useState(Math.max(0, selected))
  const listId = `${id}-options`
  const close = (restoreFocus = false): void => {
    setOpen(false)
    if (restoreFocus) trigger.current?.focus()
  }
  const show = (): void => {
    setActive(Math.max(0, selected))
    setOpen(true)
  }
  const choose = (index: number): void => {
    if (options[index].value !== value) onChange(options[index].value)
    close(true)
  }

  useLayoutEffect(() => {
    if (!open || disabled || !menu.current || !trigger.current) return
    const popup = menu.current
    popup.showPopover()
    const place = (): void => {
      const box = trigger.current!.getBoundingClientRect()
      popup.style.width = `${box.width}px`
      const height = popup.getBoundingClientRect().height
      const below = innerHeight - box.bottom - 5
      const above = box.top - 5
      const upward = below < height && above > below
      const top = upward ? box.top - 5 - height : box.bottom + 5
      popup.style.left = `${Math.max(4, Math.min(box.left, innerWidth - box.width - 4))}px`
      popup.style.top = `${Math.max(4, Math.min(top, innerHeight - height - 4))}px`
      popup.dataset.placement = upward ? 'top' : 'bottom'
    }
    place()
    const resize = new ResizeObserver(place)
    resize.observe(trigger.current)
    resize.observe(popup)
    window.addEventListener('resize', place)
    document.addEventListener('scroll', place, true)
    return () => {
      resize.disconnect()
      window.removeEventListener('resize', place)
      document.removeEventListener('scroll', place, true)
      if (popup.matches(':popover-open')) popup.hidePopover()
    }
  }, [open, disabled])

  useEffect(() => {
    if (!open) return
    const outside = (event: PointerEvent): void => {
      if (!wrapper.current?.contains(event.target as Node)) setOpen(false)
    }
    document.addEventListener('pointerdown', outside, true)
    return () => document.removeEventListener('pointerdown', outside, true)
  }, [open])

  return (
    <div ref={wrapper} className="action-select">
      <button
        ref={trigger}
        id={id}
        type="button"
        className="field-control action-select-trigger"
        role="combobox"
        aria-label={label}
        aria-haspopup="listbox"
        aria-controls={listId}
        aria-expanded={open && !disabled}
        aria-activedescendant={open && !disabled ? `${listId}-${active}` : undefined}
        disabled={disabled}
        onClick={() => (open ? close() : show())}
        onBlur={(event) => {
          if (!wrapper.current?.contains(event.relatedTarget as Node | null)) close()
        }}
        onKeyDown={(event) => {
          if (event.key === 'Escape' && open) {
            event.preventDefault()
            event.stopPropagation()
            close(true)
          } else if (event.key === 'Tab') {
            close()
          } else if (event.key === 'Enter' || event.key === ' ') {
            event.preventDefault()
            if (open) choose(active)
            else show()
          } else if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
            event.preventDefault()
            if (!open) show()
            else
              setActive(
                (current) =>
                  (current + (event.key === 'ArrowDown' ? 1 : -1) + options.length) % options.length
              )
          } else if (open && (event.key === 'Home' || event.key === 'End')) {
            event.preventDefault()
            setActive(event.key === 'Home' ? 0 : options.length - 1)
          }
        }}
      >
        <span>{selected >= 0 ? options[selected].label : placeholder}</span>
        <ChevronDown size={16} aria-hidden="true" />
      </button>
      <div
        ref={menu}
        id={listId}
        className="field-popover"
        popover="manual"
        role="listbox"
        aria-label={label}
      >
        {options.map((option, index) => (
          <div
            key={option.value}
            id={`${listId}-${index}`}
            role="option"
            aria-selected={value === option.value}
            className={`field-option${active === index ? ' is-highlighted' : ''}`}
            onPointerMove={() => setActive(index)}
            onPointerDown={(event) => event.preventDefault()}
            onClick={() => choose(index)}
          >
            <span>{option.label}</span>
            <Check size={15} aria-hidden="true" />
          </div>
        ))}
      </div>
    </div>
  )
}
