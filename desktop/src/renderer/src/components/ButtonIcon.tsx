const paths: Record<string, string> = {
  grid: 'M4 4h6v6H4z M14 4h6v6h-6z M4 14h6v6H4z M14 14h6v6h-6z',
  app: 'M4 4h16v16H4z M4 9h16 M8 4v5',
  folder: 'M3 7V4h7l2 3h9v13H3z M3 9h18',
  keyboard:
    'M3 6h18v12H3z M6 9h1 M10 9h1 M14 9h1 M18 9h1 M6 12h1 M10 12h1 M14 12h1 M18 12h1 M7 15h10',
  note: 'M6 3h9l4 4v14H6z M14 3v5h5 M9 12h7 M9 16h7',
  browser: 'M21 12a9 9 0 1 1-18 0 9 9 0 0 1 18 0 M3 12h18 M12 3c-5 5-5 13 0 18 M12 3c5 5 5 13 0 18',
  music:
    'M9 18V5l11-2v13 M9 8l11-2 M9 18a3 2 0 1 1-3-2 3 2 0 0 1 3 2 M20 16a3 2 0 1 1-3-2 3 2 0 0 1 3 2',
  terminal: 'M3 4h18v16H3z M6 8l4 4-4 4 M13 16h5',
  star: 'M12 3l3 6 6 1-4.5 4.5 1 6.5-5.5-3-5.5 3 1-6.5L3 10l6-1z'
}

export default function ButtonIcon({
  code,
  size = 24
}: {
  code: string
  size?: number
}): React.JSX.Element {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.6"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      <path d={paths[code] ?? paths.grid} />
    </svg>
  )
}
