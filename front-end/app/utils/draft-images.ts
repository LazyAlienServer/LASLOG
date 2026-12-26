import type { DraftFields, DraftImage } from './content-draft-store'
import { checkRasterSize, encodeRaster, inspectRaster } from './raster-image'

export const draftImageLimit = 50_000_000
export const draftImageAccept = 'image/jpeg,image/png,image/apng,.apng,image/webp,image/gif'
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

/** Owner capacity still available before this picker adds images. Omit remainingImages for unlimited count. */
export type DraftImageBudget = { perImageBytes: number, remainingBytes: number, remainingImages?: number }
export type DraftImageOutput = { file: File, width: number, height: number }
export type PreparedDraftImage = { original: DraftImageOutput, optimized: DraftImageOutput, animated: boolean }
export const defaultDraftImageBudget: DraftImageBudget = { perImageBytes: draftImageLimit, remainingBytes: draftImageLimit }

async function decode(file: File) {
  return createImageBitmap(file).catch(() => { throw new Error('无法解码所选图片。') })
}

export async function prepareDraftImage(file: File): Promise<PreparedDraftImage> {
  if (file.size < 1 || file.size > draftImageLimit) throw new Error('图片为空或超过本地处理上限 50 MB。')
  const info = await inspectRaster(file)
  if ((file.type === 'image/apng' || /\.apng$/i.test(file.name)) && info.format !== 'png') {
    throw new Error('APNG 文件不是有效的 PNG 图片。')
  }
  checkRasterSize(info)
  const stem = [...file.name.replace(/\.[^.]*$/, '').replace(/[<>:"/\\|?*\p{Cc}\p{Cs}\u2028\u2029]/gu, '').trim()].slice(0, 245).join('') || '图片'
  const source = new File([file], `${stem}.${info.format}`, { type: `image/${info.format}` })
  const bitmap = await decode(source)
  try {
    const { width, height } = bitmap
    const original = { file: source, width, height }
    const bytes = !info.animated && await encodeRaster(bitmap, width, height, 'image/webp', .85)
    const optimized = bytes && bytes.size < source.size
      ? { file: new File([bytes], `${stem}.webp`, { type: bytes.type }), width, height }
      : original
    return { original, optimized, animated: info.animated }
  } finally { bitmap.close() }
}

export async function adjustDraftImage(image: PreparedDraftImage, quality: number, longEdge: number): Promise<DraftImageOutput> {
  const { file, width, height } = image.original
  if (image.animated) throw new Error('动图必须保留原文件。')
  const scale = Math.min(1, longEdge / Math.max(width, height))
  const nextWidth = Math.max(1, Math.round(width * scale)), nextHeight = Math.max(1, Math.round(height * scale))
  const bitmap = await decode(file)
  try {
    const bytes = await encodeRaster(bitmap, nextWidth, nextHeight, 'image/webp', quality / 100)
    if (!bytes || bytes.size >= file.size) throw new Error('调整后未节省空间。请选择较低质量或较小尺寸。')
    return { file: new File([bytes], `${file.name.replace(/\.[^.]+$/, '')}.webp`, { type: bytes.type }), width: nextWidth, height: nextHeight }
  } finally { bitmap.close() }
}

export async function checkDraftImageSpace(bytes: number) {
  const estimate = await navigator.storage?.estimate().catch(() => undefined)
  if (estimate?.quota !== undefined && estimate.usage !== undefined && estimate.quota - estimate.usage < bytes) {
    throw new Error('设备空间不足，未插入图片。请同步云端或清理设备空间。')
  }
}
