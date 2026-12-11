import { describe, expect, it } from 'vitest'
import { decodeOwnProfile, normalizeProfileText, profileEtag } from '../../app/utils/profile'
const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
const base = { principalId: id, displayName: null, bio: null, enteredAt: '2026-10-13T00:00:00Z', updatedAt: null, revision: '0', hasAvatar: false, qq: null, qqRequired: true, handle: null, handleChangeAvailableAt: null }
const response = () => new Response(null, { headers: { ETag: '"v0"' } })
describe('own profile fields are local plain text and exact versions', () => {
  it('decodes the stable versioned response and rejects identity-shaped data', () => {
    expect(decodeOwnProfile(base, response()).principalId).toBe(id)
    expect(decodeOwnProfile({ ...base, businessPermissions: { admin: true } }, response())).not.toHaveProperty('businessPermissions')
    expect(() => decodeOwnProfile({ authenticated: true, user: { sub: id } }, response())).toThrow()
    expect(() => decodeOwnProfile(base, new Response(null, { headers: { ETag: 'W/"v0"' } }))).toThrow()
    expect(() => decodeOwnProfile(base, new Response(null, { headers: { ETag: '"v1"' } }))).toThrow()
    expect(() => decodeOwnProfile({ ...base, revision: 0 }, response())).toThrow()
    expect(() => decodeOwnProfile({ ...base, displayName: 'x', updatedAt: null }, response())).toThrow()
    expect(() => decodeOwnProfile({ ...base, handle: 'test-handle' }, response())).toThrow()
    expect(() => decodeOwnProfile({ ...base, handle: 'MIXED', handleChangeAvailableAt: '2026-11-13T00:00:00Z' }, response())).toThrow()
    expect(profileEtag('9007199254740993')).toBe('"v9007199254740993"')
  })
  it('normalizes whitespace and line endings but preserves markup as escaped plain text', () => {
    expect(normalizeProfileText('\u2003 名字 \u00a0', 64, false)).toBe('名字')
    expect(normalizeProfileText('a\r\nb\rc', 500, true)).toBe('a\nb\nc')
    expect(normalizeProfileText('<script>text</script>', 500, true)).toBe('<script>text</script>')
    expect(normalizeProfileText('\u2003\u00a0', 64, false)).toBeNull()
  })
  it('counts Unicode code points and rejects controls, malformed UTF-16 and overflow', () => {
    expect(normalizeProfileText('😀'.repeat(64), 64, false)).toBe('😀'.repeat(64))
    expect(() => normalizeProfileText('😀'.repeat(65), 64, false)).toThrow()
    expect(() => normalizeProfileText('x\nline', 64, false)).toThrow()
    expect(() => normalizeProfileText('x\u0000', 500, true)).toThrow()
    expect(() => normalizeProfileText('x\uD800', 64, false)).toThrow()
  })
})
