import { afterEach, describe, expect, it, vi } from 'vitest'
import { auditCsvHeader, auditExportBody, decodeRetentionStatus, fetchAuditFile } from '../../app/utils/audit-retention'
const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
const status = { policyVersion: 'w07-o1', notificationDays: 90, historyDays: 90, sharedCompletedAt: null, securityCompletedAt: null, lastFailedAt: null, legacyNotifications: '0', dueNotifications: '0', dueAudits: '1', pinnedAudits: '1', dueEndedSessions: '2', pinnedEndedSessions: '2' }
const body = () => auditExportBody('2026-10-20T00:00:00Z', '2026-10-21T00:00:00Z', '', 'ordinary metadata review')
const proof = () => Response.json({ headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' })
afterEach(() => vi.unstubAllGlobals())
describe('retention status and an explicit bounded file export', () => {
  it('keeps exact aggregate strings and drops identities without inventing completion', () => {
    expect(decodeRetentionStatus({ ...status, subject: id })).not.toHaveProperty('subject')
    expect(decodeRetentionStatus({ ...status, dueAudits: '9007199254740993' }).dueAudits).toBe('9007199254740993')
    expect(() => decodeRetentionStatus({ ...status, pinnedAudits: '2' })).toThrow()
    expect(() => decodeRetentionStatus({ ...status, notificationDays: '90' })).toThrow()
    expect(() => decodeRetentionStatus({ ...status, dueEndedSessions: undefined })).toThrow()
  })
  it('accepts only canonical bounded UTC selection and plain reason, not arbitrary scope flags', () => {
    expect(body()).toEqual({ fromAt: '2026-10-20T00:00:00Z', untilAt: '2026-10-21T00:00:00Z', action: null, reason: 'ordinary metadata review', confirmed: true })
    expect(() => auditExportBody('2026-10-01T00:00:00Z', '2026-11-02T00:00:00Z', '', 'reason')).toThrow()
    expect(() => auditExportBody('2026-10-20T00:00:00+08:00', '2026-10-21T00:00:00Z', '', 'reason')).toThrow()
    expect(() => auditExportBody('2026-10-20T00:00:00Z', '2026-10-21T00:00:00Z', 'DROP TABLE', 'reason')).toThrow()
  })
  it('obtains fresh proof and reads real CSV bytes with correlation, never JSON-wrapping the download', async () => {
    const fetcher = vi.fn(async (url: string, options?: RequestInit) => { if (url.endsWith('/csrf')) return proof(); expect(options?.method).toBe('POST'); expect(options?.credentials).toBe('same-origin'); expect(options?.redirect).toBe('error'); expect(new Headers(options?.headers).get('X-CSRF-TOKEN')).toBeTruthy(); expect(JSON.parse(options?.body as string)).toEqual(body()); return new Response(auditCsvHeader, { headers: { 'Content-Type': 'text/csv;charset=UTF-8', 'X-Export-Id': id } }) })
    vi.stubGlobal('fetch', fetcher); const file = await fetchAuditFile(body()); expect(await file.blob.text()).toBe(auditCsvHeader); expect(file.id).toBe(id); expect(fetcher).toHaveBeenCalledTimes(2)
  })
  it('rejects password errors, HTML fallback and oversized byte streams without a successful empty file', async () => {
    let response = () => new Response(JSON.stringify({ error: { code: 'RECENT_AUTHENTICATION_REQUIRED' } }), { status: 403, headers: { 'Content-Type': 'application/json' } })
    vi.stubGlobal('fetch', vi.fn(async (url: string) => url.endsWith('/csrf') ? proof() : response()))
    await expect(fetchAuditFile(body())).rejects.toMatchObject({ code: 'RECENT_AUTHENTICATION_REQUIRED' })
    response = () => new Response('<html>not a log</html>', { headers: { 'Content-Type': 'text/html', 'X-Export-Id': id } }); await expect(fetchAuditFile(body())).rejects.toMatchObject({ kind: 'invalid-response' })
    response = () => new Response(auditCsvHeader + 'x'.repeat(4 * 1024 * 1024), { headers: { 'Content-Type': 'text/csv', 'X-Export-Id': id } }); await expect(fetchAuditFile(body())).rejects.toMatchObject({ kind: 'invalid-response' })
  })
})
