import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
const operationId = 'dd254809-8807-48df-b3be-8b849d233bc2'
const token = `${id}.${'A'.repeat(43)}`
const expiresAt = '2026-10-12T00:10:00Z'

test.beforeEach(async ({ page }) => {
  await page.clock.setFixedTime(new Date('2026-10-12T00:05:00Z'))
})
async function identity(page: Page) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: id, username: 'Fixture' } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: 'UNENTERED', principalId: null, administrator: false, revision: null, initialization: { state: 'NOT_APPLICABLE', missing: [] } } } }))
}
test('binding grants nothing and bootstrap waits for host confirmation plus explicit activation', async ({ page }) => {
  await identity(page)
  let state = 'BOUND'
  let activations = 0
  await page.route('**/api/v1/host-claims/bind', route => {
    expect(route.request().postDataJSON()).toEqual({ token, confirmed: true })
    return route.fulfill({ json: { data: { claimId: id, mode: 'BOOTSTRAP', state, expiresAt, recoveryExpiresAt: null } } })
  })
  await page.route(`**/api/v1/host-claims/${id}`, route => route.fulfill({ json: { data: { claimId: id, mode: 'BOOTSTRAP', state, expiresAt, recoveryExpiresAt: null } } }))
  await page.route(`**/api/v1/host-claims/${id}/activate`, route => {
    activations++
    expect(route.request().postDataJSON()).toEqual({ confirmed: true })
    state = 'CLOSED'
    return route.fulfill({ json: { data: { claimId: id, mode: 'BOOTSTRAP', state, expiresAt, recoveryExpiresAt: null } } })
  })
  await page.goto('/setup')
  await page.getByLabel('主机领取凭据', { exact: true }).fill(token)
  await expect(page.getByRole('button', { name: '绑定主机凭据' })).toBeDisabled()
  await page.getByRole('checkbox', { name: /确认绑定当前 SSO 主体/ }).check()
  await page.getByRole('button', { name: '绑定主机凭据' }).click()
  await expect(page.getByText('等待主机确认', { exact: false })).toBeVisible()
  expect(activations).toBe(0)
  await expect(page.getByRole('button', { name: '明确激活主机确认' })).toHaveCount(0)
  state = 'HOST_CONFIRMED'
  await page.getByRole('button', { name: '检查主机确认状态' }).click()
  await expect(page.getByRole('button', { name: '明确激活主机确认' })).toBeDisabled()
  await page.getByRole('checkbox', { name: /确认激活此账号的首位正式管理员/ }).check()
  await page.getByRole('button', { name: '明确激活主机确认' }).click()
  await expect(page.getByText('此领取已关闭', { exact: false })).toBeVisible()
  expect(activations).toBe(1)
  expect(await page.evaluate(() => `${localStorage.length}:${sessionStorage.length}`)).toBe('0:0')
  await expect(page).toHaveURL(/\/setup$/)
})
test('missing password evidence sends one binding command and never automatically resubmits', async ({ page }) => {
  await identity(page)
  let commands = 0
  await page.route('**/api/v1/host-claims/bind', route => { commands++; return route.fulfill({ status: 403, json: { error: { code: 'RECENT_AUTHENTICATION_REQUIRED' } } }) })
  await page.goto('/setup')
  await page.getByLabel('主机领取凭据', { exact: true }).fill(token)
  await page.getByRole('checkbox', { name: /确认绑定当前 SSO 主体/ }).check()
  await page.getByRole('button', { name: '绑定主机凭据' }).click()
  await expect(page.getByText('请先完成本浏览器的 SSO 密码重新认证', { exact: false })).toBeVisible()
  expect(commands).toBe(1)
  await expect(page.getByRole('button', { name: '绑定主机凭据' })).toBeDisabled()
})
test('constrained recovery resumes a pending host operation and closes after one explicit apply', async ({ page }) => {
  await identity(page)
  let closed = false
  const claim = { claimId: id, mode: 'RECOVERY', state: 'ACTIVATED', expiresAt, recoveryExpiresAt: '2026-10-12T01:00:00Z' }
  await page.route(`**/api/v1/host-claims/${id}`, route => route.fulfill({ json: { data: { ...claim, state: closed ? 'CLOSED' : 'ACTIVATED' } } }))
  await page.route(`**/api/v1/recovery/${id}/administrators`, route => route.fulfill({ json: { data: [] } }))
  await page.route(`**/api/v1/recovery/${id}/audit`, route => route.fulfill({ json: { data: [] } }))
  await page.route(`**/api/v1/recovery/${id}/operation`, route => route.fulfill({ json: { data: { id: operationId, claimId: id, action: 'ESTABLISH_SELF', target: null, state: 'HOST_CONFIRMED', reason: 'restore administration' } } }))
  let applied = 0
  await page.route(`**/api/v1/recovery/operations/${operationId}/apply`, route => { applied++; closed = true; return route.fulfill({ json: { data: { ...claim, state: 'CLOSED' } } }) })
  await page.goto('/setup')
  await page.getByLabel('领取引用（不含秘密）').fill(id)
  await page.getByRole('button', { name: '检查主机确认状态' }).click()
  await expect(page.getByRole('button', { name: '执行已确认恢复操作' })).toBeDisabled()
  await page.getByRole('checkbox', { name: /确认执行已由主机核对/ }).check()
  await page.getByRole('button', { name: '执行已确认恢复操作' }).click()
  await expect(page.getByText('此领取已关闭', { exact: false })).toBeVisible()
  await expect(page.getByRole('button', { name: '准备恢复操作' })).toHaveCount(0)
  expect(applied).toBe(1)
})
test('expired recovery exposes no actions on small screens with large text', async ({ page }) => {
  await identity(page)
  await page.route(`**/api/v1/host-claims/${id}`, route => route.fulfill({ json: { data: { claimId: id, mode: 'RECOVERY', state: 'EXPIRED', expiresAt: '2020-01-01T00:00:00Z', recoveryExpiresAt: '2020-01-01T01:00:00Z' } } }))
  await page.setViewportSize({ width: 375, height: 812 })
  await page.goto('/setup')
  await page.addStyleTag({ content: ':root { font-size: 24px; }' })
  await page.getByLabel('领取引用（不含秘密）').fill(id)
  await page.getByRole('button', { name: '检查主机确认状态' }).click()
  await expect(page.getByText('模式：受限恢复 · 已过期')).toBeVisible()
  await expect(page.getByRole('button', { name: '准备恢复操作' })).toHaveCount(0)
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})
