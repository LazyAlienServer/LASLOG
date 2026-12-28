import { describe, expect, it } from 'vitest'
import { decodeManagementOverview } from '../../app/utils/management-overview'

const data = <T>(value: T) => ({ status: 'DATA', data: value })
const restricted = { status: 'RESTRICTED', data: null }
const now = '2026-10-01T00:00:00.123456Z'

describe('management overview disclosure', () => {
  it('does not accept platform population, evidence or links in a server-scoped response', () => {
    const requested = ['TOTALS', 'OPERATIONS', 'ACTIONS'] as const
    const current = {
      TOTALS: data({ managedServers: 1 }),
      OPERATIONS: restricted,
      ACTIONS: data(['SERVERS', 'APPEALS']),
    }
    const decode = (sections: unknown) => decodeManagementOverview({ scope: 'SERVER', sections }, requested)
    expect(decode(current).sections.ACTIONS?.data).toEqual(['SERVERS', 'APPEALS'])
    expect(() => decode({ ...current, TOTALS: data({ managedServers: 1, visitors: 7 }) })).toThrow()
    expect(() => decode({ ...current, OPERATIONS: { ...restricted, data: { observedAt: now } } })).toThrow()
    expect(() => decode({ ...current, ACTIONS: data(['APPEALS', 'INVITATIONS']) })).toThrow()
  })

  it('preserves unavailable storage instead of inventing capacity and uses exact decimal values', () => {
    const decode = (STORAGE: unknown) => decodeManagementOverview({ scope: 'PLATFORM', sections: { STORAGE } }, ['STORAGE'])
    expect(decode({ status: 'UNAVAILABLE', data: null }).sections.STORAGE?.data).toBeNull()
    const sample = { observedAt: now, aged: true, files: '12', bytes: '915511550001332671', usableBytes: '9' }
    expect(decode(data(sample)).sections.STORAGE?.data).toEqual(sample)
    expect(() => decode(data({ ...sample, bytes: Number(sample.bytes) }))).toThrow()
  })

  it('rejects a stale response with different selected sections', () => {
    const value = { scope: 'SERVER', sections: { TOTALS: data({ managedServers: 2 }) } }
    expect(() => decodeManagementOverview(value, ['PENDING'])).toThrow()
  })
})
