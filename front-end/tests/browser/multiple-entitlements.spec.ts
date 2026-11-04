import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { principalId, serverId } from '../fixtures/servers'
import { entitlementId } from '../fixtures/whitelist-review'
import { directEntitlementFixture } from '../fixtures/entitlement-governance'
import { renewalOverview, replacementId } from '../fixtures/renewal'
import { applicationId, checkedApplicationRules } from '../fixtures/whitelist-applications'
import { availableFixture } from '../fixtures/server-rules'
async function identity(page: Page) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: principalId, username: 'Fixture' } } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
}
test('aggregate falls back to the remaining source after one is surrendered and never claims all access ended', async ({ page }) => {
  await identity(page); let ended = false; const other = { ...directEntitlementFixture(), entitlementId: replacementId }
  await page.route(`**/api/v1/servers/${serverId}/entitlements/support/me`, route => route.fulfill({ json: { data: { principalId, serverId, revision: ended ? '3' : '2', sourceIds: ended ? [replacementId] : [entitlementId, replacementId], effectiveUntil: null, nextRecheckAt: null } } }))
  await page.route(`**/api/v1/servers/${serverId}/entitlements/me`, route => route.fulfill({ json: { data: [directEntitlementFixture(), other] } }))
  await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}/me`, route => route.fulfill({ headers: { ETag: '"v0"' }, json: directEntitlementFixture() }))
  await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}/surrender`, route => { ended = true; return route.fulfill({ json: { data: directEntitlementFixture('VOLUNTARY_SURRENDER') } }) })
  await page.goto('/server-rules'); await page.getByLabel('本人申请的服务器引用').fill(serverId); await page.getByRole('button', { name: '读取当前权益支持汇总' }).click(); await expect(page.getByText('当前权益支持来源：2 份', { exact: false })).toBeVisible(); await page.getByRole('button', { name: '读取本人独立白名单权益' }).click(); await page.getByLabel('本人权益记录', { exact: true }).selectOption(entitlementId); await page.getByRole('button', { name: '明确读取本人权益详情' }).click(); await page.getByRole('checkbox', { name: /确认主动放弃这份本人权益/ }).check(); await page.getByRole('button', { name: '明确放弃本人权益' }).click(); await page.getByRole('button', { name: '读取当前权益支持汇总' }).click(); await expect(page.getByText('当前权益支持来源：1 份', { exact: false })).toBeVisible(); await expect(page.getByText(`有效支持来源：${replacementId}`, { exact: true })).toBeVisible(); await expect(page.getByText('其他有效来源仍可继续支持', { exact: false })).toBeVisible()
})
test('renewal explicitly selects one of multiple source IDs and changing it clears confirmation', async ({ page }) => {
  await identity(page); let commands = 0; const original = renewalOverview(); const overview = { ...original, activeEntitlementIds: [entitlementId, replacementId], renewalCandidates: [...original.renewalCandidates, { ...original.renewalCandidates[0]!, entitlementId: replacementId, revision: '4' }] }
  await page.route('**/api/v1/servers/available', route => route.fulfill({ json: { data: availableFixture() } }))
  await page.route(`**/api/v1/servers/${serverId}/preview`, route => route.fulfill({ headers: { ETag: '"v3"' }, json: checkedApplicationRules().preview }))
  await page.route(`**/api/v1/servers/${serverId}/rule-acceptance`, route => route.fulfill({ json: { data: checkedApplicationRules().acceptance } }))
  await page.route(`**/api/v1/servers/${serverId}/applications/me`, route => route.fulfill({ json: { data: overview } }))
  await page.route(`**/api/v1/servers/${serverId}/entitlements/${replacementId}/renewals`, route => { commands++; expect(route.request().postDataJSON().expectedEntitlementRevision).toBe('4'); return route.fulfill({ json: { data: { applicationId, repeated: false } } }) })
  await page.goto('/server-rules'); await page.getByRole('button', { name: '读取可预览服务器' }).click(); await page.getByLabel('预览服务器', { exact: true }).selectOption(serverId); await page.getByRole('button', { name: '明确读取当前规则' }).click(); await page.getByRole('button', { name: '读取本人申请状态' }).click(); await page.getByLabel('本人申请类型').selectOption('RENEWAL'); await page.getByLabel('申请说明（必填，最多2000字符）').fill('renew selected'); await expect(page.getByRole('checkbox', { name: /确认以本人账号/ })).toBeDisabled(); await page.getByLabel('需要续期的精确权益来源').selectOption(entitlementId); await page.getByRole('checkbox', { name: /确认以本人账号/ }).check(); await page.getByLabel('需要续期的精确权益来源').selectOption(replacementId); await expect(page.getByRole('checkbox', { name: /确认以本人账号/ })).not.toBeChecked(); await page.getByRole('checkbox', { name: /确认以本人账号/ }).check(); await page.getByRole('button', { name: '明确提交续期申请' }).click(); await expect(page.getByText('续期申请已提交', { exact: false })).toBeVisible(); expect(commands).toBe(1)
})
test('support references wrap on small screens and invalid snapshots do not become a confirmed allow', async ({ page }) => {
  await identity(page); let valid = true; await page.route(`**/api/v1/servers/${serverId}/entitlements/support/me`, route => route.fulfill({ json: { data: { principalId, serverId, revision: '1', sourceIds: valid ? [entitlementId] : [entitlementId, entitlementId], effectiveUntil: null, nextRecheckAt: null } } }))
  await page.setViewportSize({ width: 375, height: 812 }); await page.emulateMedia({ reducedMotion: 'reduce' }); await page.goto('/server-rules'); await page.addStyleTag({ content: ':root { font-size: 24px; }' }); await page.getByLabel('本人申请的服务器引用').fill(serverId); await page.getByRole('button', { name: '读取当前权益支持汇总' }).focus(); await page.keyboard.press('Enter'); await expect(page.getByText('此汇总不是游戏许可', { exact: false })).toBeVisible(); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true); await page.setViewportSize({ width: 812, height: 375 }); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true); valid = false; await page.getByRole('button', { name: '读取当前权益支持汇总' }).click(); await expect(page.getByText('本人权益暂时无法确认', { exact: false })).toBeVisible(); await expect(page.getByText('当前权益支持来源', { exact: false })).toHaveCount(0)
})
