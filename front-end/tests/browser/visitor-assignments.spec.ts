import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { impactReading, inspectImpact } from '../fixtures/operation-impact'
const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
const scope = 'dd254809-8807-48df-b3be-8b849d233bc2'
const keys: Record<string, string> = { 'server.content.read': 'SERVER', 'project.content.read': 'PROJECT', 'work.read': 'WORK', 'announcement.read': 'ANNOUNCEMENT', 'poll.read': 'POLL', 'poll.vote': 'POLL', 'server.access.qualify': 'SERVER' }
async function identity(page: Page, available: boolean) {
  await page.route(`**/api/v1/admin/visitor-assignments/${id}/revoke-impact`, route => route.fulfill({ json: impactReading('VISITOR_REVOKE', scope, id, ['1', '0', '0'], [{ code: 'REVOKE_EXACT_VISITOR_ASSIGNMENT', kind: 'CHANGE' }, { code: 'OTHER_VISITOR_SUPPORT', kind: 'PRESERVED', count: 0 }]) }))
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: id, username: 'Fixture' } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: 'MEMBER', principalId: id, administrator: true, revision: '0', initialization: { state: 'READY', missing: [] } } } }))
  await page.route('**/api/v1/visitor-capabilities', route => route.fulfill({ json: { data: Object.entries(keys).map(([key, scopeType]) => ({ key, scopeType, ownerAvailable: available && scopeType === 'SERVER' })) } }))
  await page.route(`**/api/v1/admin/visitor-assignments/targets/${id}`, route => route.fulfill({ json: { data: { principalId: id, issuer: 'https://auth.example', subject: id, revision: '9007199254740993', assignments: [] } } }))
}
async function inspect(page: Page) { await page.getByLabel('访客授权目标的 LAS LOG 主体引用').fill(id); await page.getByRole('button', { name: '检查访客授权目标' }).click(); await expect(page.getByText('已验证目标：', { exact: false })).toBeVisible() }
test('absent resource domains are disclosed and no arbitrary UUID grant can be submitted', async ({ page }) => {
  await identity(page, false)
  await page.goto('/admin/visitor-access'); await inspect(page)
  await expect(page.getByText('当前资源领域尚未接入', { exact: false })).toBeVisible()
  await expect(page.getByRole('button', { name: '明确提交访客授权' })).toBeDisabled()
  await expect(page.getByRole('option', { name: 'server.content.read · SERVER' })).toBeDisabled()
})
test('checked scoped grant sends one explicit current-revision command and no membership claim', async ({ page }) => {
  await identity(page, true); let commands = 0
  await page.route('**/api/v1/admin/visitor-assignments', route => {
    commands++; expect(route.request().postDataJSON()).toEqual({ principalId: id, capability: 'server.content.read', scopeId: scope, expiresAt: null, reason: '范围授权', confirmed: true, expectedRevision: '9007199254740993' })
    return route.fulfill({ json: { data: { id, capability: 'server.content.read', scopeType: 'SERVER', scopeId: scope, state: 'ACTIVE', expiresAt: null, revision: '0', ownerAvailable: true } } })
  })
  await page.goto('/admin/visitor-access'); await inspect(page)
  const grant = page.getByRole('region', { name: '资源范围访客授权' })
  await grant.getByLabel('访客能力', { exact: true }).selectOption('server.content.read')
  await grant.getByLabel('所属资源引用', { exact: true }).fill(scope)
  await grant.getByLabel('访客授权原因').fill('范围授权')
  expect(commands).toBe(0); await expect(page.getByRole('button', { name: '明确提交访客授权' })).toBeDisabled()
  await page.getByRole('checkbox', { name: /确认对上述主体、资源与动作/ }).check(); await page.getByRole('button', { name: '明确提交访客授权' }).click()
  await expect(page.getByText('访客授权变更已提交', { exact: false })).toBeVisible(); expect(commands).toBe(1)
})
test('scoped grant conflict clears checked facts and never automatically retries', async ({ page }) => {
  await identity(page, true); let commands = 0
  await page.route('**/api/v1/admin/visitor-assignments', route => { commands++; return route.fulfill({ status: 412, json: { error: { code: 'VERSION_CONFLICT' } } }) })
  await page.goto('/admin/visitor-access'); await inspect(page)
  const grant = page.getByRole('region', { name: '资源范围访客授权' })
  await grant.getByLabel('访客能力', { exact: true }).selectOption('server.content.read')
  await grant.getByLabel('所属资源引用', { exact: true }).fill(scope)
  await grant.getByLabel('访客授权原因').fill('范围')
  await grant.getByRole('checkbox', { name: /确认对上述主体、资源与动作/ }).check()
  await grant.getByRole('button', { name: '明确提交访客授权' }).click()
  await expect(page.getByText('目标、平台版本、有效期或授权状态已变化', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确提交访客授权' })).toHaveCount(0); expect(commands).toBe(1)
})
test('own grant metadata shows exact scopes without granting resources and wraps mobile large text', async ({ page }) => {
  await identity(page, false)
  await page.route('**/api/v1/me/visitor-assignments', route => route.fulfill({ json: { data: [{ id, capability: 'server.content.read', scopeType: 'SERVER', scopeId: scope, state: 'ACTIVE', expiresAt: null, revision: '0', ownerAvailable: false }] } }))
  await page.setViewportSize({ width: 375, height: 812 }); await page.goto('/me/access'); await page.addStyleTag({ content: ':root { font-size: 24px; }' }); await page.getByRole('button', { name: '检查我的访客授权' }).click()
  await expect(page.getByText('所属领域不可用', { exact: false })).toBeVisible(); await expect(page.getByText('授权记录不等于内容准入', { exact: false })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})
test('visitor qualification revocation reports cumulative pending cascades and checks execution without repeating revoke', async ({ page }) => {
  await identity(page, true); let commands = 0; let reads = 0
  const assignment = { id, capability: 'server.access.qualify', scopeType: 'SERVER', scopeId: scope, state: 'ACTIVE', expiresAt: null, revision: '0', ownerAvailable: true }
  await page.route(`**/api/v1/admin/visitor-assignments/targets/${id}`, route => route.fulfill({ json: { data: { principalId: id, issuer: 'https://auth.example', subject: id, revision: '1', assignments: [assignment] } } }))
  await page.route(`**/api/v1/admin/visitor-assignments/${id}/revoke`, route => { commands++; return route.fulfill({ status: 202, headers: { 'X-Game-Execution': 'ENFORCEMENT_PENDING' }, json: { data: { ...assignment, state: 'REVOKED', revision: '1' } } }) })
  await page.route(`**/api/v1/admin/visitor-assignments/${id}/execution`, route => { reads++; return route.fulfill({ json: { data: { state: 'APPLIED', pendingCommands: '0', appliedCommands: '2' } } }) })
  await page.goto('/admin/visitor-access'); await inspect(page); await page.getByLabel('访客授权动作').selectOption('REVOKE'); await page.getByLabel('当前授权记录').selectOption(id); await page.getByLabel('访客授权原因').fill('end qualification'); await inspectImpact(page); await page.getByRole('checkbox', { name: /确认对上述主体、资源与动作/ }).check(); await page.getByRole('button', { name: '明确提交访客授权' }).click()
  await expect(page.getByText('游戏执行待确认', { exact: false })).toBeVisible(); expect(reads).toBe(0); await page.getByRole('button', { name: '读取此范围的游戏执行状态' }).click(); await expect(page.getByText('此范围已记录的游戏执行指令均有回执', { exact: false })).toBeVisible(); expect(commands).toBe(1); expect(reads).toBe(1)
})
