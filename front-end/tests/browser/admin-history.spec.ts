import { expect, test } from '@playwright/test'
import { impactReading, inspectImpact } from '../fixtures/operation-impact'
import type { Page } from '@playwright/test'

const caller = 'aa254809-8807-48df-b3be-8b849d233bc6'
const recipient = 'aa254809-8807-48df-b3be-8b849d233bc7'
const id = 'aa254809-8807-48df-b3be-8b849d233bc8'
const scope = 'aa254809-8807-48df-b3be-8b849d233bc9'
const second = 'aa254809-8807-48df-b3be-8b849d233bd0'
const subject = 'aa254809-8807-48df-b3be-8b849d233bd9'
const token = `${id}.${'A'.repeat(43)}`
const createdAt = '2026-12-14T10:00:00Z'
const expiresAt = '2027-01-15T10:00:00Z'
const proof = 'b'.repeat(64)

async function administrator(page: Page, allowed = true) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: caller, username: 'Fixture' } } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { principalId: caller, relationship: 'MEMBER', administrator: allowed, revision: '12', initialization: { state: 'READY', missing: [] } } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: proof } }))
  await page.route('**/api/v1/me/foreground-visit', route => route.fulfill({ status: 204 }))
  await page.route('**/api/v1/overview/**', route => route.fulfill({ status: 503 }))
}

test('issuance masks the code and copies wording without persisting it', async ({ page, context }, testInfo) => {
  await administrator(page)
  await context.grantPermissions(['clipboard-read', 'clipboard-write'])
  let issued = 0
  await page.route(url => url.pathname === '/api/v1/admin/invitations', route => {
    if (route.request().method() === 'GET') return route.fulfill({ json: { data: { items: [], nextCursor: null } } })
    issued++
    expect(route.request().headers()['x-csrf-token']).toBe(proof)
    expect(route.request().postDataJSON()).toEqual({ kind: 'BASIC_VISITOR', maxRedemptions: 1, lifetimeDays: 7 })
    return route.fulfill({ json: { data: { invitationId: id, expiresAt, token, repeated: false } } })
  })
  await page.goto('/admin/invitations')
  await page.getByLabel('邀请身份').selectOption('BASIC_VISITOR')
  await page.getByRole('button', { name: '签发邀请', exact: true }).click()
  await expect(page.getByText('邀请码已隐藏')).toBeVisible()
  await expect(page.getByLabel('一次性交付邀请码')).toHaveCount(0)
  await page.getByRole('button', { name: '复制邀请文案' }).click()
  await expect(page.getByText('已复制邀请文案。')).toBeVisible()
  const copied = await page.evaluate(() => navigator.clipboard.readText())
  const lines = copied.split(/\r?\n/)
  expect(lines).toContain(`入站地址：${new URL(page.url()).origin}/onboarding`)
  expect(lines).toContain(`邀请码：${token}`)
  expect(page.url()).not.toContain(token)
  expect(await page.evaluate(() => `${localStorage.length}:${sessionStorage.length}`)).toBe('0:0')
  await page.screenshot({ path: testInfo.outputPath('invitation-issue-masked.png'), fullPage: true })
  await page.getByRole('button', { name: '关闭签发结果' }).click()
  await expect(page.getByRole('button', { name: '显示邀请码' })).toHaveCount(0)
  expect(issued).toBe(1)
})

test('invitation detail distinguishes pending and established rights and confirms revoke once', async ({ page }, testInfo) => {
  await administrator(page)
  await page.setViewportSize({ width: 375, height: 812 })
  let writes = 0
  const row = {
    invitationId: id, kind: 'SCOPED_VISITOR', issuerPrincipalId: caller, issuerHandle: 'organizer', targetPrincipalId: null,
    maxRedemptions: 3, redeemedCount: 1, createdAt, expiresAt, state: 'ACTIVE', revokedAt: null, revokedByPrincipalId: null,
    hasAttachments: true, canRevoke: true,
  }
  await page.route(url => url.pathname === '/api/v1/admin/invitations', route => {
    expect(route.request().method()).toBe('GET')
    expect(route.request().url()).not.toContain(token)
    return route.fulfill({ json: { data: { items: [{ ...row, token, code: token }], nextCursor: null } } })
  })
  await page.route(`**/api/v1/admin/invitations/${id}`, route => route.fulfill({ json: { data: { invitationId: id,
    kind: 'SCOPED_VISITOR', state: writes ? 'REVOKED' : 'ACTIVE', expiresAt, remaining: 2, alreadyMember: false, alreadyRedeemed: false,
    grants: [{ capability: 'poll.read', scopeType: 'POLL', scopeId: scope, expiresAt: null }], memberServers: [],
  } } }))
  await page.route(url => url.pathname.endsWith(`/${id}/redemptions`), route => route.fulfill({ json: { data: {
    invitation: writes ? { ...row, state: 'REVOKED', canRevoke: false, revokedAt: createdAt, revokedByPrincipalId: caller } : row,
    items: [{ recipientPrincipalId: recipient, recipientHandle: 'new-visitor', redeemedAt: createdAt, relationship: 'VISITOR',
      activationState: writes ? 'CLOSED' : 'PENDING', activationReason: writes ? 'REVOKED' : 'NOT_READY', activateBefore: expiresAt, completedAt: writes ? createdAt : null }], nextCursor: null,
  } } }))
  await page.route(`**/api/v1/admin/invitations/${id}/revoke`, route => {
    expect(route.request().headers()['x-csrf-token']).toBe(proof)
    expect(route.request().postData()).toBeNull()
    writes++
    return route.fulfill({ status: 204 })
  })
  await page.goto('/admin/invitations')
  await page.getByRole('button', { name: '快速查看' }).click()
  await expect(page.getByRole('dialog', { name: '快速查看邀请' })).toBeVisible()
  await page.getByRole('link', { name: '打开完整详情' }).click()
  await expect(page.getByText(/附带权益：待激活/)).toBeVisible()
  await expect(page.getByRole('link', { name: '@new-visitor' })).toHaveAttribute('href', `/admin/members/${recipient}`)
  await expect(page.getByText(token)).toHaveCount(0)
  await expect(page.getByRole('button', { name: '撤销邀请', exact: true })).toBeDisabled()
  await page.screenshot({ path: testInfo.outputPath('invitation-detail-mobile.png'), fullPage: true })
  await page.getByRole('checkbox', { name: '确认撤销这条邀请。' }).check()
  await page.getByRole('button', { name: '撤销邀请', exact: true }).click()
  await expect(page.getByText(/已建立的关系和已经激活的独立权益不会撤回/)).toBeVisible()
  await expect(page.getByText(/附带权益：已关闭/)).toBeVisible()
  expect(writes).toBe(1)
})

