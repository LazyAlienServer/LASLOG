import MarkdownIt from 'markdown-it'
import type { Token } from 'markdown-it'
import { addMarkdownExtensions } from './markdown-extensions'
import { addResourceReferences } from './resource-references'
import type { ResourceReference } from './resource-references'
import { resourceKey } from './resource-picker'
import type { ResourceKey } from './resource-picker'

export type { Token as MarkdownToken } from 'markdown-it'

const parser = new MarkdownIt({ html: false, linkify: false, breaks: true }).use(addMarkdownExtensions).use(addResourceReferences)
const uuid = '[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}'
const imagePath = new RegExp(`^/api/v1/works/(${uuid})/files/(${uuid})/content(?:\\?disposition=inline)?$`)
const localPage = /^\/(?:projects|servers|profiles|works|announcements|polls|people)(?:\/[a-zA-Z0-9_-]+)*(?:\?(?:id|poll|work)=[a-f0-9-]{36})?$/
const anchorPattern = /^[\p{L}\p{N}][\p{L}\p{M}\p{N}_-]{0,79}$/u
const customIdPattern = /^[a-z][a-z0-9_-]{0,63}$/
const shellId = 'main-content'
const markupStart = ':::laslog-'
const draftImagePath = /^laslog-draft-image:([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})$/
const captionLimit = 300
export const imageAlignments = ['left', 'center', 'right'] as const
export const imageSizes = ['auto', '25', '50', '75', '100'] as const
export type ImageAlignment = typeof imageAlignments[number]
export type ImageSize = typeof imageSizes[number]
export type MarkdownImage = { url: string | null, alt: string, draftId?: string }
export type ImageLayout = { columns: 1 | 2 | 3, align: ImageAlignment, size: ImageSize, caption: string, images: MarkdownImage[] }
export type MarkdownHeading = { id: string, text: string, level: number, start: number, marker?: string }
export type MarkdownPart = { token: Token, heading?: MarkdownHeading } | { media: ImageLayout }

export function protectedImageUrl(destination: string, workId?: string) {
  const match = imagePath.exec(destination)
  if (!match || match[1]!.toLowerCase() !== workId?.toLowerCase()) return null
  return `/api/v1/works/${match[1]!.toLowerCase()}/files/${match[2]!.toLowerCase()}/content?disposition=inline`
}

export type ProjectWorkDocumentKind = 'task' | 'task-completion' | 'stage' | 'milestone'
export type ProjectDocumentKind = ProjectWorkDocumentKind | 'post' | 'completion'
export type ProjectMediaDocument = { projectId: string, purpose: ProjectDocumentKind, documentId: string }
export type ProjectWorkDocument = ProjectMediaDocument & { purpose: ProjectWorkDocumentKind }
export type ProjectImageOwner = ProjectMediaDocument | { projectId: string, purpose: 'description' | 'cover', documentId?: undefined }

const projectMediaPath = /^\/api\/v1\/projects\/([a-f0-9-]{36})\/media\/(description|cover|task|task-completion|stage|milestone|post|completion)\/(?:([a-f0-9-]{36})\/)?([a-f0-9-]{36})\/content\?disposition=inline$/

export function protectedProjectImageUrl(destination: string, projectId: string, purpose: ProjectImageOwner['purpose'], documentId?: string) {
  const match = projectMediaPath.exec(destination)
  return match?.[1] === projectId && match[2] === purpose && match[3] === documentId ? destination : null
}

export function readMarkdownAnchor(hash: string) {
  if (!hash.startsWith('#')) return null
  try {
    const id = decodeURIComponent(hash.slice(1))
    return anchorPattern.test(id) ? id : null
  } catch { return null }
}

