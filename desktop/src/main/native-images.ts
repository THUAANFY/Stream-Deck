import sharp from 'sharp'

export async function createThumbnail(bytes: Buffer): Promise<Buffer> {
  try {
    const image = sharp(bytes, { limitInputPixels: 4096 * 4096, failOn: 'error', animated: false })
    const metadata = await image.metadata()
    if (!['png', 'jpeg', 'webp'].includes(metadata.format ?? ''))
      throw new Error('Định dạng không được hỗ trợ.')
    if (!metadata.width || !metadata.height || metadata.width > 4096 || metadata.height > 4096)
      throw new Error('Ảnh quá lớn.')
    return await image
      .rotate()
      .resize(96, 96, { fit: 'inside', withoutEnlargement: true })
      .png({ compressionLevel: 9 })
      .toBuffer()
  } catch {
    throw new Error('Ảnh không hợp lệ. Chọn PNG, JPG hoặc WebP tối đa 4096 × 4096 pixel.')
  }
}