test('visitor history selects an exact row and requires proof without hiding overlap', async ({ page }, testInfo) => {
  await administrator(page)
  const history = { assignmentId: id, principalId: recipient, handle: 'new-visitor', capability: 'poll.read', scopeType: 'POLL', scopeId: scope,
    state: 'ACTIVE', expiresAt, createdAt, endedAt: null, invitationId: null, otherActiveSources: 1 }
  const checked = { id, capability: history.capability, scopeType: history.scopeType, scopeId: scope, state: 'ACTIVE', expiresAt, revision: '2', ownerAvailable: true }
  await page.route(url => url.pathname === '/api/v1/admin/visitor-assignments', route => {
    const params = new URL(route.request().url()).searchParams
    expect(params.get('principalId')).toBe(recipient)
    expect(params.get('scopeId')).toBe(scope)
    return route.fulfill({ json: { data: { items: [history], nextCursor: null } } })
  })
  await page.route(`**/api/v1/admin/visitor-assignments/targets/${recipient}`, route => route.fulfill({ json: { data: {
    principalId: recipient, issuer: 'https://fixture.invalid', subject, revision: '12', assignments: [checked, { ...checked, id: second }],
  } } }))
  await page.route('**/api/v1/visitor-capabilities', route => route.fulfill({ json: { data: Object.entries({
    'server.content.read': 'SERVER', 'project.content.read': 'PROJECT', 'work.read': 'WORK', 'announcement.read': 'ANNOUNCEMENT', 'poll.read': 'POLL', 'poll.vote': 'POLL', 'server.access.qualify': 'SERVER',
  }).map(([key, scopeType]) => ({ key, scopeType, ownerAvailable: true })) } }))
  await page.route(`**/api/v1/admin/visitor-assignments/${id}/revoke-impact`, route => route.fulfill({ json: impactReading('VISITOR_REVOKE', scope, id, ['12', '2', '0'], [{ code: 'REVOKE_EXACT_VISITOR_ASSIGNMENT', kind: 'CHANGE' }, { code: 'OTHER_VISITOR_SUPPORT', kind: 'PRESERVED', count: 1 }]) }))
  let writes = 0
  await page.route(`**/api/v1/admin/visitor-assignments/${id}/revoke`, route => {
    writes++
    expect(route.request().headers()['x-csrf-token']).toBe(proof)
    expect(route.request().postDataJSON()).toEqual({ reason: '精确撤销', confirmed: true, expectedRevision: '12' })
    return route.fulfill({ status: 403, json: { error: { code: 'RECENT_AUTHENTICATION_REQUIRED' } } })
  })
  await page.goto(`/admin/visitor-access?principalId=${recipient}&scopeType=POLL&scopeId=${scope}`)
  await page.getByRole('button', { name: '检查此记录并管理' }).click()
  await page.getByRole('button', { name: '检查访客授权目标' }).click()
  await expect(page.getByText(subject)).toHaveCount(0)
  await expect(page.getByLabel('当前授权记录')).toHaveValue(id)
  await expect(page.getByRole('button', { name: '明确提交访客授权' })).toBeDisabled()
  await page.getByLabel('访客授权原因').fill('精确撤销')
  await inspectImpact(page)
  await expect(page.getByRole('region', { name: '本次操作影响' }).getByText('同能力、同资源仍有效的其他访客授权：1 项')).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('visitor-assignment-overlap.png'), fullPage: true })
  await page.getByRole('checkbox', { name: /确认对上述主体/ }).check()
  await page.getByRole('button', { name: '明确提交访客授权' }).click()
  await expect(page.getByText(/请完成当前浏览器的密码重新认证/)).toBeVisible()
  expect(writes).toBe(1)
})

test('a non-administrator cannot trigger list, detail or issuance calls', async ({ page }) => {
  await administrator(page, false)
  let requests = 0
  await page.route('**/api/v1/admin/invitations**', route => { requests++; return route.abort() })
  await page.goto(`/admin/invitations?invitation=${id}`)
  await expect(page.getByText(/需要.*管理员|没有.*管理员|管理员权限/)).toBeVisible()
  await expect(page.getByRole('button', { name: '签发邀请', exact: true })).toHaveCount(0)
  expect(requests).toBe(0)
})
