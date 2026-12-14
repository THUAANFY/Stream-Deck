import { useId, useRef, useState } from 'react'
import { Check, FolderOpen, ImageOff, ImagePlus, X } from 'lucide-react'
import { actionDescription, linkError } from '../../../shared/buttons'
import type { ButtonDraft } from '../../../shared/buttons'
import ButtonArtwork from './ButtonArtwork'
import FieldSelect from './FieldSelect'
import { musicSource } from '../../../shared/music'

const ActionTypes = [
  { value: 'link', label: 'Mở liên kết' },
  { value: 'application', label: 'Mở phần mềm' }
] as const
const SoftwareTypes = [
  { value: 'custom', label: 'Ứng dụng trên máy' },
  { value: 'explorer', label: 'File Explorer' }
] as const

interface Props {
  music?: boolean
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
  music = false,
  initial,
  initialImage,
  editing,
  busy,
  error,
  onEdited,
  onSave,
  onCancel
}: Props): React.JSX.Element {
  const id = useId()
  const nameId = `${id}-name`
  const actionId = `${id}-action`
  const form = useRef<HTMLFormElement>(null)
  const interacted = useRef({ name: false, action: false })
  const [touched, setTouched] = useState({ name: false, action: false })
  const [submitted, setSubmitted] = useState(false)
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

  const nameMessage = touched.name || submitted ? nameError : undefined
  const actionMessage = touched.action || submitted ? actionError : undefined

  const choose = async (image: boolean): Promise<void> => {
    setChoosing(true)
    setPickerError(undefined)
    try {
      if (image) {
        const result = await (music ? window.api.music : window.api.buttons).selectIcon()
        if (!result.ok) setPickerError(result.error)
        else if (result.value) {
          update({ ...draft, imageRef: result.value.ref })
          setPreview(result.value.preview)
        }
      } else {
        setTouched((current) => ({ ...current, action: true }))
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
      ref={form}
      className={`button-editor${music ? ' music-editor' : ''}`}
      aria-label={editing ? 'Sửa nút' : 'Thêm nút'}
      onSubmit={(event) => {
        event.preventDefault()
        if (locked) return
        setSubmitted(true)
        if (!nameError && !actionError) void onSave(draft)
        else
          requestAnimationFrame(() =>
            form.current?.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus()
          )
      }}
    >
      <div className="editor-fields">
        <div className="image-picker">
          <span className="editor-artwork">
            <ButtonArtwork code={draft.icon} imageData={preview} size={52} />
          </span>
          <div className="image-picker-actions">
            <span>
              Ảnh icon <small>(tùy chọn)</small>
            </span>
            <div className="form-actions">
              <button type="button" disabled={locked} onClick={() => void choose(true)}>
                <ImagePlus size={15} /> {draft.imageRef ? 'Đổi ảnh' : 'Chọn ảnh'}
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
                  <ImageOff size={15} /> Xóa ảnh
                </button>
              )}
            </div>
            <small>PNG, JPG hoặc WebP · tối đa 8 MB</small>
          </div>
        </div>
        <div className={`field-group${music ? ' music-name' : ''}`}>
          <label htmlFor={nameId}>Tên nút</label>
          <input
            id={nameId}
            aria-label="Tên nút"
            placeholder={music ? 'Ví dụ: Nhạc làm việc' : 'Ví dụ: YouTube'}
            value={draft.label}
            maxLength={60}
            autoFocus
            disabled={locked}
            onPointerDown={() => {
              interacted.current.name = true
            }}
            onKeyDown={() => {
              interacted.current.name = true
            }}
            onChange={(event) => {
              setTouched((current) => ({ ...current, name: true }))
              update({ ...draft, label: event.target.value })
            }}
            onBlur={() => {
              if (interacted.current.name) setTouched((current) => ({ ...current, name: true }))
            }}
            aria-invalid={!!nameMessage}
            aria-describedby={nameMessage ? `${nameId}-error` : undefined}
          />
          {nameMessage && (
            <small id={`${nameId}-error`} className="field-error" role="alert">
              {nameMessage}
            </small>
          )}
        </div>
        {!music && (
          <div className="field-group">
            <label htmlFor={`${id}-kind`}>Loại hành động</label>
            <FieldSelect
              id={`${id}-kind`}
              label="Loại hành động"
              options={ActionTypes}
              placeholder="Giữ hành động cũ"
              value={kind}
              disabled={locked}
              onChange={(value) => {
                setTouched((current) => ({ ...current, action: false }))
                update({
                  ...draft,
                  icon: value === 'link' ? 'browser' : 'app',
                  action:
                    value === 'link' ? { type: 'link', url: '' } : { type: 'application', path: '' }
                })
              }}
            />
          </div>
        )}
        {legacy && (
          <p className="helper-text">
            Nút cũ: {actionDescription(draft.action)}. Hành động này được giữ cho đến khi bạn chọn
            loại mới.
          </p>
        )}
        {draft.action.type === 'link' && (
          <div className="field-group action-fields">
            <label htmlFor={actionId}>URL</label>
            <input
              id={actionId}
              aria-label="URL"
              type="text"
              inputMode="url"
              value={draft.action.url}
              maxLength={2048}
              placeholder={music ? 'https://open.spotify.com/track/…' : 'https://www.youtube.com/'}
              disabled={locked}
              onChange={(event) => {
                setTouched((current) => ({ ...current, action: true }))
                update({ ...draft, action: { type: 'link', url: event.target.value } })
              }}
              onBlur={() => setTouched((current) => ({ ...current, action: true }))}
              aria-invalid={!!actionMessage}
              aria-describedby={actionMessage ? `${actionId}-error` : undefined}
            />
            {actionMessage && (
              <small id={`${actionId}-error`} className="field-error" role="alert">
                {actionMessage}
              </small>
            )}
            {music && !actionError && (
              <small className="music-source">Nguồn: {musicSource(draft.action.url)}</small>
            )}
          </div>
        )}
        {kind === 'application' && (
          <div className="software-fields">
            <div className="field-group">
              <label htmlFor={`${id}-software`}>Phần mềm</label>
              <FieldSelect
                id={`${id}-software`}
                label="Phần mềm"
                options={SoftwareTypes}
                disabled={locked}
                value={draft.action.type === 'explorer' ? 'explorer' : 'custom'}
                onChange={(value) =>
                  update({
                    ...draft,
                    icon: value === 'explorer' ? 'folder' : 'app',
                    action:
                      value === 'explorer'
                        ? { type: 'explorer' }
                        : { type: 'application', path: '' }
                  })
                }
              />
            </div>
            {draft.action.type === 'application' && (
              <div className="path-choice field-group">
                <span className="chosen-file" title={draft.action.path}>
                  {draft.action.path.split(/[\\/]/).pop() || 'Chưa chọn ứng dụng'}
                </span>
                <button
                  type="button"
                  className="field-control"
                  disabled={locked}
                  aria-invalid={!!actionMessage}
                  aria-describedby={actionMessage ? `${actionId}-error` : undefined}
                  onClick={() => void choose(false)}
                >
                  <FolderOpen size={15} /> Chọn ứng dụng
                </button>
                {actionMessage && (
                  <small id={`${actionId}-error`} className="field-error" role="alert">
                    {actionMessage}
                  </small>
                )}
              </div>
            )}
          </div>
        )}
      </div>
      <div className="editor-feedback" id="button-form-error" aria-live="polite">
        {(error || pickerError) && (
          <p className="field-error" role="alert">
            {error || pickerError}
          </p>
        )}
      </div>
      <div className="form-actions editor-save-actions">
        <button className="primary" type="submit" disabled={locked}>
          <Check size={17} /> {busy ? 'Đang lưu…' : 'Lưu'}
        </button>
        <button type="button" disabled={locked} onClick={onCancel}>
          <X size={16} /> Hủy
        </button>
      </div>
    </form>
  )
}
