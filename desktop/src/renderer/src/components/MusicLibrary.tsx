import { useLayoutEffect, useRef, useState } from 'react'
import { ChevronLeft, ChevronRight, ExternalLink, Music2 } from 'lucide-react'
import type { DeckButton } from '../../../shared/buttons'
import { musicSource } from '../../../shared/music'
import ButtonArtwork from './ButtonArtwork'

interface Props {
  buttons: DeckButton[]
  images?: Record<string, string>
  selectedId?: string
  disabled: boolean
  loading: boolean
  onSelect: (button: DeckButton) => void
}

export default function MusicLibrary({
  buttons,
  images,
  selectedId,
  disabled,
  loading,
  onSelect
}: Props): React.JSX.Element {
  const list = useRef<HTMLOListElement>(null)
  const [rows, setRows] = useState(1)
  const [navigation, setNavigation] = useState({ page: 0, selection: '' })
  useLayoutEffect(() => {
    if (!list.current) return
    const measure = (): void => {
      const element = list.current!
      const style = getComputedStyle(element)
      const height = parseFloat(style.getPropertyValue('--music-row-height')) || 70
      const gap = parseFloat(style.rowGap) || 8
      setRows(Math.max(1, Math.floor((element.clientHeight + gap) / (height + gap))))
    }
    const observer = new ResizeObserver(measure)
    observer.observe(list.current)
    measure()
    return () => observer.disconnect()
  }, [])
  const pageCount = Math.max(1, Math.ceil(buttons.length / rows))
  const selectedIndex = buttons.findIndex((item) => item.id === selectedId)
  const selection = selectedId ? `${selectedId}:${selectedIndex}:${rows}` : ''
  const requestedPage =
    navigation.selection === selection || selectedIndex < 0
      ? navigation.page
      : Math.floor(selectedIndex / rows)
  const page = Math.min(requestedPage, pageCount - 1)
  const setPage = (next: number): void => setNavigation({ page: next, selection })
  return (
    <section className="preview-panel music-library" aria-label="Thư viện nhạc">
      <div className="panel-heading">
        <div className="panel-label">
          <Music2 size={18} />
          <h3>Thư viện của bạn</h3>
        </div>
        <span className="music-count">{buttons.length} mục nhạc</span>
      </div>
      <ol className="music-list" ref={list} aria-label="Danh sách nhạc">
        {buttons.slice(page * rows, (page + 1) * rows).map((item) => (
          <li key={item.id}>
            <button
              className={`music-item${item.id === selectedId ? ' is-selected' : ''}`}
              disabled={disabled}
              aria-label={`Sửa nhạc ${item.label}`}
              aria-pressed={item.id === selectedId}
              onClick={() => onSelect(item)}
            >
              <span className="music-artwork">
                <ButtonArtwork
                  code="music"
                  imageData={item.imageRef ? images?.[item.imageRef] : undefined}
                  size={40}
                />
              </span>
              <span className="music-item-copy">
                <span title={item.label}>{item.label}</span>
                <small>{item.action.type === 'link' ? musicSource(item.action.url) : ''}</small>
              </span>
              <ExternalLink size={16} aria-hidden="true" />
            </button>
          </li>
        ))}
        {!buttons.length && (
          <li className="music-empty">
            {loading ? 'Đang đọc thư viện…' : 'Thêm liên kết nhạc đầu tiên'}
          </li>
        )}
      </ol>
      <div className="music-pagination" role="group" aria-label="Chuyển nhóm nhạc">
        <button
          className="icon-button"
          aria-label="Nhạc nhóm trước"
          disabled={page === 0}
          onClick={() => setPage(page - 1)}
        >
          <ChevronLeft size={16} />
        </button>
        <span>
          {page + 1} / {pageCount}
        </span>
        <button
          className="icon-button"
          aria-label="Nhạc nhóm sau"
          disabled={page + 1 === pageCount}
          onClick={() => setPage(page + 1)}
        >
          <ChevronRight size={16} />
        </button>
      </div>
    </section>
  )
}
