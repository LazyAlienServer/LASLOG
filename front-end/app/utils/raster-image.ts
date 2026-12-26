export type RasterFormat = 'jpeg' | 'png' | 'webp' | 'gif'
export type RasterImage = { format: RasterFormat, width: number, height: number, animated: boolean }
const ascii = new TextDecoder()
const maxPixels = 64_000_000

async function jpegSize(blob: Blob) {
  // SOF segments precede the compressed scan; don't decode or copy the full original to find the size.
  for (let offset = 2; offset + 9 <= blob.size && offset < 1_048_576;) {
    const part = new DataView(await blob.slice(offset, offset + 9).arrayBuffer())
    if (part.getUint8(0) !== 0xff) break
    const marker = part.getUint8(1)
    if (marker === 0xff) { offset++; continue }
    if (marker === 0xda || marker === 0xd9) break
    const length = part.getUint16(2)
    if (length < 2) break
    if (marker >= 0xc0 && marker <= 0xcf && marker !== 0xc4 && marker !== 0xc8 && marker !== 0xcc && length >= 8) {
      return { width: part.getUint16(7), height: part.getUint16(5) }
    }
    offset += 2 + length
  }
  throw new Error('无法读取所选图片的尺寸。')
}

async function pngAnimated(blob: Blob) {
  for (let offset = 8; offset + 8 <= blob.size;) {
    const bytes = await blob.slice(offset, offset + 8).arrayBuffer()
    const name = ascii.decode(new Uint8Array(bytes, 4))
    if (name === 'acTL') return true
    if (name === 'IDAT' || name === 'IEND') return false
    offset += new DataView(bytes).getUint32(0) + 12
  }
  return false
}

export async function inspectRaster(blob: Blob): Promise<RasterImage> {
  const header = new Uint8Array(await blob.slice(0, 30).arrayBuffer())
  const data = new DataView(header.buffer)
  const text = (start: number, end: number) => ascii.decode(header.subarray(start, end))
  if (header[0] === 0xff && header[1] === 0xd8 && header[2] === 0xff) return { ...await jpegSize(blob), format: 'jpeg', animated: false }
  if (header.length >= 24 && header[0] === 0x89 && text(1, 8) === 'PNG\r\n\x1a\n') {
    return { width: data.getUint32(16), height: data.getUint32(20), format: 'png', animated: await pngAnimated(blob) }
  }
  if (header.length >= 10 && (text(0, 6) === 'GIF87a' || text(0, 6) === 'GIF89a')) {
    // Preserve GIF containers as-is, and treat them as potentially animated in the viewer.
    return { width: data.getUint16(6, true), height: data.getUint16(8, true), format: 'gif', animated: true }
  }
  if (header.length >= 30 && text(0, 4) === 'RIFF' && text(8, 12) === 'WEBP') {
    const kind = text(12, 16)
    if (kind === 'VP8X') return { width: 1 + (data.getUint32(24, true) & 0xff_ffff), height: 1 + (data.getUint32(26, true) >>> 8), format: 'webp', animated: (data.getUint8(20) & 2) !== 0 }
    if (kind === 'VP8L' && header[20] === 0x2f) {
      const dimensions = data.getUint32(21, true)
      return { width: 1 + (dimensions & 0x3fff), height: 1 + ((dimensions >>> 14) & 0x3fff), format: 'webp', animated: false }
    }
    if (kind === 'VP8 ' && header[23] === 0x9d && header[24] === 1 && header[25] === 0x2a) {
      return { width: data.getUint16(26, true) & 0x3fff, height: data.getUint16(28, true) & 0x3fff, format: 'webp', animated: false }
    }
  }
  throw new Error('只接受有效的 JPEG、PNG、WebP 或 GIF 图片。')
}

export function checkRasterSize({ width, height }: RasterImage) {
  if (!width || !height || width * height > maxPixels) throw new Error('图片超过 6400 万像素，或尺寸无效。请在本地调整后重新选择。')
}

export async function encodeRaster(bitmap: ImageBitmap, width: number, height: number, type: 'image/webp' | 'image/png', quality?: number) {
  const canvas = document.createElement('canvas')
  canvas.width = width; canvas.height = height
  try {
    const context = canvas.getContext('2d')
    if (!context) return null
    context.drawImage(bitmap, 0, 0, width, height)
    const { promise, resolve } = Promise.withResolvers<Blob | null>()
    canvas.toBlob(resolve, type, quality)
    const encoded = await promise
    return encoded?.type === type ? encoded : null
  } finally {
    canvas.width = canvas.height = 0
  }
}

export async function staticImagePreview(blob: Blob) {
  const info = await inspectRaster(blob)
  if (!info.animated) return { blob, animated: false }
  checkRasterSize(info)
  const bitmap = await createImageBitmap(blob)
  try {
    const scale = Math.min(1, 1600 / Math.max(bitmap.width, bitmap.height))
    const still = await encodeRaster(bitmap, Math.max(1, Math.round(bitmap.width * scale)), Math.max(1, Math.round(bitmap.height * scale)), 'image/png')
    if (!still) throw new Error('无法显示动画首帧。')
    return { blob: still, animated: true }
  } finally { bitmap.close() }
}
