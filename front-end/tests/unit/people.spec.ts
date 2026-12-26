import { afterEach, describe, expect, it, vi } from 'vitest'
import { decodeKnownPrincipal, decodeScopedPerson, fetchEntitlementPrincipals, personName } from '../../app/utils/known-principals'
import { fetchProfilePresentation } from '../../app/utils/people'
import { fetchProjectInvitationTargets } from '../../app/utils/project-invitations'
import { fetchProjectAdministratorTargets } from '../../app/utils/project-roles'

const principalId = 'aa254809-8807-48df-b3be-8b849d233bc7'
const project = 'aa254809-8807-48df-b3be-8b849d233bc8'
const server = 'aa254809-8807-48df-b3be-8b849d233bc9'
const person = { principalId, handle: 'example-user', displayName: null, hasAvatar: false, kind: 'MEMBER' }

afterEach(() => vi.unstubAllGlobals())

describe('scoped people', () => {
  it('uses separate purpose-bound endpoints without a follow-up profile read and preserves the stable subject', async () => {
    const fetch = vi.fn(async () => Response.json({ data: { items: [{ ...person, qq: '123456789' }], nextCursor: null } }))
    vi.stubGlobal('fetch', fetch)
    for (const [load, id, path] of [
      [fetchProjectInvitationTargets, project, `/api/v1/projects/${project}/member-targets`],
      [fetchProjectAdministratorTargets, project, `/api/v1/projects/${project}/administrator-assignment-targets`],
      [fetchEntitlementPrincipals, server, `/api/v1/servers/${server}/entitlements/targets`],
    ] as const) {
      const result = await load(id, null, '@example_user')
      expect(result.items[0]).toEqual(person)
      expect(personName(result.items[0]!)).toBe('@example-user')
      expect(fetch).toHaveBeenLastCalledWith(`${path}?limit=20&q=%40example_user`, expect.anything())
    }
    expect(fetch).toHaveBeenCalledTimes(3)
  })

  it('does not guess identity for a deleted user, a missing summary, or a mismatched holder', () => {
    expect(personName(decodeKnownPrincipal({ ...person, kind: 'DELETED_USER', handle: null }))).toBe('已删除用户')
    expect(personName(decodeScopedPerson(null, principalId))).toBe('人员资料不可用')
    expect(() => decodeScopedPerson(person, server)).toThrow()
  })

  it('rejects a visitor profile that tries to disclose QQ or a response for another handle', async () => {
    const row = { ...person, relationship: 'VISITOR', administrator: false, bio: null }
    const fetch = vi.fn().mockResolvedValueOnce(Response.json({ data: { ...row, qq: '123456789' } })).mockResolvedValueOnce(Response.json({ data: { ...row, handle: 'other-user' } })).mockResolvedValueOnce(Response.json({ data: row }))
    vi.stubGlobal('fetch', fetch)
    await expect(fetchProfilePresentation('@example-user')).rejects.toMatchObject({ kind: 'invalid-response' })
    await expect(fetchProfilePresentation('@example-user')).rejects.toMatchObject({ kind: 'invalid-response' })
    await expect(fetchProfilePresentation('@Example-User')).resolves.toMatchObject({ principalId, relationship: 'VISITOR', handle: 'example-user' })
  })
})
