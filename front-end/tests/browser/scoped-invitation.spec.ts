import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
const resource = 'dd254809-8807-48df-b3be-8b849d233bc2'
const token = `${id}.${'A'.repeat(43)}`
const scopes: Record<string, string> = { 'server.content.read': 'SERVER', 'project.content.read': 'PROJECT', 'work.read': 'WORK', 'announcement.read': 'ANNOUNCEMENT', 'poll.read': 'POLL', 'poll.vote': 'POLL', 'server.access.qualify': 'SERVER' }
async function identity(page: Page, admin: boolean) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: id, username: 'Fixture' } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: admin ? { relationship: 'MEMBER', principalId: id, administrator: true, revision: '0', initialization: { state: 'READY', missing: [] } } : { relationship: 'UNENTERED', principalId: null, administrator: false, revision: null, initialization: { state: 'NOT_APPLICABLE', missing: [] } } } }))
}
async function chooseScoped(page: Page) {
  await page.getByLabel('邀请身份').selectOption('BASIC_VISITOR')
  await page.getByRole('checkbox', { name: '附带指定资源的访客授权' }).check()
}

test('scoped invitation displays all immutable grant metadata and never redeems on inspection', async ({ page }) => {
  await identity(page, false); let commands = 0
  await page.route('**/api/v1/invitations/inspect', route => route.fulfill({ json: { data: { invitationId: id, kind: 'SCOPED_VISITOR', state: 'ACTIVE', expiresAt: '2026-12-31T00:00:00Z', remaining: 2, alreadyRedeemed: false, alreadyMember: false, grants: [{ capability: 'poll.read', scopeType: 'POLL', scopeId: resource, expiresAt: '2027-01-31T00:00:00Z' }], memberServers: [] } } }))
  await page.route('**/api/v1/invitations/redeem', route => { commands++; expect(route.request().postDataJSON()).toEqual({ token, confirmed: true }); return route.fulfill({ json: { data: { invitationId: id, relationship: 'VISITOR', redeemedAt: '2026-10-13T00:00:00Z', repeated: false, entitlementIds: [], deferredState: 'PENDING' } } }) })
  await page.goto('/onboarding'); await page.getByLabel('邀请凭据', { exact: true }).fill(token); await page.getByRole('button', { name: '检查邀请', exact: true }).click()
  await expect(page.getByText('附带资源授权的访客链接', { exact: false })).toBeVisible(); await expect(page.getByText(`POLL / ${resource}`, { exact: false })).toBeVisible(); await expect(page.getByText('2027-01-31T00:00:00Z', { exact: false })).toBeVisible()
  expect(commands).toBe(0); await expect(page.getByRole('button', { name: '确认兑换' })).toBeDisabled()
  await page.getByRole('checkbox', { name: /确认以当前 SSO 账号 Fixture 接受/ }).check(); await page.getByRole('button', { name: '确认兑换' }).click()
  await expect(page.getByText(/附带权益待激活，请单独读取本人兑换回执/)).toBeVisible(); expect(commands).toBe(1); await expect(page.getByLabel('邀请凭据', { exact: true })).toHaveValue('')
})
test('scoped issuer confirms snapshot once and raw bearer is not replayed or stored', async ({ page }) => {
  await identity(page, true); await page.route('**/api/v1/visitor-capabilities', route => route.fulfill({ json: { data: Object.entries(scopes).map(([key, scopeType]) => ({ key, scopeType, ownerAvailable: scopeType === 'POLL' })) } }))
  let commands = 0; const keys: string[] = []
  await page.route('**/api/v1/admin/invitations', route => {
    commands++; keys.push(route.request().headers()['idempotency-key']!); expect(route.request().postDataJSON()).toEqual({ kind: 'SCOPED_VISITOR', maxRedemptions: 1, lifetimeDays: 7, grants: [{ capability: 'poll.read', scopeId: resource, expiresAt: null }], confirmed: true })
    return route.fulfill({ json: { data: { invitationId: id, expiresAt: '2026-12-31T00:00:00Z', token: commands === 1 ? token : null, repeated: commands !== 1 } } })
  })
  await page.goto('/admin/invitations'); await chooseScoped(page); await page.getByRole('button', { name: '检查邀请可用能力' }).click(); await page.getByLabel('快照能力 1').selectOption('poll.read'); await page.getByLabel('快照资源引用 1').fill(resource)
  await expect(page.getByRole('button', { name: '明确签发授权访客邀请' })).toBeDisabled(); expect(commands).toBe(0)
  await page.getByRole('checkbox', { name: /确认保存上述不可变授权快照/ }).check(); await page.getByRole('button', { name: '明确签发授权访客邀请' }).click()
  await expect(page.getByLabel('一次性交付邀请码')).toHaveCount(0)
  await page.getByRole('button', { name: '显示邀请码' }).click()
  await expect(page.getByLabel('一次性交付邀请码')).toHaveValue(token)
  await page.getByRole('checkbox', { name: /确认保存上述不可变授权快照/ }).check(); await page.getByRole('button', { name: '明确签发授权访客邀请' }).click()
  await expect(page.getByText('原请求已签发；重复响应不再交付邀请码。', { exact: false })).toBeVisible()
  await expect(page.getByRole('button', { name: '显示邀请码' })).toHaveCount(0)
  expect(keys[0]).toBe(keys[1]); expect(await page.evaluate(() => `${localStorage.length}:${sessionStorage.length}`)).toBe('0:0')
})
test('absent resource owners disable scoped invitation signing at mobile large text', async ({ page }) => {
  await identity(page, true); await page.route('**/api/v1/visitor-capabilities', route => route.fulfill({ json: { data: Object.entries(scopes).map(([key, scopeType]) => ({ key, scopeType, ownerAvailable: false })) } }))
  await page.setViewportSize({ width: 375, height: 812 }); await page.goto('/admin/invitations'); await chooseScoped(page); await page.addStyleTag({ content: ':root { font-size: 24px; }' }); await page.getByRole('button', { name: '检查邀请可用能力' }).click()
  await expect(page.getByText('当前资源领域尚未接入，不能签发附带资源授权的链接。')).toBeVisible(); await expect(page.getByRole('button', { name: '明确签发授权访客邀请' })).toBeDisabled()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})
test('scoped issuance password refusal sends one command and requires a new explicit confirmation', async ({ page }) => {
  await identity(page, true); await page.route('**/api/v1/visitor-capabilities', route => route.fulfill({ json: { data: Object.entries(scopes).map(([key, scopeType]) => ({ key, scopeType, ownerAvailable: scopeType === 'POLL' })) } }))
  let commands = 0; await page.route('**/api/v1/admin/invitations', route => { commands++; return route.fulfill({ status: 403, json: { error: { code: 'RECENT_AUTHENTICATION_REQUIRED' } } }) })
  await page.goto('/admin/invitations'); await chooseScoped(page); await page.getByRole('button', { name: '检查邀请可用能力' }).click(); await page.getByLabel('快照能力 1').selectOption('poll.read'); await page.getByLabel('快照资源引用 1').fill(resource); await page.getByRole('checkbox', { name: /确认保存上述不可变授权快照/ }).check(); await page.getByRole('button', { name: '明确签发授权访客邀请' }).click()
  await expect(page.getByText('请完成本浏览器的密码重新认证', { exact: false })).toBeVisible(); expect(commands).toBe(1); await expect(page.getByRole('button', { name: '明确签发授权访客邀请' })).toBeDisabled()
})
