import type { DraftFields, DraftImage } from './content-draft-store'

export const draftImageLimit = 50_000_000
export const draftImageAccept = 'image/jpeg,image/png,image/webp,image/gif'
const reference = /laslog-draft-image:([a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12})/g

export function referencedDraftImages(fields: DraftFields, images: DraftImage[]) {
  if (!images.length) return images
  const ids = new Set<string>()
  for (const field of Object.values(fields)) for (const match of field.matchAll(reference)) ids.add(match[1]!)
  const kept = new Map<string, DraftImage>()
  for (const image of images) if (ids.has(image.id) && !kept.has(image.id)) kept.set(image.id, image)
  return [...kept.values()]
}
export function draftImageMarkdown(image: DraftImage) {
  return `![${image.name.replace(/[[\]\\\r\n]/g, '')}](laslog-draft-image:${image.id})`
}
export function cloudDraftImageMarkdown(body: string, paths: ReadonlyMap<string, string>) {
  return body.replace(reference, (_, id: string) => {
    const path = paths.get(id)
    if (!path) throw new Error('存在未找到的本地图片。请重新插入该图片，或删除对应引用。')
    return path
  })
}

export interface PreparedDraftImage { original: File, optimized: File }
const utf8 = new TextDecoder()

async function pngAnimated(file: File) {
  for (let offset = 8; offset + 8 <= file.size;) {
    const bytes = await file.slice(offset, offset + 8).arrayBuffer()
    const name = utf8.decode(bytes.slice(4))
    if (name === 'acTL') return true
    if (name === 'IDAT' || name === 'IEND') return false
    offset += new DataView(bytes).getUint32(0) + 12
  }
  return false
}

export async function prepareDraftImage(file: File): Promise<PreparedDraftImage> {
  if (file.size < 1 || file.size > draftImageLimit) throw new Error('图片为空或超过 50 MB。')
  const bytes = new Uint8Array(await file.slice(0, 24).arrayBuffer())
  const header = utf8.decode(bytes)
  const jpeg = bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff
  const png = bytes[0] === 0x89 && header.slice(1, 8) === 'PNG\r\n\x1a\n'
  const gif = header.startsWith('GIF87a') || header.startsWith('GIF89a')
  const webp = header.startsWith('RIFF') && utf8.decode(bytes.subarray(8, 12)) === 'WEBP'
  if (!jpeg && !png && !gif && !webp) throw new Error('只接受有效的 JPEG、PNG、WebP 或 GIF 图片。')
  const ext = jpeg ? 'jpeg' : png ? 'png' : gif ? 'gif' : 'webp'
  const safeName = [...file.name.replace(/\.[^.]*$/, '').replace(/[<>:"/\\|?*\p{Cc}\p{Cs}\u2028\u2029]/gu, '').trim()].slice(0, 245).join('') || '图片'
  const original = new File([file], `${safeName}.${ext}`, { type: `image/${ext}` })
  const bitmap = await createImageBitmap(original).catch(() => { throw new Error('无法解码所选图片。') })
  try {
    if (gif || webp && utf8.decode(bytes.subarray(12, 16)) === 'VP8X' && (bytes[20]! & 2) || png && await pngAnimated(original)) return { original, optimized: original }
    const canvas = document.createElement('canvas')
    canvas.width = bitmap.width
    canvas.height = bitmap.height
    const context = canvas.getContext('2d')
    if (!context) return { original, optimized: original }
    context.drawImage(bitmap, 0, 0)
    const { promise, resolve } = Promise.withResolvers<Blob | null>()
    canvas.toBlob(resolve, 'image/webp', 0.85)
    const encoded = await promise
    if (encoded?.type !== 'image/webp' || encoded.size >= original.size) return { original, optimized: original }
    return { original, optimized: new File([encoded], `${safeName}.webp`, { type: encoded.type }) }
  } finally { bitmap.close() }
}

export async function checkDraftImageSpace(bytes: number) {
  const estimate = await navigator.storage?.estimate().catch(() => undefined)
  if (estimate?.quota !== undefined && estimate.usage !== undefined && estimate.quota - estimate.usage < bytes) {
    throw new Error('设备空间不足，未插入图片。请同步云端或清理设备空间。')
  }
}
