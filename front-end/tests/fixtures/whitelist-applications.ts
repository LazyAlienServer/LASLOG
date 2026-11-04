import { serverId } from './servers'
import { rulesId, previewFixture, acceptanceFixture } from './server-rules'
export const applicationId = 'ff254809-8807-48df-b3be-8b849d233bc5'
export function applicationFixture(state: 'SUBMITTED' | 'WITHDRAWN' | 'CLOSED' = 'SUBMITTED') { return { applicationId, serverId, state, revision: state === 'SUBMITTED' ? '0' : '1', rulesId, rulesVersion: '1', statement: '申请加入服务器。', source: 'MEMBER_SELF', submittedAt: '2026-10-14T00:00:00Z', endedAt: state === 'SUBMITTED' ? null : '2026-10-14T01:00:00Z', endReason: state === 'SUBMITTED' ? null : state === 'WITHDRAWN' ? 'VOLUNTARY_WITHDRAWAL' : 'MEMBERSHIP_REMOVAL', review: null, renewal: null, renewalOutcome: null } }
export function applicationsFixture(pending = false) { return { serverId, serverRevision: '3', intake: 'OPEN', rulesVersion: '1', pendingApplicationId: pending ? applicationId : null, activeEntitlementIds: [] as string[], cooldownUntil: null, items: pending ? [applicationFixture()] : [], renewalCandidates: [] } }
export function checkedApplicationRules() { return { preview: { ...previewFixture(), intake: 'OPEN' }, acceptance: acceptanceFixture('2026-10-13T00:00:00Z') } }
