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
  await expect(page.getByRole('heading', { name: '基础邀请管理' })).toHaveCount(0)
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
  await expect(page.getByRole('heading', { name: '基础邀请管理' })).toHaveCount(0)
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
test('administrator issuance shows raw secret once and revoke retains explicit confirmation', async ({ page }) => {
  await identity(page)
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: 'MEMBER', principalId: id, administrator: true, revision: '0', initialization: { state: 'READY', missing: [] } } } }))
  let issued = 0
  const keys: string[] = []
  await page.route('**/api/v1/admin/invitations', route => {
    keys.push(route.request().headers()['idempotency-key']!)
    issued++
    return route.fulfill({ json: { data: { invitationId: id, expiresAt: invitation.expiresAt, token: issued === 1 ? token : null, repeated: issued !== 1 } } })
  })
  let revoked = false
  await page.route(`**/api/v1/admin/invitations/${id}`, route => route.fulfill({ json: { data: { ...invitation, state: revoked ? 'REVOKED' : 'ACTIVE' } } }))
  await page.route(`**/api/v1/admin/invitations/${id}/revoke`, route => {
    revoked = true
    return route.fulfill({ status: 204 })
  })
  await page.goto('/admin/invitations')
  await page.getByRole('button', { name: '签发邀请', exact: true }).click()
  await expect(page.getByLabel('一次性交付凭据')).toHaveValue(token)
  await page.getByRole('button', { name: '签发邀请', exact: true }).click()
  await expect(page.getByLabel('一次性交付凭据')).toHaveCount(0)
  expect(keys[0]).toBe(keys[1])
  await page.getByRole('button', { name: '查询邀请', exact: true }).click()
  await expect(page.getByRole('button', { name: '撤销邀请', exact: true })).toBeDisabled()
  await page.getByRole('checkbox', { name: /确认阻止后续兑换/ }).check()
  await page.getByRole('button', { name: '撤销邀请', exact: true }).click()
  await expect(page.getByText('状态：REVOKED', { exact: false })).toBeVisible()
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
