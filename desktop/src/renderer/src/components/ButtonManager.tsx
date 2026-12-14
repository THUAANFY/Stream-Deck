import { useEffect, useRef, useState } from 'react'
import {
  ArrowDown,
  ArrowUp,
  LayoutGrid,
  MousePointer2,
  Plus,
  SlidersHorizontal,
  Trash2
} from 'lucide-react'
import { actionDescription, MAX_BUTTONS } from '../../../shared/buttons'
import type { ApiResult, ButtonDraft, ButtonSnapshot, DeckButton } from '../../../shared/buttons'
import ButtonEditor from './ButtonEditor'
import ButtonArtwork from './ButtonArtwork'
import MusicLibrary from './MusicLibrary'

const PREVIEW_SLOTS = 24

export default function ButtonManager({ music = false }: { music?: boolean }): React.JSX.Element {
  const api = music ? window.api.music : window.api.buttons
  const [compact, setCompact] = useState(
    () => window.matchMedia('(max-width: 1020px), (max-height: 420px)').matches
  )
  const panel = useRef<HTMLElement>(null)
  const returnFocus = useRef<HTMLElement | null>(null)
  const [snapshot, setSnapshot] = useState<ButtonSnapshot>()
  const [editor, setEditor] = useState<{ id?: string; initial: ButtonDraft }>()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string>()
  const [message, setMessage] = useState<string>()
  const overlay = compact && !!editor
  useEffect(() => {
    const query = window.matchMedia('(max-width: 1020px), (max-height: 420px)')
    const resize = (): void => setCompact(query.matches)
    query.addEventListener('change', resize)
    return () => query.removeEventListener('change', resize)
  }, [])
  useEffect(() => {
    if (!overlay) return
    const background = [
      ...document.querySelectorAll<HTMLElement>(
        '.app-header, .connection-message, .workspace-heading, .preview-panel, .workspace-status, .configuration-notice'
      )
    ]
    const previous = background.map((element) => element.inert)
    background.forEach((element) => {
      element.inert = true
    })
    if (!panel.current?.contains(document.activeElement))
      panel.current?.querySelector<HTMLInputElement>('input')?.focus()
    const trapFocus = (event: KeyboardEvent): void => {
      if (event.key !== 'Tab') return
      const controls = [
        ...(panel.current?.querySelectorAll<HTMLElement>(
          'button:not(:disabled), input:not(:disabled), select:not(:disabled)'
        ) ?? [])
      ].filter((element) => element.getClientRects().length > 0)
      const first = controls[0]
      const last = controls[controls.length - 1]
      if (
        event.shiftKey &&
        (document.activeElement === first || !panel.current?.contains(document.activeElement))
      ) {
        event.preventDefault()
        last?.focus()
      } else if (
        !event.shiftKey &&
        (document.activeElement === last || !panel.current?.contains(document.activeElement))
      ) {
        event.preventDefault()
        first?.focus()
      }
    }
    document.addEventListener('keydown', trapFocus)
    return () => {
      background.forEach((element, index) => {
        element.inert = previous[index]
      })
      document.removeEventListener('keydown', trapFocus)
    }
  }, [overlay])
  const closeEditor = (): void => {
    setEditor(undefined)
    setError(undefined)
    requestAnimationFrame(() => returnFocus.current?.focus())
  }
  useEffect(() => {
    let active = true
    let updated = false
    const unsubscribe = api.onChange((next) => {
      updated = true
      if (active)
        setSnapshot((current) => (!current || next.revision >= current.revision ? next : current))
    })
    void api.getSnapshot().then(
      (initial) => {
        if (active && !updated) setSnapshot(initial)
      },
      () => {
        if (active) setError('Không đọc được cấu hình từ ứng dụng Windows.')
      }
    )
    return () => {
      active = false
      unsubscribe()
    }
  }, [api])

  const apply = async (
    action: () => Promise<ApiResult<ButtonSnapshot>>,
    closeEditor = false,
    success = 'Đã lưu.'
  ): Promise<void> => {
    setBusy(true)
    setError(undefined)
    setMessage(undefined)
    try {
      const result = await action()
      if (result.ok) {
        setSnapshot((current) =>
          !current || result.value.revision >= current.revision ? result.value : current
        )
        setMessage(success)
        if (closeEditor) {
          setEditor(undefined)
          requestAnimationFrame(() => returnFocus.current?.focus())
        }
      } else setError(result.error)
    } catch {
      setError('Không hoàn tất được thao tác. Vui lòng thử lại.')
    } finally {
      setBusy(false)
    }
  }
  const buttons = snapshot ? [...snapshot.buttons].sort((a, b) => a.order - b.order) : []
  const selectedIndex = buttons.findIndex((button) => button.id === editor?.id)
  const locked = busy || !!snapshot?.error
  const canAdd = !locked && !!snapshot && buttons.length < MAX_BUTTONS
  const openEditor = (button?: DeckButton): void => {
    returnFocus.current = document.activeElement as HTMLElement | null
    setError(undefined)
    setMessage(undefined)
    setEditor(
      button
        ? {
            id: button.id,
            initial: {
              label: button.label,
              icon: button.icon,
              action: button.action,
              ...(button.imageRef ? { imageRef: button.imageRef } : {})
            }
          }
        : {
            initial: {
              label: '',
              icon: music ? 'music' : 'browser',
              action: { type: 'link', url: '' }
            }
          }
    )
  }

  return (
    <section
      className={`button-manager${music ? ' music-manager' : ''}`}
      aria-labelledby="buttons-title"
    >
      <div className="workspace-heading">
        <div>
          <p className="eyebrow">KHÔNG GIAN LÀM VIỆC</p>
          <h2 id="buttons-title">{music ? 'Nhạc' : 'Nút điều khiển'}</h2>
          <p>
            {music
              ? 'Thư viện liên kết riêng · mở nhạc trên Windows từ điện thoại.'
              : 'Sắp xếp trên Windows. Chạm để chạy trên điện thoại.'}
          </p>
        </div>
        <button className="add-button" disabled={!canAdd} onClick={() => openEditor()}>
          <Plus size={17} /> {music ? 'Thêm nhạc' : 'Thêm nút'}
        </button>
      </div>
      {snapshot?.error && (
        <div className="error-banner configuration-notice" role="alert">
          <p>{snapshot.error}</p>
          <code>{snapshot.path}</code>
        </div>
      )}
      {snapshot?.imageWarning && (
        <p className="field-error configuration-notice" role="status">
          {snapshot.imageWarning}
        </p>
      )}
      <div className={`dashboard-workspace${overlay ? ' has-overlay' : ''}`}>
        {music ? (
          <MusicLibrary
            buttons={buttons}
            images={snapshot?.images}
            selectedId={editor?.id}
            loading={!snapshot}
            disabled={locked}
            onSelect={openEditor}
          />
        ) : (
          <section className="preview-panel" aria-labelledby="preview-title">
            <div className="panel-heading">
              <div className="panel-label">
                <LayoutGrid size={17} />
                <h3 id="preview-title">Bố cục trên điện thoại</h3>
              </div>
              {snapshot && (
                <span
                  className="slot-count"
                  aria-label={`${Math.min(buttons.length, PREVIEW_SLOTS)} trên 24 ô đã dùng`}
                >
                  <strong>{Math.min(buttons.length, PREVIEW_SLOTS)}</strong>
                  <span>/24</span>
                </span>
              )}
            </div>
            {!snapshot && !error && (
              <p className="helper-text" role="status">
                Đang đọc cấu hình…
              </p>
            )}
            <div className="grid-viewport">
              <ol className="deck-grid" aria-label="Xem trước 8 cột, 3 hàng">
                {Array.from({ length: PREVIEW_SLOTS }, (_, index) => {
                  const button = buttons[index]
                  const selected =
                    !!editor &&
                    (button ? button.id === editor.id : !editor.id && index === buttons.length)
                  return (
                    <li key={button?.id ?? `empty-${index}`}>
                      {button ? (
                        <button
                          type="button"
                          className={`deck-key${selected ? ' is-selected' : ''}`}
                          disabled={locked}
                          aria-pressed={selected}
                          aria-label={`Sửa ${button.label}`}
                          title={`${button.label}\n${actionDescription(button.action)}`}
                          onClick={() => openEditor(button)}
                        >
                          <span className="key-artwork">
                            <ButtonArtwork
                              code={button.icon}
                              imageData={
                                button.imageRef ? snapshot?.images?.[button.imageRef] : undefined
                              }
                            />
                          </span>
                          <span className="key-label">{button.label}</span>
                        </button>
                      ) : (
                        <button
                          type="button"
                          className={`deck-key empty-key${selected ? ' is-selected' : ''}`}
                          disabled={!canAdd}
                          aria-label={`Thêm nút · ô ${index + 1}`}
                          title="Thêm nút"
                          onClick={() => openEditor()}
                        >
                          <Plus size={21} aria-hidden="true" />
                        </button>
                      )}
                    </li>
                  )
                })}
              </ol>
            </div>
            <div className="preview-footer">
              <div className="preview-caption">
                <span>8 cột × 3 hàng</span>
                <span>Thứ tự từ trái sang phải</span>
              </div>
              <p className="preview-hint">
                Chọn một ô để chỉnh sửa. Nút mới được thêm vào cuối danh sách.
              </p>
              {buttons.length > PREVIEW_SLOTS && (
                <label className="overflow-selector">
                  Nút ngoài bản xem trước
                  <select
                    aria-label="Nút ngoài bản xem trước"
                    value={selectedIndex >= PREVIEW_SLOTS ? editor?.id : ''}
                    disabled={locked}
                    onChange={(event) => {
                      const button = buttons.find((item) => item.id === event.target.value)
                      if (button) openEditor(button)
                    }}
                  >
                    <option value="" disabled>
                      Chọn trong {buttons.length - PREVIEW_SLOTS} nút còn lại
                    </option>
                    {buttons.slice(PREVIEW_SLOTS).map((button, index) => (
                      <option key={button.id} value={button.id}>
                        {index + PREVIEW_SLOTS + 1}. {button.label}
                      </option>
                    ))}
                  </select>
                </label>
              )}
            </div>
          </section>
        )}
        <aside
          ref={panel}
          className={`editor-panel${editor ? ' is-open' : ''}${overlay ? ' is-overlay' : ''}`}
          role={overlay ? 'dialog' : undefined}
          aria-modal={overlay || undefined}
          aria-labelledby="editor-title"
          onKeyDown={(event) => {
            if (overlay && event.key === 'Escape' && !busy) closeEditor()
          }}
        >
          <div className="panel-heading">
            <div className="panel-label">
              <SlidersHorizontal size={17} />
              <h3 id="editor-title">
                {music
                  ? editor
                    ? editor.id
                      ? 'Chỉnh sửa nhạc'
                      : 'Nhạc mới'
                    : 'Chi tiết nhạc'
                  : editor
                    ? editor.id
                      ? 'Chỉnh sửa nút'
                      : 'Nút mới'
                    : 'Cấu hình nút'}
              </h3>
            </div>
            {selectedIndex >= 0 && <span className="position-label">Ô {selectedIndex + 1}</span>}
          </div>
          {editor ? (
            <>
              {editor.id && (
                <div className="editor-tools">
                  <div className="reorder-actions" role="group" aria-label="Đổi thứ tự nút">
                    <span>Vị trí</span>
                    <button
                      className="icon-button"
                      disabled={locked || selectedIndex <= 0}
                      title="Lên một vị trí"
                      aria-label="Đưa nút lên"
                      onClick={() =>
                        void apply(() => api.move(editor.id!, 'up'), false, 'Đã cập nhật thứ tự.')
                      }
                    >
                      <ArrowUp size={16} />
                    </button>
                    <button
                      className="icon-button"
                      disabled={locked || selectedIndex < 0 || selectedIndex === buttons.length - 1}
                      title="Xuống một vị trí"
                      aria-label="Đưa nút xuống"
                      onClick={() =>
                        void apply(() => api.move(editor.id!, 'down'), false, 'Đã cập nhật thứ tự.')
                      }
                    >
                      <ArrowDown size={16} />
                    </button>
                  </div>
                  <button
                    className="danger"
                    disabled={locked}
                    onClick={() => void apply(() => api.remove(editor.id!), true, 'Đã xóa nút.')}
                  >
                    <Trash2 size={15} /> {music ? 'Xóa nhạc' : 'Xóa nút'}
                  </button>
                </div>
              )}
              <ButtonEditor
                music={music}
                key={editor.id ?? 'new'}
                initial={editor.initial}
                initialImage={
                  editor.initial.imageRef ? snapshot?.images?.[editor.initial.imageRef] : undefined
                }
                editing={!!editor.id}
                busy={locked}
                error={error}
                onEdited={() => setError(undefined)}
                onCancel={closeEditor}
                onSave={(draft) =>
                  apply(() => (editor.id ? api.update(editor.id, draft) : api.add(draft)), true)
                }
              />
            </>
          ) : (
            <div className="editor-empty">
              <MousePointer2 size={30} strokeWidth={1.3} aria-hidden="true" />
              <p>{music ? 'Chọn nhạc để chỉnh sửa' : 'Chọn một nút để chỉnh sửa'}</p>
              <span>
                {music ? 'Chọn Thêm nhạc' : 'Hoặc chọn ô có dấu cộng'}
                <br />
                để thêm hành động mới.
              </span>
            </div>
          )}
        </aside>
      </div>
      <div className="workspace-status" aria-live="polite">
        {error && !editor && (
          <p role="alert" className="field-error">
            {error}
          </p>
        )}
        {message && <p className="save-status">{message}</p>}
        {music && buttons.length >= MAX_BUTTONS && <p>Thư viện đã đủ {MAX_BUTTONS} mục nhạc.</p>}
      </div>
    </section>
  )
}
