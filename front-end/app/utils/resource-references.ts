import type { MarkdownIt } from 'markdown-it'
import { isRecord } from './api'
import { resourceKey, resourceKinds, resourceName } from './resource-picker'
import type { ReferenceForm, ResourceKey, ResourceKind, ResourceProjection } from './resource-picker'

export type ResourceReference = ResourceKey & { label: string, form: ReferenceForm }
const idPattern = '[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}'
const uuid = new RegExp(`^${idPattern}$`)
const directive = new RegExp(`^(:{1,2})(${resourceKinds.join('|')})\\[((?:[^\\[\\]\\\\<>\x60\\p{Cc}\\p{Cs}\\u2028\\u2029]|\\\\[\\[\\]\\\\]){0,120})\\]\\{id="(${idPattern})"(?:[ \\t]+size="(compact|full)")?\\}`, 'u')

function readDirective(source: string, start: number, card: boolean) {
  const match = directive.exec(source.slice(start, start + 320))
  if (!match || (match[1] === '::') !== card || (!card && match[5])) return undefined
  const value: ResourceReference = {
    kind: match[2] as ResourceKind, id: match[4]!.toLowerCase(),
    label: match[3]!.replace(/\\([[\]\\])/g, '$1').trim(), form: card ? (match[5] as ReferenceForm | undefined) ?? 'compact' : 'inline',
  }
  return { value, end: start + match[0].length }
}

export function resourceDirectiveAt(markup: string, start: number) {
  return readDirective(markup, start, markup.startsWith('::', start))
}

export function parseResourceDirective(markup: string) {
  const parsed = resourceDirectiveAt(markup, 0)
  return parsed?.end === markup.length ? parsed.value : undefined
}

