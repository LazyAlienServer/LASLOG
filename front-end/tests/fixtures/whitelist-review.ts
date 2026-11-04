import { applicationFixture, applicationId } from './whitelist-applications'
import { principalId, serverId } from './servers'
export const reviewerId = 'aa254809-8807-48df-b3be-8b849d233bc7'
export const entitlementId = 'aa254809-8807-48df-b3be-8b849d233bc6'
export function reviewedFixture(decision: 'APPROVE' | 'REJECT' = 'APPROVE', note: string | null = null, selfReview = false) { return { ...applicationFixture(), state: decision === 'APPROVE' ? 'APPROVED' : 'REJECTED', revision: '1', endedAt: '2026-10-14T01:00:00Z', endReason: decision === 'APPROVE' ? 'APPLICATION_APPROVED' : 'APPLICATION_REJECTED', review: { decision, reviewerPrincipalId: selfReview ? principalId : reviewerId, reviewedAt: '2026-10-14T01:00:00Z', note, selfReview, entitlementId: decision === 'APPROVE' ? entitlementId : null, actorKind: 'HUMAN', banId: null } } }
export function reviewPreviewFixture() { return { application: applicationFixture(), applicantPrincipalId: principalId, acceptedRules: '提交时的原始规则。', renewalOriginal: null } }
export function reviewQueueFixture(selfReview = false) { return [{ applicationId, principalId, revision: '0', rulesVersion: '1', submittedAt: '2026-10-14T00:00:00Z', selfReview }] }
export function entitlementFixture(state: 'ACTIVE' | 'EXPIRED' | 'MEMBERSHIP_REMOVAL' = 'ACTIVE') { return { entitlementId, serverId, applicationId, source: 'APPLICATION_APPROVAL', state, revision: state === 'ACTIVE' ? '0' : '1', createdAt: '2026-10-14T01:00:00Z', expiresAt: state === 'EXPIRED' ? '2026-10-14T02:00:00Z' : null, endedAt: state === 'ACTIVE' ? null : '2026-10-14T02:00:00Z' } }
