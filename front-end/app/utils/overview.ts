import { decodeEnvelope, isRecord, requestJson } from './api'
import { decodeEntry } from './entry'
import { pageInstant } from './protected-page'

const limits = { PROFILE: 1, IDENTITIES: 3, SERVERS: 6, PROJECTS: 3, WORKS: 3, ANNOUNCEMENTS: 5, MANAGEMENT: 2 } as const
export type Section = keyof typeof limits
export type SummaryCard = { id: string, title: string | null, detail: string | null, at: string | null }
export type SummaryBlock = { status: 'DATA' | 'EMPTY' | 'UNAVAILABLE' | 'RESTRICTED', items: SummaryCard[] }
export type Overview = { entry: ReturnType<typeof decodeEntry>, sections: Partial<Record<Section, SummaryBlock>> }
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
function invalid(): never { throw new Error('Invalid workspace overview') }

function card(value: unknown, section: Section): SummaryCard {
  if (!isRecord(value) || typeof value.id !== 'string' || !uuid.test(value.id)) return invalid()
  const title = value.title ?? null, detail = value.detail ?? null, at = value.at ?? null
  if ((section !== 'PROFILE' || title !== null) && typeof title !== 'string') return invalid()
  if (section === 'MANAGEMENT' && !['PLATFORM', 'SERVER', 'PROJECT'].includes(String(title))) return invalid()
  if (detail !== null && typeof detail !== 'string') return invalid()
  if (at !== null && !pageInstant(at)) return invalid()
  return { id: value.id, title, detail, at }
}

export function fetchOverview(navigationOnly = false) {
  const requested: Section[] = navigationOnly ? ['MANAGEMENT'] : Object.keys(limits) as Section[]
  return requestJson('/api/v1/overview/home' + (navigationOnly ? '?sections=MANAGEMENT' : ''), decodeEnvelope((value): Overview => {
    if (!isRecord(value) || !isRecord(value.sections)) return invalid()
    const entry = decodeEntry(value.entry)
    const sections: Overview['sections'] = {}
    for (const name of requested) {
      const block = value.sections[name]
      if (!isRecord(block) || !Array.isArray(block.items) || block.items.length > limits[name]) return invalid()
      const { status } = block
      if (status !== 'DATA' && status !== 'EMPTY' && status !== 'UNAVAILABLE' && status !== 'RESTRICTED') return invalid()
      if ((status === 'DATA') !== (block.items.length > 0) || (entry.initialization.state !== 'READY' && status !== 'RESTRICTED')) return invalid()
      const items = block.items.map(item => card(item, name))
      if ((name === 'MANAGEMENT' || name === 'PROFILE') && items.some(item => item.id !== entry.principalId)) return invalid()
      sections[name] = { status, items }
    }
    return { entry, sections }
  }))
}
