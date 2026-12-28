import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { connectionPath } from './minecraft-connections'
import type { ConnectionScope } from './minecraft-connections'
import { pageInstant } from './protected-page'
import { normalizeServerText } from './servers'

export interface MinecraftSource {
  address: string
  provenance: 'DIRECT' | 'TRUSTED_PROXY'
  ageAnchor: string
  expiresAt: string
}
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/
const octet = '(?:25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9]?[0-9])'
const v4 = new RegExp(`^(?:${octet}\\.){3}${octet}$`)
const mask4 = new RegExp(`^(?:${octet}\\.){3}0/24$`)
const mask6 = /^(?:[a-f0-9]{1,4}:){3}0:0:0:0:0\/48$/i

function validAddress(address: string) {
  if (v4.test(address)) return true
  if (!/^[0-9a-f:]{2,39}$/i.test(address) || !address.includes(':')) return false
  return URL.canParse(`https://[${address}]/`)
}

function decodeSource(value: unknown, masked: boolean): MinecraftSource {
  if (!isRecord(value) || (value.provenance !== 'DIRECT' && value.provenance !== 'TRUSTED_PROXY')
    || !pageInstant(value.ageAnchor) || !pageInstant(value.expiresAt)
    || Date.parse(value.expiresAt) - Date.parse(value.ageAnchor) !== (masked ? 90 : 30) * 86_400_000) throw new Error('Invalid source evidence')
  const address = masked ? value.source : value.address
  if (typeof address !== 'string' || (masked ? !mask4.test(address) && !mask6.test(address) : !validAddress(address))) throw new Error('Invalid source address')
  return { address, provenance: value.provenance, ageAnchor: value.ageAnchor, expiresAt: value.expiresAt }
}

export function readScopedSource(scope: ConnectionScope, connection: string) {
  if (scope.kind !== 'server' || !uuid.test(connection)) throw new Error('Invalid scoped source')
  return requestJson(`${connectionPath(scope)}/${connection}/source`, decodeEnvelope(value => decodeSource(value, true)))
}

export async function investigateMinecraftSource(connection: string, reason: string) {
  if (!uuid.test(connection)) throw new Error('Invalid investigation target')
  const body = { reason: normalizeServerText(reason, 512, true, false), confirmed: true }
  return requestJson(`/api/v1/platform/minecraft/connections/${connection}/source-investigations`, decodeEnvelope(value => decodeSource(value, false)), {
    method: 'POST', csrf: await fetchProof(), body,
  })
}
