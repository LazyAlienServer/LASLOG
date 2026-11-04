import { afterEach, describe, expect, it, vi } from 'vitest'
import { decodeExecutionStatus, executionHeader, fetchGameExecution, withExecution } from '../../app/utils/game-execution'
const id = '019a0000-0000-7000-8000-000000000001'; const server = '019a0000-0000-7000-8000-000000000002'
afterEach(() => vi.unstubAllGlobals())
describe('cumulative game execution status', () => {
  it('requires coherent counts and keeps absent historical header unknown', () => {
    expect(decodeExecutionStatus({ state: 'ENFORCEMENT_PENDING', pendingCommands: '2', appliedCommands: '1' }).state).toBe('ENFORCEMENT_PENDING')
    for (const value of [{ state: 'APPLIED', pendingCommands: '1', appliedCommands: '1' }, { state: 'NOT_REQUIRED', pendingCommands: '0', appliedCommands: '1' }, { state: 'APPLIED', pendingCommands: 0, appliedCommands: '1' }]) expect(() => decodeExecutionStatus(value)).toThrow()
    expect(executionHeader(new Response())).toBeUndefined(); expect(() => executionHeader(new Response(null, { status: 202 }))).toThrow()
    expect(() => executionHeader(new Response(null, { status: 200, headers: { 'X-Game-Execution': 'ENFORCEMENT_PENDING' } }))).toThrow()
    expect(withExecution(() => ({ changed: true }))({}, new Response(null, { status: 202, headers: { 'X-Game-Execution': 'ENFORCEMENT_PENDING' } }))).toEqual({ changed: true, executionState: 'ENFORCEMENT_PENDING' })
  })
  it('uses guarded per-owner status routes without sending or retrying a mutation', async () => {
    const fetcher = vi.fn().mockImplementation(async () => Response.json({ data: { state: 'APPLIED', pendingCommands: '0', appliedCommands: '2' } })); vi.stubGlobal('fetch', fetcher)
    for (const kind of ['SERVER', 'BAN', 'BAN_OWN', 'VISITOR', 'VISITOR_OWN', 'PRINCIPAL', 'GATEWAY'] as const) await fetchGameExecution({ kind, reference: id, scope: server })
    expect(fetcher.mock.calls.map(call => call[0])).toEqual([`/api/v1/servers/${id}/execution`, `/api/v1/servers/${server}/bans/${id}/execution`, `/api/v1/servers/${server}/bans/${id}/execution/me`, `/api/v1/admin/visitor-assignments/${id}/execution`, `/api/v1/me/visitor-assignments/${id}/execution`, `/api/v1/admin/platform-access/${id}/execution`, `/api/v1/admin/gateways/${id}/execution`])
    expect(fetcher.mock.calls.every(call => call[1].method === 'GET' && call[1].body === undefined)).toBe(true)
  })
  it('refuses invalid object references before HTTP and does not retry an unavailable status', async () => {
    const fetcher = vi.fn().mockResolvedValue(Response.json({ error: { code: 'AUTHORIZATION_STATE_UNAVAILABLE' } }, { status: 503 })); vi.stubGlobal('fetch', fetcher)
    expect(() => fetchGameExecution({ kind: 'GATEWAY', reference: '../other' })).toThrow(); expect(() => fetchGameExecution({ kind: 'BAN', reference: id })).toThrow(); expect(fetcher).not.toHaveBeenCalled()
    await expect(fetchGameExecution({ kind: 'PRINCIPAL', reference: id })).rejects.toMatchObject({ code: 'AUTHORIZATION_STATE_UNAVAILABLE' }); expect(fetcher).toHaveBeenCalledTimes(1)
  })
})
