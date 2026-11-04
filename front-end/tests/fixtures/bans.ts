import type { BanDetail, AppealDetail } from '../../app/utils/bans'
import { principalId, serverId } from './servers'
import { reviewerId } from './whitelist-review'
export const banId = 'ab254809-8807-48df-b3be-8b849d233bd1'
export const appealId = 'ab254809-8807-48df-b3be-8b849d233bd2'
export function banFixture(state: BanDetail['state'] = 'ACTIVE'): BanDetail { return { banId, principalId, serverId, creatorId: reviewerId, reason: 'ban reason', createdAt: '2026-10-15T00:00:00Z', expiresAt: state === 'EXPIRED' ? '2026-10-16T00:00:00Z' : null, state, revision: state === 'ACTIVE' ? '0' : '1', endedAt: state === 'ACTIVE' ? null : '2026-10-17T00:00:00Z', endingActorId: state === 'ACTIVE' || state === 'EXPIRED' ? null : reviewerId, endingReason: state === 'ACTIVE' || state === 'EXPIRED' ? null : 'lift reason', emailStatus: 'CHANNEL_UNAVAILABLE' } }
export function appealFixture(state: AppealDetail['state'] = 'SUBMITTED'): AppealDetail { return { appealId, banId, principalId, serverId, statement: 'appeal statement', submittedAt: '2026-10-15T01:00:00Z', state, revision: state === 'SUBMITTED' ? '0' : '1', endedAt: state === 'SUBMITTED' ? null : '2026-10-17T00:00:00Z', reviewerId: state === 'ACCEPTED' || state === 'REJECTED' ? reviewerId : null, note: state === 'REJECTED' ? 'reject reason' : null } }
export function banTargetFixture() { return { principalId, serverId, serverRevision: '3', selfTarget: false, items: [] as BanDetail[] } }
export function ownAppealsFixture(pending = false) { return { ban: banFixture(), cooldownUntil: null as string | null, items: pending ? [appealFixture()] : [] } }
