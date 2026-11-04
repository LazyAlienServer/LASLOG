import type { CheckedCooldown, EntitlementExtension } from '../../app/utils/extension-cooldown'
import { directEntitlementFixture } from './entitlement-governance'
import { principalId, serverId } from './servers'
import { applicationId } from './whitelist-applications'
import { reviewerId } from './whitelist-review'
export const extensionId = 'bb254809-8807-48df-b3be-8b849d233bc8'
export function finiteEntitlementFixture() { return { ...directEntitlementFixture(), expiresAt: '2027-01-01T00:00:00Z' } }
export function extensionFixture(): EntitlementExtension { return { extensionId, revision: '1', actorPrincipalId: reviewerId, previousExpiresAt: '2027-01-01T00:00:00Z', expiresAt: null, reason: 'extension reason', extendedAt: '2026-10-16T00:00:00Z' } }
export function cooldownFixture(): CheckedCooldown { const endedAt = new Date(Date.now() - 3600000).toISOString(); const cooldownUntil = new Date(Date.parse(endedAt) + 86400000).toISOString(); return { principalId, serverId, serverRevision: '3', cooldownUntil, impactDigest: 'a'.repeat(64), sources: [{ kind: 'WITHDRAWAL', sourceId: applicationId, endedAt, cooldownUntil }] } }
