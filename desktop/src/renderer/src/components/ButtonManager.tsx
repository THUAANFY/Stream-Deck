import { useEffect, useState } from 'react'
import { actionDescription, MAX_BUTTONS } from '../../../shared/buttons'
import type { ApiResult, ButtonDraft, ButtonSnapshot } from '../../../shared/buttons'
import ButtonEditor from './ButtonEditor'
import ButtonArtwork from './ButtonArtwork'

export default function ButtonManager(): React.JSX.Element {
  const [snapshot, setSnapshot] = useState<ButtonSnapshot>()
  const [editor, setEditor] = useState<{ id?: string; initial: ButtonDraft }>()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string>()
  const [message, setMessage] = useState<string>()
  useEffect(() => {
    let active = true
    let updated = false
    const unsubscribe = window.api.buttons.onChange((next) => {
      updated = true
      if (active)
        setSnapshot((current) => (!current || next.revision >= current.revision ? next : current))
    })
    void window.api.buttons.getSnapshot().then(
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
  }, [])

  const apply = async (
    action: () => Promise<ApiResult<ButtonSnapshot>>,
    closeEditor = false
  ): Promise<void> => {
    setBusy(true)
    setError(undefined)
    setMessage(undefined)
    try {
      const result = await action()
      if (result.ok) {
        setSnapshot(result.value)
        setMessage('Đã lưu.')
        if (closeEditor) setEditor(undefined)
      } else setError(result.error)
    } catch {
      setError('Không hoàn tất được thao tác. Vui lòng thử lại.')
    } finally {
      setBusy(false)
    }
  }
  const locked = busy || !!editor || !!snapshot?.error
  return (
    <section className="button-manager" aria-labelledby="buttons-title">
      <div className="section-heading">
        <div>
          <h2 id="buttons-title">Nút điều khiển</h2>
          <p>Thứ tự này cũng là thứ tự trên điện thoại.</p>
        </div>
        <button
          className="primary"
          disabled={locked || !snapshot || snapshot.buttons.length >= MAX_BUTTONS}
          onClick={() => {
            setError(undefined)
            setMessage(undefined)
            setEditor({
              initial: { label: '', icon: 'browser', action: { type: 'link', url: '' } }
            })
          }}
        >
          + Thêm nút
        </button>
      </div>
      {snapshot?.error && (
        <div className="error-banner" role="alert">
          <p>{snapshot.error}</p>
          <code>{snapshot.path}</code>
        </div>
      )}
      {!snapshot && !error && <p>Đang đọc cấu hình…</p>}
      {snapshot?.imageWarning && (
        <p className="field-error" role="status">
          {snapshot.imageWarning}
        </p>
      )}
      {editor && (
        <ButtonEditor
          key={editor.id ?? 'new'}
          initial={editor.initial}
          initialImage={
            editor.initial.imageRef ? snapshot?.images?.[editor.initial.imageRef] : undefined
          }
          editing={!!editor.id}
          busy={busy}
          error={error}
          onEdited={() => setError(undefined)}
          onCancel={() => {
            setEditor(undefined)
            setError(undefined)
          }}
          onSave={(draft) =>
            apply(
              () =>
                editor.id
                  ? window.api.buttons.update(editor.id, draft)
                  : window.api.buttons.add(draft),
              true
            )
          }
        />
      )}
      {error && !editor && (
        <p role="alert" className="field-error">
          {error}
        </p>
      )}
      {snapshot && !snapshot.buttons.length && !editor && (
        <div className="empty-state">Chưa có nút. Thêm nút đầu tiên để bắt đầu.</div>
      )}
      <ol className="button-list">
        {snapshot?.buttons.map((button, index) => (
          <li key={button.id}>
            <span className="list-position">{index + 1}</span>
            <span className="list-icon">
              <ButtonArtwork
                code={button.icon}
                imageData={button.imageRef ? snapshot.images?.[button.imageRef] : undefined}
              />
            </span>
            <div className="button-details">
              <strong>{button.label}</strong>
              <small title={actionDescription(button.action)}>
                {actionDescription(button.action)}
              </small>
            </div>
            <div className="row-actions" aria-label={`Thao tác với ${button.label}`}>
              <button
                disabled={locked || index === 0}
                title="Lên"
                aria-label={`Đưa ${button.label} lên`}
                onClick={() => void apply(() => window.api.buttons.move(button.id, 'up'))}
              >
                ↑
              </button>
              <button
                disabled={locked || index === snapshot.buttons.length - 1}
                title="Xuống"
                aria-label={`Đưa ${button.label} xuống`}
                onClick={() => void apply(() => window.api.buttons.move(button.id, 'down'))}
              >
                ↓
              </button>
              <button
                disabled={locked}
                onClick={() => {
                  setError(undefined)
                  setMessage(undefined)
                  setEditor({
                    id: button.id,
                    initial: {
                      label: button.label,
                      icon: button.icon,
                      action: button.action,
                      ...(button.imageRef ? { imageRef: button.imageRef } : {})
                    }
                  })
                }}
              >
                Sửa
              </button>
              <button
                className="danger"
                disabled={locked}
                onClick={() => void apply(() => window.api.buttons.remove(button.id))}
              >
                Xóa
              </button>
            </div>
          </li>
        ))}
      </ol>
      {snapshot && snapshot.buttons.length >= MAX_BUTTONS && (
        <p className="helper-text">Đã đủ {MAX_BUTTONS} nút.</p>
      )}
      {message && (
        <p className="save-status" role="status">
          {message}
        </p>
      )}
    </section>
  )
}
