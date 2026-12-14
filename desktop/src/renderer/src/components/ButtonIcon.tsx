import {
  AppWindow,
  FileText,
  Folder,
  Globe,
  Keyboard,
  LayoutGrid,
  Music2,
  Star,
  Terminal
} from 'lucide-react'

const icons = {
  grid: LayoutGrid,
  app: AppWindow,
  folder: Folder,
  keyboard: Keyboard,
  note: FileText,
  browser: Globe,
  music: Music2,
  terminal: Terminal,
  star: Star
}

export default function ButtonIcon({
  code,
  size = 24
}: {
  code: string
  size?: number
}): React.JSX.Element {
  const Icon = icons[code as keyof typeof icons] ?? LayoutGrid
  return <Icon size={size} strokeWidth={1.65} aria-hidden="true" />
}
