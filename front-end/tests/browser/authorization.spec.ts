import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { candidateFixture, catalogFixture, id } from '../fixtures/authorization'
async function identity(page: Page, administrator = false) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: id, username: 'Fixture' } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: 'MEMBER', principalId: id, administrator, revision: '0', initialization: { state: 'READY', missing: [] } } } }))
  await page.route('**/api/v1/authorization/capabilities', route => route.fulfill({ json: { data: catalogFixture() } }))
}
test('catalog and own explanation are explicit read queries and candidate never executes a business command', async ({ page }) => {
  await identity(page); let inspections = 0; let commands = 0
  await page.route('**/api/v1/me/authorization/explain', route => { inspections++; expect(route.request().postDataJSON()).toEqual({ capability: 'profile.self.read', resourceType: 'SELF', resourceId: null }); return route.fulfill({ json: { data: candidateFixture() } }) })
  await page.route('**/api/v1/admin/invitations', route => { commands++; return route.abort() })
  await page.goto('/me/access'); expect(inspections).toBe(0); await page.getByRole('button', { name: '检查共享能力目录' }).click(); expect(inspections).toBe(0)
  await page.getByRole('button', { name: '检查我的权限解释' }).click(); await expect(page.getByText('当前候选权限存在', { exact: true })).toBeVisible(); await expect(page.getByText('9007199254740993', { exact: false })).toBeVisible()
  expect(inspections).toBe(1); expect(commands).toBe(0)
  await page.getByLabel('要解释的能力').selectOption('profile.self.update'); await expect(page.getByText('当前候选权限存在', { exact: true })).toHaveCount(0)
})
test('managed permission explanation uses only the selected immutable target and clears on leaving', async ({ page }) => {
  await identity(page, true); let inspections = 0
  const target = 'dd254809-8807-48df-b3be-8b849d233bc2'
  await page.route(`**/api/v1/admin/people/${target}`, route => route.fulfill({ json: { data: { person: { principalId: target, handle: 'landmark', displayName: 'Landmark', relationship: 'MEMBER', administrator: false, hasAvatar: false, suspended: false, initializationState: 'READY' }, platformAppointment: false } } }))
  await page.route('**/api/v1/admin/visitor-assignments?*', route => route.fulfill({ json: { data: { items: [], nextCursor: null } } }))
  await page.route('**/api/v1/admin/authorization/explain', route => { inspections++; expect(route.request().postDataJSON()).toEqual({ capability: 'profile.self.read', resourceType: 'SELF', resourceId: null, principalId: target }); return route.fulfill({ json: { data: { ...candidateFixture(), scopeId: target } } }) })
  await page.goto(`/admin/members/${target}?tab=permissions`)
  await page.getByRole('button', { name: '权限诊断' }).click()
  await page.getByRole('button', { name: '检查共享能力目录' }).click()
  await expect(page.getByText(/解释对象：Landmark/)).toBeVisible()
  expect(inspections).toBe(0)
  await page.getByRole('button', { name: '明确查询目标权限解释' }).click()
  await expect(page.getByText('当前候选权限存在', { exact: true })).toBeVisible()
  await page.getByRole('link', { name: '基本信息' }).click()
  await expect(page.getByText('当前候选权限存在', { exact: true })).toHaveCount(0)
  expect(inspections).toBe(1)
})
test('dependency failure or an explanation from a different catalog cannot appear as confirmed permission or retry', async ({ page }) => {
  await identity(page); let inspections = 0
  await page.route('**/api/v1/me/authorization/explain', route => { inspections++; return inspections === 1 ? route.fulfill({ status: 503, json: { error: { code: 'AUTHORIZATION_STATE_UNAVAILABLE' } } }) : route.fulfill({ json: { data: { ...candidateFixture(), catalogRevision: 'b'.repeat(64) } } }) })
  await page.goto('/me/access'); await page.getByRole('button', { name: '检查共享能力目录' }).click(); await page.getByRole('button', { name: '检查我的权限解释' }).click(); await expect(page.getByText('本次权限解释尚未确认', { exact: false })).toBeVisible(); expect(inspections).toBe(1)
  await page.getByRole('button', { name: '检查我的权限解释' }).click(); await expect(page.getByText('本次权限解释尚未确认', { exact: false })).toBeVisible(); await expect(page.getByText('当前候选权限存在', { exact: true })).toHaveCount(0); expect(inspections).toBe(2)
})
test('planned domain is unavailable and catalog remains keyboard-readable on mobile large text', async ({ page }) => {
  await identity(page); await page.route('**/api/v1/me/authorization/explain', route => route.fulfill({ json: { data: { ...candidateFixture(), capability: 'platform.content.read', evaluatedPath: 'MEMBERSHIP_PENDING', decision: 'UNAVAILABLE', reason: 'IMPLEMENTATION_UNAVAILABLE', sources: [], scopeType: null, scopeId: null, remainingChecks: ['DOMAIN_IMPLEMENTATION', 'OPERATION_VALIDATION'] } } }))
  await page.setViewportSize({ width: 375, height: 812 }); await page.emulateMedia({ reducedMotion: 'reduce' }); await page.goto('/me/access'); await page.addStyleTag({ content: ':root { font-size: 24px; }' })
  await page.getByRole('button', { name: '检查共享能力目录' }).click(); await expect(page.getByRole('option', { name: '创建项目 · project.create', exact: true })).toHaveCount(1); await page.getByLabel('要解释的能力').selectOption('platform.content.read'); await page.getByRole('button', { name: '检查我的权限解释' }).click(); await expect(page.getByText('所需条件暂不可用', { exact: true })).toBeVisible()
  await page.getByText(/发布能力定义与接入状态/).focus(); await page.keyboard.press('Enter'); await expect(page.getByText('project.content.read · VISITOR_ASSIGNMENT · PROJECT', { exact: false })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})
test('server management explanation requires an actual server reference and decodes inherited platform source', async ({ page }) => {
  await identity(page, true)
  await page.route('**/api/v1/me/authorization/explain', route => { expect(route.request().postDataJSON()).toEqual({ capability: 'server.rules.manage', resourceType: 'SERVER', resourceId: id }); const base = candidateFixture(); return route.fulfill({ json: { data: { ...base, capability: 'server.rules.manage', evaluatedPath: 'SERVER_ADMIN', sources: ['SYSTEM_ROLE'], scopeType: 'SERVER', dependencies: [...base.dependencies, { kind: 'RESOURCE', revision: '2' }], remainingChecks: ['CURRENT_STATE_ON_EXECUTION', 'OPERATION_VALIDATION', 'CONFIRMATION_VERSION_AUDIT'] } } }) })
  await page.goto('/me/access'); await page.getByRole('button', { name: '检查共享能力目录' }).click(); await page.getByLabel('要解释的能力').selectOption('server.rules.manage'); await expect(page.getByRole('button', { name: '检查我的权限解释' })).toBeDisabled(); await page.getByLabel('实际资源引用').fill(id); await page.getByRole('button', { name: '检查我的权限解释' }).click(); await expect(page.getByText('当前候选权限存在', { exact: true })).toBeVisible(); await expect(page.getByText('来源：SYSTEM_ROLE', { exact: false })).toBeVisible()
})
