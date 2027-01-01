import { afterEach, describe, expect, it, vi } from 'vitest'
import { changeServerRole, decodeManagedServers, decodeServerDetail, decodeServerRole, editServer, fetchServerPresentation, normalizeConnectionAddress, normalizeServerDisplayFields, normalizeServerLinks, normalizeServerText, safeServerUrl } from '../../app/utils/servers'
import { managedFixture, principalId, roleFixture, serverFixture, serverFixtureTime, serverId } from '../fixtures/servers'
afterEach(() => {
  vi.useRealTimers()
  vi.unstubAllGlobals()
})
describe('actual managed-server wire contract', () => {
  it('keeps inherited and scoped list sources distinct and strips arbitrary allow metadata', () => {
    expect(decodeManagedServers({ ...managedFixture(), allowed: true })).not.toHaveProperty('allowed')
    expect(decodeManagedServers(managedFixture(false)).items[0]!.source).toBe('SCOPED_ASSIGNMENT')
    const wrong = managedFixture(false); wrong.items[0]!.source = 'SYSTEM_ROLE'; expect(() => decodeManagedServers(wrong)).toThrow()
    expect(() => decodeManagedServers({ ...managedFixture(), items: [...managedFixture().items, ...managedFixture().items] })).toThrow()
  })
  it('requires exact strong ETag and textual bigint revisions without inventing rules', () => {
    const value = serverFixture('9007199254740993')
    expect(decodeServerDetail(value, new Response('', { headers: { ETag: '"v9007199254740993"' } })).revision).toBe('9007199254740993')
    expect(() => decodeServerDetail(value, new Response('', { headers: { ETag: '"v0"' } }))).toThrow()
    expect(() => decodeServerDetail({ ...value, revision: 1 })).toThrow()
    expect(() => decodeServerDetail({ ...value, intake: 'OPEN' })).toThrow()
    expect(() => decodeServerDetail({ ...value, rulesVersion: '1', rules: null })).toThrow()
  })
  it('normalizes Unicode codepoints and multiline rules consistently without lossy coercion', () => {
    expect(normalizeServerText('😀'.repeat(64), 64, true, false)).toBe('😀'.repeat(64))
    expect(normalizeServerText('  a\r\nb  ', 10000, true, true)).toBe('a\nb')
    expect(normalizeServerText('x'.repeat(10000), 10000, true, true)).toHaveLength(10000)
    for (const value of ['😀'.repeat(65), '\uD800', 'bad\ttext', ' ']) expect(() => normalizeServerText(value, 64, true, false)).toThrow()
    expect(normalizeServerText('\u00A0text\u00A0', 64, true, false)).toBe('\u00A0text\u00A0')
  })
  it('rejects unsafe external links and oversized or noncanonical decoded text', () => {
    for (const url of ['http://example.org', 'javascript:alert(1)', 'https://u:p@example.org', 'https://example.org/a/../b', 'https://example.org/has space', 'https://example.org/\\evil', `https://example.org/${'x'.repeat(2048)}`]) expect(() => safeServerUrl(url)).toThrow()
    expect(() => decodeServerDetail({ ...serverFixture(), name: ' padded ' })).toThrow()
    expect(() => decodeServerDetail({ ...serverFixture(), links: [{ label: 'X', url: 'javascript:alert(1)' }] })).toThrow()
    expect(safeServerUrl('https://example.org/中文')).toBe('https://example.org/%E4%B8%AD%E6%96%87')
    expect(() => safeServerUrl('https://@example.org/docs')).toThrow()
  })
  it('preserves link order and bounds while explicit empty replacement remains valid', () => {
    expect(normalizeServerLinks([{ label: '  Docs  ', url: 'https://example.org/docs' }])).toEqual([{ label: 'Docs', url: 'https://example.org/docs' }])
    expect(normalizeServerLinks([])).toEqual([])
    expect(() => normalizeServerLinks(Array.from({ length: 21 }, () => ({ label: 'Docs', url: 'https://example.org' })))).toThrow()
  })
  it('distinguishes player address inheritance from blank, malformed or ambiguous addresses', () => {
    expect(normalizeConnectionAddress(null)).toBeNull()
    expect(normalizeConnectionAddress(' play.example.net:65535 ')).toBe('play.example.net:65535')
    expect(normalizeConnectionAddress('[2001:db8::1]:25566')).toBe('[2001:db8::1]:25566')
    expect(normalizeConnectionAddress('192.0.2.1')).toBe('192.0.2.1')
    for (const value of ['', ' ', 'https://play.example.net', '[fe80::1%eth0]', '2001:db8::1', '192.0.002.1',
      '127.1', 'play.example.net:0', 'play.example.net:65536', `${'a'.repeat(64)}.net`]) {
      expect(() => normalizeConnectionAddress(value)).toThrow()
    }
  })
  it('preserves ordered display text without accepting duplicate or multi-line labels', () => {
    const fields = [{ label: ' Version ', value: ' 1.21 ' }, { label: 'Notes', value: '<b>literal</b>' }]
    expect(normalizeServerDisplayFields(fields)).toEqual([{ label: 'Version', value: '1.21' }, fields[1]])
    expect(() => normalizeServerDisplayFields([...fields, { label: 'version', value: 'different value' }])).toThrow()
    expect(() => normalizeServerDisplayFields([{ label: 'new\u2028line', value: 'two lines' }])).toThrow()
    expect(() => normalizeServerDisplayFields(Array.from({ length: 7 }, (_, index) => ({ label: `${index}`, value: 'v' })))).toThrow()
  })
  it('does not read another server representation or retain unexpected endpoint fields', async () => {
    const signal = new AbortController().signal
    const data = { serverId, name: 'Managed', summary: null, intake: 'OPEN', links: [], connectionAddress: null, displayFields: [] }
    const envelope = (patch: object) => Response.json({ data: { ...data, ...patch } })
    const fetcher = vi.fn().mockResolvedValueOnce(envelope({ internalHost: 'private.example.net' }))
      .mockResolvedValueOnce(envelope({ serverId: principalId }))
      .mockResolvedValueOnce(envelope({ connectionAddress: 'https://private.example.net' }))
    vi.stubGlobal('fetch', fetcher)
    await expect(fetchServerPresentation(serverId, signal)).resolves.toEqual(data)
    await expect(fetchServerPresentation(serverId, signal)).rejects.toMatchObject({ kind: 'invalid-response' })
    await expect(fetchServerPresentation(serverId, signal)).rejects.toMatchObject({ kind: 'invalid-response' })
  })
  it('requires actual role references and known terminal states', () => {
    expect(decodeServerRole(roleFixture('MEMBERSHIP_REMOVAL')).state).toBe('MEMBERSHIP_REMOVAL')
    expect(() => decodeServerRole({ ...roleFixture(), principalId: 'minecraft-name' })).toThrow()
    expect(() => decodeServerRole(roleFixture('REACTIVATED'))).toThrow()
  })
  it('ordinary edit sends exactly checked server/version, fresh proof and explicit confirmation', async () => {
    const checked = decodeServerDetail(serverFixture('4'))
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json({ headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' })).mockResolvedValueOnce(Response.json(serverFixture('5'), { headers: { ETag: '"v5"' } }))
    vi.stubGlobal('fetch', fetcher)
    await editServer(checked, 'PROFILE', 'Edited', '', '', [])
    expect(fetcher).toHaveBeenCalledTimes(2)
    const [url, init] = fetcher.mock.calls[1]!
    expect(url).toBe(`/api/v1/servers/${checked.serverId}`); expect(init.method).toBe('PUT'); expect(init.headers.get('If-Match')).toBe('"v4"'); expect(init.headers.get('X-CSRF-TOKEN')).toBe('fixture-proof-123456789012345678901234567890')
    expect(JSON.parse(init.body)).toEqual({ name: 'Edited', summary: null, confirmed: true })
  })
  it('never retries a conflicting mutation and rejects malformed role targeting before requests', async () => {
    vi.setSystemTime(serverFixtureTime)
    const checked = decodeServerDetail(serverFixture())
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json({ headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' })).mockResolvedValueOnce(Response.json({ error: { code: 'VERSION_CONFLICT' } }, { status: 412 }))
    vi.stubGlobal('fetch', fetcher)
    await expect(editServer(checked, 'RULES', '', '', 'New rules', [])).rejects.toMatchObject({ code: 'VERSION_CONFLICT' }); expect(fetcher).toHaveBeenCalledTimes(2)
    await expect(changeServerRole(checked, principalId, '2027-01-01T00:00:00+08:00', 'reason', null)).rejects.toThrow(); expect(fetcher).toHaveBeenCalledTimes(2)
  })
})
