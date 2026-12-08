import { createHash, randomUUID } from 'node:crypto'
import { mkdir, open, readFile, rename, stat, unlink } from 'node:fs/promises'
import { extname, join } from 'node:path'
import { imageRefPattern, MAX_ICON_BYTES } from '../shared/buttons.ts'

export interface IconRepository {
  read: (ref: string) => Promise<string>
}

/** Only the native picker supplies source paths; configuration stores opaque content hashes. */
export class IconStore implements IconRepository {
  private readonly directory: string
  private readonly thumbnail: (bytes: Buffer) => Buffer | Promise<Buffer>
  private readonly cache = new Map<string, string>()

  constructor(directory: string, thumbnail: (bytes: Buffer) => Buffer | Promise<Buffer>) {
    this.directory = directory
    this.thumbnail = thumbnail
  }

  private async writeOnce(path: string, bytes: Buffer, replace = false): Promise<void> {
    if (
      !replace &&
      (await stat(path).then(
        () => true,
        () => false
      ))
    )
      return
    const temporary = path + '.tmp-' + randomUUID()
    try {
      const file = await open(temporary, 'wx')
      try {
        await file.writeFile(bytes)
        await file.sync()
      } finally {
        await file.close()
      }
      await rename(temporary, path)
    } finally {
      await unlink(temporary).catch(() => {})
    }
  }

  async importImage(path: string): Promise<{ ref: string; preview: string }> {
    const extension = extname(path).toLowerCase()
    if (!['.png', '.jpg', '.jpeg', '.webp'].includes(extension))
      throw new Error('Chọn ảnh PNG, JPG hoặc WebP.')
    const info = await stat(path)
    if (!info.isFile() || info.size < 1 || info.size > 8 * 1024 * 1024)
      throw new Error('Ảnh phải có dung lượng tối đa 8 MB.')
    const bytes = await readFile(path)
    if (bytes.length > 8 * 1024 * 1024) throw new Error('Ảnh quá lớn.')
    const thumbnail = await this.thumbnail(bytes)
    if (!thumbnail.length || thumbnail.length > MAX_ICON_BYTES)
      throw new Error('Không tạo được ảnh icon đủ nhỏ. Chọn ảnh khác.')
    const ref = createHash('sha256').update(bytes).digest('hex')
    await mkdir(this.directory, { recursive: true })
    // Keep both the original bytes and a canonical PNG thumbnail. Never depend on the source again.
    await this.writeOnce(join(this.directory, ref + '.original' + extension), bytes)
    await this.writeOnce(join(this.directory, ref + '.png'), thumbnail, true)
    const preview = 'data:image/png;base64,' + thumbnail.toString('base64')
    this.cache.set(ref, preview)
    return { ref, preview }
  }

  async read(ref: string): Promise<string> {
    if (!imageRefPattern.test(ref)) throw new Error('Tham chiếu ảnh không hợp lệ.')
    const cached = this.cache.get(ref)
    if (cached) return cached
    const path = join(this.directory, ref + '.png')
    const info = await stat(path)
    if (!info.isFile() || info.size > MAX_ICON_BYTES) throw new Error('Ảnh icon không hợp lệ.')
    const png = await readFile(path)
    if (
      png.length < 24 ||
      png.length > MAX_ICON_BYTES ||
      png.subarray(0, 8).toString('hex') !== '89504e470d0a1a0a' ||
      png.readUInt32BE(16) < 1 ||
      png.readUInt32BE(20) < 1 ||
      png.readUInt32BE(16) > 96 ||
      png.readUInt32BE(20) > 96
    )
      throw new Error('Ảnh icon không hợp lệ.')
    await this.thumbnail(png) // Validate stored pixels too, so damaged files fall back cleanly on restart.
    const preview = 'data:image/png;base64,' + png.toString('base64')
    this.cache.set(ref, preview)
    return preview
  }
}
