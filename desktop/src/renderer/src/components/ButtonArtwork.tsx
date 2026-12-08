import { useState } from 'react'
import ButtonIcon from './ButtonIcon'

function Artwork({
  code,
  imageData,
  size
}: {
  code: string
  imageData?: string
  size: number
}): React.JSX.Element {
  const [failed, setFailed] = useState(false)
  return imageData && !failed ? (
    <img
      className="button-artwork"
      width={size}
      height={size}
      src={imageData}
      alt=""
      onError={() => setFailed(true)}
    />
  ) : (
    <ButtonIcon code={code} size={size} />
  )
}

export default function ButtonArtwork({
  code,
  imageData,
  size = 40
}: {
  code: string
  imageData?: string
  size?: number
}): React.JSX.Element {
  return <Artwork key={imageData ?? 'default'} code={code} imageData={imageData} size={size} />
}
