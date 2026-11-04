import { describe, expect, it } from 'vitest'
import { decodeMinecraftChallenge, decodeMinecraftConfirmed, takeMinecraftFragment, validMinecraftToken } from '../../app/utils/minecraft-confirmation'
const id = '019a0000-0000-7000-8000-000000000001'
const token = `${id}.${'x'.repeat(43)}`
describe('Minecraft confirmation is explicit and connection-bound', () => {
  it('takes a fragment without retaining it in URL or browser storage', () => {
    let replaced = ''
    expect(takeMinecraftFragment({ hash: `#token=${token}`, pathname: '/minecraft-confirm' }, { replaceState: (_, __, url) => { replaced = String(url) } })).toBe(token)
    expect(replaced).toBe('/minecraft-confirm'); expect(validMinecraftToken(`${token}&actor=admin`)).toBe(false)
  })
  it('accepts exact safe inspection fields without forwarding secret or owner metadata', () => {
    const value = { challengeId: id, purpose: 'BIND_IDENTITY', mode: 'OFFLINE', exactName: 'Steve', expiresAt: '2026-10-27T00:00:00Z', bindingStatus: 'UNBOUND', routeEffect: 'ESTABLISH_MISSING_ROUTE', token, owner: 'private' }
    expect(decodeMinecraftChallenge(value)).not.toHaveProperty('token'); expect(decodeMinecraftChallenge(value)).not.toHaveProperty('owner')
    expect(() => decodeMinecraftChallenge({ ...value, mode: 'AUTO' })).toThrow(); expect(() => decodeMinecraftChallenge({ ...value, exactName: '<script>' })).toThrow()
  })
  it('does not decode browser confirmation as an admission or fabricated owner', () => {
    const value = { challengeId: id, bindingStatus: 'CREATED', connectionState: 'IDENTITY_CONFIRMED', linkId: id, repeated: false, allow: true }
    expect(decodeMinecraftConfirmed(value)).not.toHaveProperty('allow')
    expect(() => decodeMinecraftConfirmed({ ...value, connectionState: 'ALLOWED' })).toThrow(); expect(() => decodeMinecraftConfirmed({ ...value, repeated: 'true' })).toThrow()
  })
})
