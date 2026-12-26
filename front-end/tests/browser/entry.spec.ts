import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
const token = `${id}.${'A'.repeat(43)}`
const invitation = { invitationId: id, kind: 'MEMBER_INVITATION', state: 'ACTIVE', expiresAt: '2099-10-19T00:00:00Z', remaining: 1, alreadyRedeemed: false, alreadyMember: false, grants: [], memberServers: [] }
const unentered = { relationship: 'UNENTERED', principalId: null, administrator: false, revision: null, initialization: { state: 'NOT_APPLICABLE', missing: [] } }
async function identity(page: Page) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: id, username: 'Fixture', businessPermissions: { admin: true } } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
}
test('invitation inspect never auto-redeems and confirmation checks the current account', async ({ page }, testInfo) => {
  await identity(page)
  let redeemed = false
  let submissions = 0
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: redeemed
    ? { relationship: 'MEMBER', principalId: id, administrator: false, revision: '0', initialization: { state: 'PENDING_INITIALIZATION', missing: ['HANDLE', 'QQ'] } }
    : unentered } }))
  await page.route('**/api/v1/invitations/inspect', route => {
    expect(route.request().postDataJSON()).toEqual({ token })
    expect(route.request().headers()['x-csrf-token']).toContain('fixture-proof')
    return route.fulfill({ json: { data: invitation } })
  })
  await page.route('**/api/v1/invitations/redeem', route => {
    submissions++
    expect(route.request().postDataJSON()).toEqual({ token, confirmed: true })
    redeemed = true
    return route.fulfill({ json: { data: { invitationId: id, relationship: 'MEMBER', redeemedAt: '2026-10-12T00:00:00Z', repeated: false, entitlementIds: [], deferredState: null } } })
  })
  await page.goto('/onboarding')
  await expect(page.getByText('尚未入站', { exact: true })).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('brand-invite.png') })
  await expect(page.getByRole('button', { name: '签发邀请', exact: true })).toHaveCount(0)
  await page.getByLabel('邀请凭据', { exact: true }).fill(token)
  await page.getByRole('button', { name: '检查邀请', exact: true }).click()
  await expect(page.getByRole('button', { name: '确认兑换' })).toBeDisabled()
  expect(submissions).toBe(0)
  await expect(page.getByRole('textbox', { name: /QQ/ })).toHaveCount(0)
  await page.getByRole('checkbox', { name: /确认以当前 SSO 账号 Fixture 接受/ }).check()
  await page.getByRole('button', { name: '确认兑换' }).click()
  await expect(page.getByText('平台成员', { exact: true })).toBeVisible()
  await expect(page.getByRole('link', { name: '前往本人资料初始化' })).toHaveAttribute('href', '/me/profile')
  await expect(page.getByRole('heading', { name: '邀请兑换成功' })).toBeFocused()
  await expect(page.getByRole('link', { name: '进入工作台' })).toHaveCount(0)
  await page.screenshot({ path: testInfo.outputPath('brand-redeemed.png') })
  await page.getByText('查看本人兑换回执与附带权益', { exact: true }).click()
  await expect(page.getByLabel('邀请兑换回执引用')).toHaveValue(id)
  expect(submissions).toBe(1)
  await expect(page.getByLabel('邀请凭据', { exact: true })).toHaveCount(0)
  await page.getByRole('button', { name: '检查其他邀请' }).click()
  await expect(page.getByLabel('邀请凭据', { exact: true })).toHaveValue('')
  expect(await page.evaluate(() => `${localStorage.length}:${sessionStorage.length}`)).toBe('0:0')
  await expect(page).toHaveURL(/\/onboarding$/)
})
test('entry dependency failure never means unentered or administrator and retry is explicit', async ({ page }) => {
  await identity(page)
  await page.route('**/api/v1/entry-state', route => route.fulfill({ status: 503, json: { error: { code: 'SSO_STATE_UNAVAILABLE' } } }))
  await page.goto('/onboarding')
  await expect(page.getByText('入站状态尚未确认。', { exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '签发邀请', exact: true })).toHaveCount(0)
  await expect(page.getByText('尚未入站', { exact: true })).toHaveCount(0)
  await page.getByRole('button', { name: '重新检查入站状态' }).click()
  await expect(page.getByText('暂时无法确认入站或邀请状态', { exact: false })).toBeVisible()
})
test('conflict or expired redemption sends one command and requires a new inspection', async ({ page }) => {
  await identity(page)
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: unentered } }))
  await page.route('**/api/v1/invitations/inspect', route => route.fulfill({ json: { data: invitation } }))
  let commands = 0
  await page.route('**/api/v1/invitations/redeem', route => {
    commands++
    return route.fulfill({ status: 410, json: { error: { code: 'INVITATION_EXPIRED' } } })
  })
  await page.goto('/onboarding')
  await page.getByLabel('邀请凭据', { exact: true }).fill(token)
  await page.getByRole('button', { name: '检查邀请', exact: true }).click()
  await page.getByRole('checkbox', { name: /确认以当前 SSO/ }).check()
  await page.getByRole('button', { name: '确认兑换' }).click()
  await expect(page.getByText('邀请已过期', { exact: false })).toBeVisible()
  await expect(page.getByRole('button', { name: '确认兑换' })).toHaveCount(0)
  expect(commands).toBe(1)
})
test('administrator issuance masks the one-time secret and requires explicit revoke confirmation', async ({ page }) => {
  await identity(page)
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: 'MEMBER', principalId: id, administrator: true, revision: '0', initialization: { state: 'READY', missing: [] } } } }))
  const firstId = 'd3254809-8807-48df-b3be-8b849d233bc2'
  const keys: string[] = []
  let writes = 0
  const row = {
    invitationId: id, kind: 'MEMBER_INVITATION', issuerPrincipalId: id, issuerHandle: null, targetPrincipalId: null,
    maxRedemptions: 1, redeemedCount: 0, createdAt: '2026-12-14T10:00:00Z', expiresAt: invitation.expiresAt,
    state: 'ACTIVE', revokedAt: null, revokedByPrincipalId: null, hasAttachments: false, canRevoke: true,
  }
  await page.route(url => url.pathname === '/api/v1/admin/invitations', route => {
    if (route.request().method() === 'GET') return route.fulfill({ json: { data: { items: [row], nextCursor: null } } })
    keys.push(route.request().headers()['idempotency-key']!)
    if (keys.length === 1) return route.fulfill({ status: 503, json: { error: { code: 'OPERATION_UNAVAILABLE' } } })
    const repeated = keys.length === 2
    return route.fulfill({ json: { data: { invitationId: repeated ? firstId : id, expiresAt: invitation.expiresAt, token: repeated ? null : token, repeated } } })
  })
  await page.route(url => url.pathname.endsWith(`/${id}/redemptions`), route => route.fulfill({ json: { data: {
    invitation: writes ? { ...row, state: 'REVOKED', canRevoke: false, revokedAt: row.createdAt, revokedByPrincipalId: id } : row,
    items: [], nextCursor: null,
  } } }))
  await page.route(`**/api/v1/admin/invitations/${id}/revoke`, route => {
    writes++
    return route.fulfill({ status: 204 })
  })

  const issue = page.getByRole('button', { name: '签发邀请', exact: true })
  const reveal = page.getByRole('button', { name: '显示邀请码' })
  const field = page.getByLabel('一次性交付邀请码')
  async function expectNoSecret() {
    await expect(field).toHaveCount(0)
    expect(await page.evaluate(secret => document.body.innerHTML.includes(secret) || location.href.includes(secret), token)).toBe(false)
  }

  await page.goto('/admin/invitations')
  await issue.click()
  await expect(page.getByText(/签发结果未确认/)).toBeVisible()
  await issue.click()
  await expect(page.getByText(/重复响应不再交付邀请码/)).toBeVisible()
  expect(keys).toHaveLength(2)
  expect(Boolean(keys[0]) && keys[0] === keys[1]).toBe(true)
  await expectNoSecret()
  await expect(reveal).toHaveCount(0)
  await page.getByRole('button', { name: '关闭签发结果' }).click()

  await issue.click()
  await expect(page.getByText('邀请码已隐藏')).toBeVisible()
  expect(keys).toHaveLength(3)
  expect(Boolean(keys[2]) && keys[2] !== keys[1]).toBe(true)
  await expect(reveal).toHaveAttribute('aria-expanded', 'false')
  await expectNoSecret()
  await reveal.click()
  await expect(field).toBeVisible()
  expect(await field.evaluate((element, secret) => (element as HTMLTextAreaElement).value === secret, token)).toBe(true)
  await page.getByRole('button', { name: '隐藏邀请码' }).click()
  await expectNoSecret()
  await reveal.click()
  await expect(field).toBeVisible()
  await page.getByRole('button', { name: '查询邀请历史' }).click()
  await page.getByRole('link', { name: '查看邀请详情' }).click()
  await expectNoSecret()
  await expect(reveal).toHaveCount(0)

  const revoke = page.getByRole('button', { name: '撤销邀请', exact: true })
  await expect(revoke).toBeDisabled()
  expect(writes).toBe(0)
  await page.getByRole('checkbox', { name: '确认撤销这条邀请。' }).check()
  await revoke.click()
  await expect(page.getByText(/撤销已确认.*不会撤回/)).toBeVisible()
  await expect(revoke).toHaveCount(0)
  expect(writes).toBe(1)
  await expectNoSecret()
  await page.getByRole('link', { name: '返回邀请列表' }).click()
  await expect(issue).toBeVisible()
  await expect(reveal).toHaveCount(0)
  await expectNoSecret()
})
test('entry forms remain usable at small-screen large text without placing bearer in URL', async ({ page }) => {
  await identity(page)
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: unentered } }))
  await page.setViewportSize({ width: 375, height: 812 })
  await page.goto('/onboarding')
  await expect(page.getByRole('heading', { name: '入站与邀请' })).toBeVisible()
  await page.addStyleTag({ content: ':root { font-size: 24px; }' })
  await page.getByLabel('邀请凭据', { exact: true }).fill(token)
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  await expect(page).toHaveURL(/\/onboarding$/)
})
