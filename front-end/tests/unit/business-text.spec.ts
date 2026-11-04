import { afterEach, expect, it, vi } from 'vitest'
import { decodeApplicationDetail, withdrawApplication } from '../../app/utils/whitelist-applications'
import { decodeEntitlementDetail } from '../../app/utils/entitlement-governance'
import { decodeBan, decodeAppeal } from '../../app/utils/bans'
import { decodeLifecycleHistory } from '../../app/utils/server-lifecycle'
import { decodeRetentionStatus } from '../../app/utils/audit-retention'
import { applicationFixture } from '../fixtures/whitelist-applications'
import { reviewedFixture } from '../fixtures/whitelist-review'
import { directEntitlementFixture } from '../fixtures/entitlement-governance'
import { banFixture, appealFixture, banId } from '../fixtures/bans'
import { principalId } from '../fixtures/servers'
afterEach(() => vi.unstubAllGlobals())
const expiredApplication = () => ({ ...applicationFixture('WITHDRAWN'), statement: null, expiredTextFields: ['statement'] })
it('expired application requires the exact current representation while retaining its command revision', () => {
  const row = expiredApplication(); expect(decodeApplicationDetail(row, new Response('', { headers: { ETag: '"v1-text1"' } }))).toMatchObject({ revision: '1', statement: null, expiredTextFields: ['statement'] })
  for (const etag of ['"v1"', 'W/"v1-text1"', '"v1-text2"']) expect(() => decodeApplicationDetail(row, new Response('', { headers: { ETag: etag } }))).toThrow()
})
it('null text without evidence, live-record erasure, duplicate fields and retained expired bodies are rejected', () => {
  for (const row of [{ ...expiredApplication(), expiredTextFields: undefined }, { ...applicationFixture(), statement: null, expiredTextFields: ['statement'] }, { ...expiredApplication(), expiredTextFields: ['statement', 'statement'] }, { ...expiredApplication(), expiredTextFields: ['rules'] }, { ...expiredApplication(), statement: 'must not leak' }]) expect(() => decodeApplicationDetail(row)).toThrow()
})
it('human review expiry differs from an absent optional note and cannot erase SYSTEM codes', () => {
  const row = reviewedFixture('REJECT', 'human note'); expect(decodeApplicationDetail({ ...row, statement: null, review: { ...row.review, note: null }, expiredTextFields: ['review.note', 'statement'] }).review!.note).toBeNull()
  expect(() => decodeApplicationDetail({ ...row, review: { ...row.review, note: null } })).toThrow()
  expect(() => decodeApplicationDetail({ ...row, review: { ...row.review, actorKind: 'SYSTEM', reviewerPrincipalId: null, banId, note: null }, expiredTextFields: ['review.note'] })).toThrow()
})
it('ended source attribution keeps source and actor but accepts only declared erased reasons', () => {
  const row = directEntitlementFixture('VOLUNTARY_SURRENDER'); const value = { ...row, grant: { ...row.grant!, reason: null }, expiredTextFields: ['grant.reason'] }
  expect(decodeEntitlementDetail(value, new Response('', { headers: { ETag: '"v1-text1"' } }))).toMatchObject({ source: 'DIRECT_GRANT', principalId, grant: { grantorPrincipalId: row.grant!.grantorPrincipalId, reason: null } })
  expect(() => decodeEntitlementDetail({ ...value, expiredTextFields: ['grant.reason', 'ending.reason'] })).toThrow()
})
it('ban and appeal field masks describe text only and keep the restriction outcome', () => {
  expect(decodeBan({ ...banFixture('LIFTED'), reason: null, endingReason: null, expiredTextFields: ['reason', 'endingReason'] }, new Response('', { headers: { ETag: '"v1-text3"' } }))).toMatchObject({ state: 'LIFTED', revision: '1' })
  expect(decodeAppeal({ ...appealFixture('REJECTED'), statement: null, note: null, expiredTextFields: ['statement', 'note'] }, new Response('', { headers: { ETag: '"v1-text3"' } }))).toMatchObject({ state: 'REJECTED', reviewerId: appealFixture('REJECTED').reviewerId })
  expect(() => decodeAppeal({ ...appealFixture('MOOT'), expiredTextFields: ['note'] })).toThrow()
})
it('operation-history expiry is explicit and never fabricated from an ordinary null', () => {
  const row = { eventId: banId, actorPrincipalId: principalId, action: 'ARCHIVE', reason: null, revision: '1', closedApplications: 0, emailStatus: 'CHANNEL_UNAVAILABLE', occurredAt: '2023-10-21T00:00:00Z', reasonExpired: true }
  expect(decodeLifecycleHistory([row])[0]).toMatchObject({ reason: null, reasonExpired: true, actorPrincipalId: principalId })
  expect(() => decodeLifecycleHistory([{ ...row, reasonExpired: 'true' }])).toThrow(); expect(() => decodeLifecycleHistory([{ ...row, reasonExpired: undefined }])).toThrow()
})
it('repeat withdrawal binds the text mask and sends no erased body or automatic replay', async () => {
  const row = expiredApplication(); const fetcher = vi.fn().mockResolvedValueOnce(Response.json({ headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' })).mockResolvedValueOnce(Response.json({ data: row })); vi.stubGlobal('fetch', fetcher)
  await withdrawApplication(decodeApplicationDetail(row)); expect(fetcher).toHaveBeenCalledTimes(2); expect(fetcher.mock.calls[1]![1].headers.get('If-Match')).toBe('"v1-text1"'); expect(JSON.parse(fetcher.mock.calls[1]![1].body)).toEqual({ confirmed: true })
})
it('current aggregate policy requires bounded business progress without a text or identity payload', () => {
  const row = { policyVersion: 'w07-p1', notificationDays: 90, historyDays: 90, sharedCompletedAt: null, securityCompletedAt: null, lastFailedAt: null, legacyNotifications: '0', dueNotifications: '0', dueAudits: '0', pinnedAudits: '0', dueEndedSessions: '0', pinnedEndedSessions: '0', business: { endedYears: 2, completedAt: null, dueFields: '3', protectedFields: '2' } }
  expect(decodeRetentionStatus(row).business!.dueFields).toBe('3'); expect(() => decodeRetentionStatus({ ...row, business: undefined })).toThrow(); expect(() => decodeRetentionStatus({ ...row, business: { ...row.business, dueFields: 3 } })).toThrow()
})
