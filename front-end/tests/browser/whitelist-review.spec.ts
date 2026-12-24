import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { entitlementFixture, reviewedFixture, reviewPreviewFixture, reviewQueueFixture } from '../fixtures/whitelist-review'
import { applicationId, applicationsFixture, checkedApplicationRules } from '../fixtures/whitelist-applications'
import { managedFixture, principalId, serverFixture, serverId } from '../fixtures/servers'
async function identity(page: Page) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: principalId, username: 'Fixture' } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/servers', route => route.fulfill({ json: { data: managedFixture(false) } }))
  await page.route(`**/api/v1/servers/${serverId}`, route => route.fulfill({ headers: { ETag: '"v3"' }, json: { ...serverFixture('3'), ...checkedApplicationRules().preview } }))
  await page.route(`**/api/v1/servers/${serverId}/administrators`, route => route.fulfill({ json: { data: [] } }))
  await page.route(`**/api/v1/servers/${serverId}/applications/review-queue`, route => route.fulfill({ json: { data: reviewQueueFixture() } }))
  await page.route(`**/api/v1/servers/${serverId}/applications/${applicationId}/review-preview`, route => route.fulfill({ headers: { ETag: '"v0"' }, json: reviewPreviewFixture() }))
}
async function inspect(page: Page) { await page.goto('/manage/servers'); await page.getByRole('button', { name: '读取服务器管理列表' }).click(); await page.getByLabel('选择受管服务器').selectOption(serverId); await page.getByRole('button', { name: '明确读取服务器详情' }).click(); await page.getByRole('button', { name: '申请审核', exact: true }).click(); await page.getByRole('button', { name: '读取服务器审核队列' }).click(); await page.getByLabel('待审核申请', { exact: true }).selectOption(applicationId); await page.getByRole('button', { name: '明确检查申请审核预览' }).click() }
test('approval is an explicit checked-version atomic decision with no automatic queue mutation', async ({ page }) => {
  await identity(page); let commands = 0
  await page.route(`**/api/v1/servers/${serverId}/applications/${applicationId}/review`, route => { commands++; expect(route.request().headers()['if-match']).toBe('"v0"'); expect(route.request().postDataJSON()).toEqual({ decision: 'APPROVE', note: null, expiresAt: null, confirmed: true }); return route.fulfill({ json: { data: { application: reviewedFixture(), alreadyProcessed: false } } }) })
  await inspect(page); expect(commands).toBe(0); await expect(page.getByRole('button', { name: '明确提交审核决定' })).toBeDisabled(); await page.getByRole('checkbox', { name: /确认按当前预览的申请/ }).check(); await page.getByRole('button', { name: '明确提交审核决定' }).click(); await expect(page.getByText('批准与独立成员权益已原子提交', { exact: false })).toBeVisible(); expect(commands).toBe(1); expect(await page.evaluate(() => `${localStorage.length}:${sessionStorage.length}`)).toBe('0:0')
})
test('rejection requires reason and decision changes clear confirmation and optional expiry', async ({ page }) => {
  await identity(page); let commands = 0
  await page.route(`**/api/v1/servers/${serverId}/applications/${applicationId}/review`, route => { commands++; expect(route.request().postDataJSON()).toEqual({ decision: 'REJECT', note: 'not ready', expiresAt: null, confirmed: true }); return route.fulfill({ json: { data: { application: reviewedFixture('REJECT', 'not ready'), alreadyProcessed: false } } }) })
  await inspect(page); await page.getByLabel('批准权益的到期时间（可选，UTC Z）').fill('2027-01-01T00:00:00Z'); await page.getByRole('checkbox', { name: /确认按当前预览的申请/ }).check(); await page.getByLabel('审核决定', { exact: true }).selectOption('REJECT'); await expect(page.getByRole('checkbox', { name: /确认按当前预览的申请/ })).not.toBeChecked(); await expect(page.getByRole('button', { name: '明确提交审核决定' })).toBeDisabled(); await page.getByLabel('审核意见／理由（最多512字符）').fill('not ready'); await page.getByRole('checkbox', { name: /确认按当前预览的申请/ }).check(); await page.getByRole('button', { name: '明确提交审核决定' }).click(); await expect(page.getByText('拒绝结果已提交', { exact: false })).toBeVisible(); expect(commands).toBe(1)
})
test('concurrent terminal result is historical and never overwrites or regrants while conflicts require reinspection', async ({ page }) => {
  await identity(page); let commands = 0
  await page.route(`**/api/v1/servers/${serverId}/applications/${applicationId}/review`, route => { commands++; return commands === 1 ? route.fulfill({ json: { data: { application: reviewedFixture('REJECT', 'prior reason'), alreadyProcessed: true } } }) : route.fulfill({ status: 412, json: { error: { code: 'VERSION_CONFLICT' } } }) })
  await inspect(page); await page.getByRole('checkbox', { name: /确认按当前预览的申请/ }).check(); await page.getByRole('button', { name: '明确提交审核决定' }).click(); await expect(page.getByText('申请已由先前操作处理', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确提交审核决定' })).toHaveCount(0)
  await page.getByRole('button', { name: '读取服务器审核队列' }).click(); await page.getByRole('button', { name: '明确检查申请审核预览' }).click(); await page.getByRole('checkbox', { name: /确认按当前预览的申请/ }).check(); await page.getByRole('button', { name: '明确提交审核决定' }).click(); await expect(page.getByText('申请、目标资格或权益状态已变化', { exact: false })).toBeVisible(); expect(commands).toBe(2)
})
test('review statement is escaped and controls wrap with mobile large text reduced motion and keyboard', async ({ page }) => {
  await identity(page); const literal = '<img src=x onerror="window.__reviewExecuted=true">'
  await page.route(`**/api/v1/servers/${serverId}/applications/${applicationId}/review-preview`, route => route.fulfill({ headers: { ETag: '"v0"' }, json: { ...reviewPreviewFixture(), application: { ...reviewPreviewFixture().application, statement: literal } } }))
  await page.setViewportSize({ width: 375, height: 812 }); await page.emulateMedia({ reducedMotion: 'reduce' }); await inspect(page); await page.addStyleTag({ content: ':root { font-size: 24px; }' }); await expect(page.getByText(`申请说明：${literal}`, { exact: true })).toBeVisible(); expect(await page.evaluate(() => Object.hasOwn(window, '__reviewExecuted'))).toBe(false); await page.getByRole('checkbox', { name: /确认按当前预览的申请/ }).focus(); await page.keyboard.press('Space'); await expect(page.getByRole('checkbox', { name: /确认按当前预览的申请/ })).toBeChecked(); expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})
test('own approved history remains visible beside expired independent entitlement without an initial submission permit', async ({ page }) => {
  await identity(page); const literal = '<script>private review note</script>'
  await page.route(`**/api/v1/servers/${serverId}/applications/me`, route => route.fulfill({ json: { data: { ...applicationsFixture(), activeEntitlementIds: [entitlementFixture().entitlementId], items: [reviewedFixture('APPROVE', literal)] } } }))
  await page.route(`**/api/v1/servers/${serverId}/applications/${applicationId}`, route => route.fulfill({ headers: { ETag: '"v1"' }, json: reviewedFixture('APPROVE', literal) }))
  await page.route(`**/api/v1/servers/${serverId}/entitlements/me`, route => route.fulfill({ json: { data: [entitlementFixture('EXPIRED')] } }))
  await page.goto('/server-rules'); await page.getByLabel('本人申请的服务器引用').fill(serverId); await page.getByRole('button', { name: '读取本人申请状态' }).click(); await expect(page.getByRole('button', { name: '明确提交初始申请' })).toBeDisabled(); await page.getByLabel('本人申请记录', { exact: true }).selectOption(applicationId); await page.getByRole('button', { name: '明确读取本人申请详情' }).click(); await expect(page.getByText(`审核意见：${literal}`, { exact: true })).toBeVisible(); await page.getByRole('button', { name: '读取本人独立白名单权益' }).click(); await expect(page.getByText(`权益 ${entitlementFixture().entitlementId} · EXPIRED`, { exact: true })).toBeVisible(); await expect(page.getByText(`申请 ${applicationId} · APPROVED · 已检查版本 1`, { exact: true })).toBeVisible(); await expect(page.getByRole('button', { name: '明确撤回本人申请' })).toHaveCount(0)
})
test('unknown review state and mismatched preview ETag never produce checked review controls', async ({ page }) => {
  await identity(page); await page.route(`**/api/v1/servers/${serverId}/applications/${applicationId}/review-preview`, route => route.fulfill({ headers: { ETag: '"v2"' }, json: reviewPreviewFixture() }))
  await inspect(page); await expect(page.getByText('本次审核暂时无法确认', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确提交审核决定' })).toHaveCount(0)
})
test('server-derived self-review marker requires an explicit approval reason', async ({ page }) => {
  await identity(page); await page.route(`**/api/v1/servers/${serverId}/applications/review-queue`, route => route.fulfill({ json: { data: reviewQueueFixture(true) } }))
  await inspect(page); await expect(page.getByText('这是本人的申请', { exact: false })).toBeVisible(); await expect(page.getByRole('checkbox', { name: /确认按当前预览的申请/ })).toBeDisabled(); await page.getByLabel('审核意见／理由（最多512字符）').fill('explicit self review reason'); await page.getByRole('checkbox', { name: /确认按当前预览的申请/ }).check(); await expect(page.getByRole('button', { name: '明确提交审核决定' })).toBeEnabled()
})