export function markdownLink(href: string) {
  const split = href.indexOf('#')
  const path = split === -1 ? href : href.slice(0, split)
  if ((!path || localPage.test(path)) && (split === -1 || readMarkdownAnchor(href.slice(split)))) return href || null
  if (!/^https:\/\//i.test(href)) return null
  try {
    const url = new URL(href)
    return url.username || url.password ? null : url.href
  } catch { return null }
}

function plainText(tokens: Token[]): string {
  return tokens.map(token => token.type === 'image' ? imageAlt(token)
    : token.type === 'laslog_resource' ? '资源引用'
    : token.type === 'softbreak' || token.type === 'hardbreak' ? ' ' : token.nesting === 0 ? token.content : '').join('')
}

export function imageAlt(token: Token) {
  return token.children ? plainText(token.children) : token.content
}

export function markdownImage(token: Token, workId?: string, authorPreview = false, project?: string | ProjectMediaDocument): MarkdownImage {
  const destination = String(token.attrGet('src') ?? '')
  const url = typeof project === 'string' ? protectedProjectImageUrl(destination, project, 'description')
    : project ? protectedProjectImageUrl(destination, project.projectId, project.purpose, project.documentId)
      : protectedImageUrl(destination, workId)
  return {
    url,
    alt: imageAlt(token),
    ...(authorPreview ? { draftId: draftImagePath.exec(destination)?.[1] } : {}),
  }
}

const normalLayout = { columns: 1, align: 'center', size: 'auto', caption: '' } as const

function paragraph(tokens: Token[], index: number) {
  return tokens[index]?.type === 'paragraph_open' && tokens[index + 1]?.type === 'inline' && tokens[index + 2]?.type === 'paragraph_close'
    ? tokens[index + 1] : undefined
}

function onlyImage(token: Token | undefined) {
  const children = token?.children
  return children?.length === 1 && children[0]?.type === 'image' ? children[0] : undefined
}

function startLayout(marker: string): Omit<ImageLayout, 'images' | 'caption'> | undefined {
  const single = /^:::laslog-image (left|center|right) (auto|25|50|75|100)$/.exec(marker)
  if (single) return { columns: 1, align: single[1] as ImageAlignment, size: single[2] as ImageSize }
  const group = /^:::laslog-gallery ([23])$/.exec(marker)
  if (group) return { columns: group[1] === '2' ? 2 : 3, align: 'center', size: 'auto' }
}

export function validMediaCaption(caption: string) {
  return [...caption].length <= captionLimit && !/[\p{Cc}\p{Cs}\u2028\u2029]/u.test(caption)
}

function closingCaption(token: Token | undefined) {
  // Encoded text cannot become additional CommonMark image nodes in a caption.
  const marker = /^:::laslog-end(?: ([%A-Za-z0-9_.!~*'()-]+))?$/.exec(token?.content ?? '')
  if (!marker) return null
  try {
    const caption = decodeURIComponent(marker[1] ?? '')
    return validMediaCaption(caption) ? caption : null
  } catch { return null }
}

function layoutAt(tokens: Token[], index: number, workId?: string, authorPreview = false, projectId?: string | ProjectMediaDocument) {
  const settings = startLayout(paragraph(tokens, index)?.content ?? '')
  if (!settings) return
  const images: MarkdownImage[] = []
  let next = index + 3
  for (let token = onlyImage(paragraph(tokens, next)); token; token = onlyImage(paragraph(tokens, next))) {
    images.push(markdownImage(token, workId, authorPreview, projectId))
    next += 3
  }
  if (settings.columns === 1 ? images.length !== 1 : images.length < 2) return
  const caption = closingCaption(paragraph(tokens, next))
  if (caption === null) return
  return { media: { ...settings, caption, images }, next: next + 3 }
}

function requestedAnchor(token: Token) {
  const last = token.children?.at(-1)
  const match = /(?:^|\s)\{#([^{}]*)\}$/.exec(token.content)
  if (!match || last?.type !== 'text' || !last.content.endsWith(match[0])) return
  last.content = last.content.slice(0, -match[0].length)
  return match[1]!
}

export function contentReferenceKeys(source: string): ResourceKey[] {
  if (!source.includes(':')) return []
  const keys = new Map<string, ResourceKey>()
  const visit = (tokens: readonly Token[]) => {
    for (const token of tokens) {
      if (token.type === 'laslog_resource') {
        const { kind, id } = token.meta as ResourceReference
        keys.set(resourceKey({ kind, id }), { kind, id })
      } else if (token.children?.length && token.type !== 'image') visit(token.children)
    }
  }
  visit(parser.parse(source, { laslogReferences: true }))
  return [...keys.values()]
}

export function parseContentMarkdown(source: string, workId?: string, authorPreview = false, projectId?: string | ProjectMediaDocument, references = false) {
  const tokens = parser.parse(source, { laslogReferences: references })
  const parts: MarkdownPart[] = []
  const headings: MarkdownHeading[] = []
  const reserved = new Set<string>()
  const headingTokens = new Map<Token, MarkdownHeading>()
  const footnotes = new Set<string>()
  const warnings: { line: number, type: 'duplicate' | 'invalid' }[] = []
  for (const [index, token] of tokens.entries()) {
    if (token.type === 'laslog_footnote_def') {
      if (footnotes.has(token.info)) {
        token.type = 'text'
        token.content = `[^${token.info}]: ${token.content}`
      } else footnotes.add(token.info)
    }
    if (token.type === 'inline' && tokens[index - 2]?.type === 'list_item_open') {
      const first = token.children?.[0]
      const task = first?.type === 'text' && /^\[([ xX])\][ \t]/.exec(first.content)
      if (task && first) {
        token.meta = { taskChecked: task[1]!.trim() !== '' }
        first.content = first.content.slice(task[0].length)
      }
    }
    if (token.type !== 'heading_open' || !/^h[123]$/.test(token.tag)) continue
    const inline = tokens[index + 1]!
    const marker = requestedAnchor(inline)
    const start = token.map![0]
    const text = plainText(inline.children ?? []).trim()
    if (marker !== undefined) {
      if (!customIdPattern.test(marker) || marker === shellId) warnings.push({ line: start + 1, type: 'invalid' })
      else if (reserved.has(marker)) warnings.push({ line: start + 1, type: 'duplicate' })
      else if (text) reserved.add(marker)
    }
    if (text) {
      const heading = { id: '', text, level: Number(token.tag[1]), start, marker }
      headings.push(heading)
      headingTokens.set(token, heading)
    }
  }
  const used = new Set([shellId, ...reserved])
  const nextSuffix = new Map<string, number>()
  for (let index = 0; index < tokens.length;) {
    const token = tokens[index]!
    const inline = paragraph(tokens, index)
    const layout = layoutAt(tokens, index, workId, authorPreview, projectId)
    const standalone = onlyImage(inline)
    if (layout) {
      parts.push({ media: layout.media })
      index = layout.next
    } else if (standalone) {
      parts.push({ media: { ...normalLayout, images: [markdownImage(standalone, workId, authorPreview, projectId)] } })
      index += 3
    } else {
      const heading = headingTokens.get(token)
      if (heading) {
        if (heading.marker && reserved.delete(heading.marker)) heading.id = heading.marker
        else {
          const slug = heading.text.normalize('NFKC').toLowerCase().replace(/[^\p{L}\p{N}\p{M}_-]+/gu, '-').replace(/^[^\p{L}\p{N}]+|[-_]+$/gu, '')
          const base = (slug.length > 64 ? [...slug].slice(0, 64).join('') : slug) || 'section'
          let id = base
          if (used.has(id)) {
            let suffix = nextSuffix.get(base) ?? 2
            do { id = `${base}-${suffix++}` } while (used.has(id))
            nextSuffix.set(base, suffix)
          }
          heading.id = id
          used.add(id)
        }
      }
      parts.push({ token, heading })
      index++
    }
  }
  return { parts, headings, warnings, footnotes }
}

export function parseLayoutSelection(source: string, workId?: string, projectId?: string | ProjectMediaDocument) {
  // Selection may be a set of consecutive images (one per line) or one complete figure.
  const normalized = source.trim().replace(/\r\n?/g, '\n')
  if (!normalized) return null
  const parsed = parseContentMarkdown(normalized.startsWith(markupStart) ? normalized : normalized.replace(/\n+/g, '\n\n'), workId, true, projectId)
  if (parsed.parts.some(part => !('media' in part))) return null
  const figures = parsed.parts.flatMap(part => 'media' in part ? [part.media] : [])
  const images = figures.flatMap(figure => figure.images)
  if (!images.length || images.some(image => !image.url && !image.draftId)) return null
  return { ...(figures.length === 1 ? figures[0]! : { ...normalLayout, columns: 2 as const }), images }
}

export function markdownImageLayout(layout: ImageLayout, separated = false) {
  const images = layout.images.map(({ url, alt, draftId }) => `![${alt.replace(/[!"#$%&'()*+,\-./:;<=>?@[\\\]^_`{|}~]/g, '\\$&').replace(/\s+/g, ' ')}](${url ?? `laslog-draft-image:${draftId}`})`)
  if (separated || (layout.columns === 1 && layout.align === 'center' && layout.size === 'auto' && !layout.caption)) return images.join('\n\n')
  const start = layout.columns === 1 ? `:::laslog-image ${layout.align} ${layout.size}` : `:::laslog-gallery ${layout.columns}`
  return [start, ...images, `:::laslog-end${layout.caption ? ' ' + encodeURIComponent(layout.caption) : ''}`].join('\n\n')
}