export function resourceMarkdown(target: ResourceKey, form: ReferenceForm, label = '') {
  if (!resourceKinds.includes(target.kind) || !uuid.test(target.id) || /[<>`\p{Cc}\p{Cs}\u2028\u2029]/u.test(label) || Array.from(label).length > 120) return undefined
  const marker = form === 'inline' ? ':' : '::'
  const option = form === 'full' ? ' size="full"' : ''
  return `${marker}${target.kind}[${label.replace(/[[\]\\]/g, '\\$&')}]{id="${target.id.toLowerCase()}"${option}}`
}

export function addResourceReferences(parser: MarkdownIt) {
  parser.inline.ruler.before('escape', 'laslog_resource_inline', (state, silent) => {
    if (state.env.laslogReferences !== true || state.src.charCodeAt(state.pos) !== 58 || state.src[state.pos - 1] === ':' || state.linkLevel) return false
    const found = readDirective(state.src, state.pos, false)
    if (!found || found.end > state.posMax) return false
    if (!silent) {
      const token = state.push('laslog_resource', 'span', 0)
      token.meta = found.value
      token.content = state.src.slice(state.pos, found.end)
    }
    state.pos = found.end
    return true
  })
  parser.core.ruler.after('inline', 'laslog_resource_cards', (state) => {
    if (state.env.laslogReferences !== true) return
    const input = state.tokens
    let output: typeof input | undefined
    for (let i = 0; i < input.length; i++) {
      const open = input[i]!, inline = input[i + 1]
      if (open.type === 'paragraph_open' && inline?.type === 'inline' && input[i + 2]?.type === 'paragraph_close') {
        const content = inline.content.trim()
        const found = content.startsWith('::') && readDirective(content, 0, true)
        if (found && found.end === content.length) {
          output ??= input.slice(0, i)
          inline.type = 'laslog_resource'
          inline.tag = 'div'
          inline.meta = found.value
          inline.map = open.map
          output.push(inline)
          i += 2
          continue
        }
      }
      output?.push(open)
    }
    if (output) state.tokens = output
  })
}

const routes: Record<Exclude<ResourceKind, 'task' | 'stage' | 'milestone'>, string> = {
  user: '/profiles/', project: '/projects/', work: '/works?work=', server: '/servers/', announcement: '/announcements?id=', poll: '/polls?poll=',
}
export function decodeResourceProjection(value: unknown): ResourceProjection {
  const optionalText = (item: unknown): item is string | undefined => item === undefined || typeof item === 'string'
  if (!isRecord(value) || typeof value.kind !== 'string' || !resourceKinds.includes(value.kind as ResourceKind)
    || typeof value.id !== 'string' || !uuid.test(value.id) || typeof value.title !== 'string'
    || !(value.projectId === undefined || (typeof value.projectId === 'string' && uuid.test(value.projectId)))
    || !optionalText(value.summary) || !optionalText(value.state) || !optionalText(value.frozenLabel)) throw new Error('Invalid resource projection')
  return { kind: value.kind as ResourceKind, id: value.id, title: value.title, projectId: value.projectId, summary: value.summary, state: value.state, frozenLabel: value.frozenLabel }
}

export function decodeMentionCandidates(value: unknown) {
  if (!Array.isArray(value) || value.length > 100) throw new Error('Invalid mention candidates')
  const candidates = value.map(decodeResourceProjection)
  if (candidates.some(item => item.kind !== 'user') || new Set(candidates.map(resourceKey)).size !== candidates.length) throw new Error('Invalid mention candidate identity')
  return candidates
}

export function decodeReferenceBody(value: unknown, response: Response | undefined, expected: { version: string, revisionId?: string, author?: boolean }) {
  if (response?.headers.has('ETag') || !isRecord(value) || value.version !== expected.version
    || (expected.revisionId !== undefined && value.revisionId !== expected.revisionId)
    || !(value.markdown === null || (typeof value.markdown === 'string' && value.markdown.length <= 200000))
    || (expected.author && value.resources !== null)
    || !(value.resources === null || (Array.isArray(value.resources) && value.resources.length <= 100))) throw new Error('Invalid reference body')
  const resources = Array.isArray(value.resources) ? value.resources.map(decodeResourceProjection) : undefined
  if (resources && new Set(resources.map(resourceKey)).size !== resources.length) throw new Error('Duplicate resource projection')
  return { markdown: value.markdown, resources }
}

/** Only exact same-origin detail routes are candidates. Never treat arbitrary URLs as resources. */
export function resourceFromLocation(raw: string, origin: string): (ResourceKey & { projectId?: string }) | undefined {
  if (!/^\/(?!\/)|^https?:\/\//i.test(raw) || /[\s\\\p{Cc}]/u.test(raw)) return
  let url: URL
  try { url = new URL(raw, origin) } catch { return }
  if (url.origin !== origin || url.username || url.password || url.hash) return
  const normal = url.pathname.match(/^\/(profiles|projects|works|servers|announcements|polls)\/([^/]+)$/)
  if (normal && uuid.test(normal[2]!)) {
    const types = { profiles: 'user', projects: 'project', works: 'work', servers: 'server', announcements: 'announcement', polls: 'poll' } as const
    const kind = types[normal[1] as keyof typeof types]
    const id = normal[2]!.toLowerCase()
    if (!url.search) return { kind, id }
    if (kind !== 'project' || url.searchParams.size !== 2) return
    for (const child of ['task', 'stage', 'milestone'] as const) {
      const key = url.searchParams.get(child)
      if (key && uuid.test(key) && url.searchParams.get('tab') === (child === 'task' ? 'tasks' : 'progress')) {
        return { kind: child, id: key.toLowerCase(), projectId: id }
      }
    }
    return
  }
  if (url.searchParams.size !== 1) return
  const legacy = { '/works': ['work', 'work'], '/announcements': ['announcement', 'id'], '/polls': ['poll', 'poll'] } as const
  const entry = legacy[url.pathname as keyof typeof legacy]
  const id = entry && url.searchParams.get(entry[1])
  if (id && uuid.test(id)) return { kind: entry[0], id: id.toLowerCase() }
}

const backlinkSourceKinds = {
  WORK_BODY: 'work',
  PROJECT_DESCRIPTION: 'project',
  ANNOUNCEMENT_BODY: 'announcement',
  POLL_DESCRIPTION: 'poll',
  TASK_DESCRIPTION: 'task',
  TASK_COMPLETION: 'task',
  STAGE_DESCRIPTION: 'stage',
  MILESTONE_DESCRIPTION: 'milestone',
} as const

export interface BacklinkSource {
  field: keyof typeof backlinkSourceKinds | 'PROJECT_COMPLETION'
  id: string
  projectId?: string
  title: string
}
export function decodeBacklinkSource(value: unknown): BacklinkSource {
  if (!isRecord(value) || typeof value.field !== 'string'
    || !(Object.hasOwn(backlinkSourceKinds, value.field) || value.field === 'PROJECT_COMPLETION')
    || (value.field === 'PROJECT_COMPLETION' && value.projectId === undefined)
    || typeof value.id !== 'string' || !uuid.test(value.id) || typeof value.title !== 'string'
    || (value.projectId !== undefined && (typeof value.projectId !== 'string' || !uuid.test(value.projectId)))) throw new Error('Invalid backlink source')
  return { field: value.field as BacklinkSource['field'], id: value.id, projectId: value.projectId, title: value.title }
}
export const backlinkKey = (source: BacklinkSource) => `${source.field}:${source.id}`
export function backlinkLocation(source: BacklinkSource) {
  if (!uuid.test(source.id)) return
  if (source.field === 'PROJECT_COMPLETION') {
    if (!source.projectId || !uuid.test(source.projectId)) return
    return { href: `/projects/${source.projectId}?completionId=${source.id}`, label: '项目完成记录' }
  }
  const kind = backlinkSourceKinds[source.field]
  const href = resourceLocation({ ...source, kind })
  return href ? { href, label: resourceName[kind] } : undefined
}

export function resourceLocation(resource: ResourceProjection) {
  const { kind, id, projectId } = resource
  if (!uuid.test(id)) return undefined
  if (kind === 'task' || kind === 'stage' || kind === 'milestone') {
    if (!projectId || !uuid.test(projectId)) return undefined
    return `/projects/${projectId}?tab=${kind === 'task' ? 'tasks&task' : 'progress&stage'}=${id}`
  }
  return routes[kind] + id
}
