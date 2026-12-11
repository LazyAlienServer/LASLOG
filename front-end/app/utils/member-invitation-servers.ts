import { isRecord } from './api'
import { normalizeServerText } from './servers'
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const version = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
const instant = (value: unknown): value is string => typeof value === 'string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(value) && Number.isFinite(Date.parse(value))
export interface MemberServerOffer { serverId: string, expiresAt: string | null, usable: boolean, name: string | null, serverRevision: string | null, rulesId: string | null, rulesVersion: string | null, rules: string | null }
export interface MemberServerGrant { serverId: string, expiresAt: string | null, expectedServerRevision: string }
export interface MemberServerConsent { serverId: string, rulesId: string, rulesVersion: string, serverRevision: string }
export function decodeMemberServers(value: unknown): MemberServerOffer[] {
  if (!Array.isArray(value) || value.length > 10) throw new Error('Invalid member servers')
  const rows = value.map((row): MemberServerOffer => {
    if (!isRecord(row) || typeof row.serverId !== 'string' || !uuid.test(row.serverId) || (row.expiresAt !== null && !instant(row.expiresAt)) || typeof row.usable !== 'boolean') throw new Error('Invalid member server offer')
    if (row.usable ? typeof row.name !== 'string' || normalizeServerText(row.name, 64, true, false) !== row.name || !version(row.serverRevision) || typeof row.rulesId !== 'string' || !uuid.test(row.rulesId) || !version(row.rulesVersion) || row.rulesVersion === '0' || typeof row.rules !== 'string' || normalizeServerText(row.rules, 10000, true, true) !== row.rules : ['name', 'serverRevision', 'rulesId', 'rulesVersion', 'rules'].some(key => row[key] !== null)) throw new Error('Invalid purpose-bound current rules')
    return { serverId: row.serverId, expiresAt: row.expiresAt as string | null, usable: row.usable, name: row.name as string | null, serverRevision: row.serverRevision as string | null, rulesId: row.rulesId as string | null, rulesVersion: row.rulesVersion as string | null, rules: row.rules as string | null }
  })
  if (new Set(rows.map(row => row.serverId.toLowerCase())).size !== rows.length) throw new Error('Duplicate attached server')
  return rows
}
export function memberConsents(offers: MemberServerOffer[]): MemberServerConsent[] { if (offers.some(o => !o.usable || !o.rulesId || !o.rulesVersion || !o.serverRevision || (o.expiresAt !== null && Date.parse(o.expiresAt) <= Date.now()))) throw new Error('Member offer unavailable'); return offers.map(o => ({ serverId: o.serverId, rulesId: o.rulesId!, rulesVersion: o.rulesVersion!, serverRevision: o.serverRevision! })) }
export function validateMemberGrants(grants: MemberServerGrant[]) { if (!grants.length || grants.length > 10 || new Set(grants.map(g => g.serverId)).size !== grants.length || grants.some(g => !uuid.test(g.serverId) || !version(g.expectedServerRevision) || (g.expiresAt !== null && (!instant(g.expiresAt) || Date.parse(g.expiresAt) <= Date.now())))) throw new Error('Invalid attached member grant') }
