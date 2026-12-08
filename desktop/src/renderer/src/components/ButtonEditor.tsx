import { useState } from 'react'
import { actionDescription, linkError } from '../../../shared/buttons'
import type { ButtonDraft } from '../../../shared/buttons'
import ButtonArtwork from './ButtonArtwork'

interface Props {
  initial: ButtonDraft
  initialImage?: string
  editing: boolean
  busy: boolean
  error?: string
  onEdited: () => void
  onSave: (draft: ButtonDraft) => Promise<void>
  onCancel: () => void
}

export default function ButtonEditor({
  initial,
  initialImage,
  editing,
  busy,
  error,
  onEdited,
  onSave,
  onCancel
}: Props): React.JSX.Element {
  const [draft, setDraft] = useState<ButtonDraft>(initial)
  const [preview, setPreview] = useState(initialImage)
  const [choosing, setChoosing] = useState(false)
  const [pickerError, setPickerError] = useState<string>()
  const legacy = draft.action.type === 'folder' || draft.action.type === 'shortcut'
  const kind = legacy ? '' : draft.action.type === 'link' ? 'link' : 'application'
  const locked = busy || choosing
  const update = (next: ButtonDraft): void => {
    setDraft(next)
    setPickerError(undefined)
    onEdited()
  }
  const nameError = !draft.label.trim()
    ? 'Nhập tên nút.'
    : draft.label.trim().length > 60
      ? 'Tên tối đa 60 ký tự.'
      : undefined
  const actionError =
    draft.action.type === 'link'
      ? linkError(draft.action.url)
      : draft.action.type === 'application' && !draft.action.path
        ? 'Chọn file .exe hoặc shortcut .lnk của ứng dụng.'
        : undefined

  const choose = async (image: boolean): Promise<void> => {
    setChoosing(true)
    setPickerError(undefined)
    try {
      if (image) {
        const result = await window.api.buttons.selectIcon()
        if (!result.ok) setPickerError(result.error)
        else if (result.value) {
          update({ ...draft, imageRef: result.value.ref })
          setPreview(result.value.preview)
        }
      } else {
        const result = await window.api.buttons.selectExecutable()
        if (!result.ok) setPickerError(result.error)
        else if (result.value)
          update({ ...draft, icon: 'app', action: { type: 'application', path: result.value } })
      }
    } catch {
      setPickerError('Không mở được hộp thoại chọn. Hãy thử lại.')
    } finally {
      setChoosing(false)
    }
  }

  return (
    <form
      className="button-editor"
      onSubmit={(event) => {
        event.preventDefault()
        if (!nameError && !actionError && !locked) void onSave(draft)
      }}
    >
      <h3>{editing ? 'Sửa nút' : 'Thêm nút'}</h3>
      <label>
        Tên nút
        <input
          value={draft.label}
          maxLength={60}
          autoFocus
          disabled={locked}
          onChange={(event) => update({ ...draft, label: event.target.value })}
          aria-invalid={!!nameError}
          aria-describedby="button-name-error"
        />
        {nameError && (
          <small id="button-name-error" className="field-error">
            {nameError}
          </small>
        )}
      </label>
      <div className="image-picker">
        <ButtonArtwork code={draft.icon} imageData={preview} size={72} />
        <div className="image-picker-actions">
          <span>
            Ảnh icon <small>(tùy chọn)</small>
          </span>
          <div className="form-actions">
            <button type="button" disabled={locked} onClick={() => void choose(true)}>
              {draft.imageRef ? 'Đổi ảnh' : 'Chọn ảnh'}
            </button>
            {draft.imageRef && (
              <button
                type="button"
                disabled={locked}
                onClick={() => {
                  update({ ...draft, imageRef: undefined })
                  setPreview(undefined)
                }}
              >
                Xóa ảnh
              </button>
            )}
          </div>
          <small>PNG, JPG hoặc WebP · tối đa 8 MB</small>
        </div>
      </div>
      <label>
        Loại hành động
        <select
          value={kind}
          disabled={locked}
          onChange={(event) =>
            update({
              ...draft,
              icon: event.target.value === 'link' ? 'browser' : 'app',
              action:
                event.target.value === 'link'
                  ? { type: 'link', url: '' }
                  : { type: 'application', path: '' }
            })
          }
        >
          {legacy && (
            <option value="" disabled hidden>
              Giữ hành động cũ
            </option>
          )}
          <option value="link">Mở liên kết</option>
          <option value="application">Mở phần mềm</option>
        </select>
      </label>
      {legacy && (
        <p className="helper-text">
          Nút cũ: {actionDescription(draft.action)}. Hành động này được giữ cho đến khi bạn chọn
          loại mới.
        </p>
      )}
      {draft.action.type === 'link' && (
        <label>
          URL
          <input
            type="text"
            inputMode="url"
            value={draft.action.url}
            maxLength={2048}
            placeholder="https://www.youtube.com/"
            disabled={locked}
            onChange={(event) =>
              update({ ...draft, action: { type: 'link', url: event.target.value } })
            }
            aria-invalid={!!actionError}
            aria-describedby="button-action-error"
          />
        </label>
      )}
      {kind === 'application' && (
        <>
          <label>
            Phần mềm
            <select
              disabled={locked}
              value={draft.action.type === 'explorer' ? 'explorer' : 'custom'}
              onChange={(event) =>
                update({
                  ...draft,
                  icon: event.target.value === 'explorer' ? 'folder' : 'app',
                  action:
                    event.target.value === 'explorer'
                      ? { type: 'explorer' }
                      : { type: 'application', path: '' }
                })
              }
            >
              <option value="custom">Ứng dụng trên máy</option>
              <option value="explorer">File Explorer</option>
            </select>
          </label>
          {draft.action.type === 'application' && (
            <div className="path-choice">
              <span className="chosen-file" title={draft.action.path}>
                {draft.action.path.split(/[\\/]/).pop() || 'Chưa chọn ứng dụng'}
              </span>
              <button type="button" disabled={locked} onClick={() => void choose(false)}>
                Chọn ứng dụng
              </button>
            </div>
          )}
        </>
      )}
      {actionError && (
        <p id="button-action-error" className="field-error" role="alert">
          {actionError}
        </p>
      )}
      {(error || pickerError) && (
        <p className="field-error" role="alert">
          {error || pickerError}
        </p>
      )}
      <div className="form-actions">
        <button className="primary" type="submit" disabled={locked || !!nameError || !!actionError}>
          {busy ? 'Đang lưu…' : 'Lưu'}
        </button>
        <button type="button" disabled={locked} onClick={onCancel}>
          Hủy
        </button>
      </div>
    </form>
  )
}
