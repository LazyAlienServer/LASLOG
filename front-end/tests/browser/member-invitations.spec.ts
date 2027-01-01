import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { memberInvitationFixture, memberOfferFixture, memberRulesId, memberToken, memberInvitationId } from '../fixtures/member-invitations'
import { principalId, serverId, managedFixture, serverFixture, serverFixtureTime } from '../fixtures/servers'
import { entitlementId } from '../fixtures/whitelist-review'
import { replacementId } from '../fixtures/renewal'
async function identity(page: Page, admin = false) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: principalId, username: 'Fixture' } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: admin ? 'MEMBER' : 'VISITOR', principalId, administrator: admin, revision: '0', initialization: { state: 'READY', missing: [] } } } }))
}
async function signer(page: Page) {
  await identity(page, true); await page.route('**/api/v1/servers', route => route.fulfill({ json: { data: managedFixture() } })); await page.route(`**/api/v1/servers/${serverId}`, route => route.fulfill({ headers: { ETag: '"v3"' }, json: { ...serverFixture('3'), rulesVersion: '1', rules: 'Published rules' } }))
  await page.goto('/admin/invitations')
  await page.getByRole('checkbox', { name: '附带服务器权益', exact: true }).check()
  await page.getByRole('button', { name: '读取可附加的受管服务器' }).click(); await page.getByRole('button', { name: '添加成员服务器权益' }).click(); await page.getByLabel('附加服务器 1', { exact: true }).selectOption(serverId); await page.getByRole('button', { name: '检查附加服务器 1', exact: true }).click(); await page.getByLabel('附加成员权益签发理由（必填，最多512字符）').fill('reason')
}
test('recipient explicitly accepts every attached current rule without general preview or automatic redemption', async ({ page }) => {
  await identity(page); let commands = 0; let preview = 0; const second = { ...memberOfferFixture(), serverId: replacementId, name: 'Second server', rulesId: replacementId }
  await page.route('**/api/v1/invitations/inspect', route => route.fulfill({ json: { data: { ...memberInvitationFixture(), memberServers: [memberOfferFixture(), second] } } }))
  await page.route('**/api/v1/servers/*/preview', route => { preview++; return route.fulfill({ status: 403, json: { error: { code: 'ACCESS_DENIED' } } }) })
  await page.route('**/api/v1/invitations/redeem', route => { commands++; expect(route.request().postDataJSON()).toEqual({ token: memberToken, confirmed: true, serverConsents: [{ serverId, rulesId: memberRulesId, rulesVersion: '1', serverRevision: '3' }, { serverId: replacementId, rulesId: replacementId, rulesVersion: '1', serverRevision: '3' }] }); return route.fulfill({ json: { data: { invitationId: memberInvitationId, relationship: 'MEMBER', redeemedAt: '2026-10-20T00:00:00Z', repeated: false, entitlementIds: [entitlementId, replacementId], deferredState: 'APPLIED' } } }) })
  await page.goto('/onboarding'); await page.getByLabel('邀请凭据', { exact: true }).fill(memberToken); await page.getByRole('button', { name: '检查邀请', exact: true }).click(); expect(commands).toBe(0); await page.getByRole('checkbox', { name: /确认以当前 SSO 账号/ }).check(); await expect(page.getByRole('button', { name: '确认兑换', exact: true })).toBeDisabled(); await page.getByRole('checkbox', { name: /我已阅读并接受 Managed 当前规则版本 1/ }).check(); await page.getByRole('checkbox', { name: /我已阅读并接受 Second server 当前规则版本 1/ }).check(); await expect(page.getByRole('checkbox', { name: /确认以当前 SSO 账号/ })).not.toBeChecked(); await page.getByRole('checkbox', { name: /确认以当前 SSO 账号/ }).check(); await page.getByRole('button', { name: '确认兑换', exact: true }).click(); await expect(page.getByText('独立权益引用', { exact: false })).toBeVisible(); expect(commands).toBe(1); expect(preview).toBe(0); expect(await page.evaluate(() => `${localStorage.length}:${sessionStorage.length}`)).toBe('0:0')
})

test('a lost redemption reply is recovered by UUID and stale rules require a fresh exact confirmation', async ({ page }) => {
  await identity(page)
  const redeemedAt = '2026-10-20T00:00:00Z'
  let redemptions = 0
  let consents = 0
  let reads = 0
  let revision = '9007199254740993'
  let rulesVersion = '2'
  await page.route('**/api/v1/invitations/inspect', route => route.fulfill({ json: { data: memberInvitationFixture() } }))
  await page.route('**/api/v1/invitations/redeem', route => {
    redemptions++
    return route.abort()
  })
  await page.route(`**/api/v1/me/invitation-redemptions/${memberInvitationId}`, route => {
    expect(route.request().method()).toBe('GET')
    reads++
    const applied = consents === 2
    return route.fulfill({ json: { data: {
      invitationId: memberInvitationId, relationship: 'MEMBER', redeemedAt, revision, activateBefore: null,
      state: applied ? 'APPLIED' : 'PENDING', reason: applied ? 'APPLIED' : 'CONSENT_STALE',
      completedAt: applied ? redeemedAt : null, entitlementIds: applied ? [entitlementId] : [],
      consentChanges: applied ? [] : [{ ...memberOfferFixture(), rulesVersion, rules: `Rules version ${rulesVersion}.` }],
    } } })
  })
  await page.route(`**/api/v1/me/invitation-redemptions/${memberInvitationId}/server-consents`, route => {
    consents++
    expect(route.request().postDataJSON()).toEqual({ revision, confirmed: true, changes: [{ serverId, serverRevision: '3', rulesId: memberRulesId, rulesVersion }] })
    if (consents === 1) {
      revision = '9007199254740994'
      rulesVersion = '3'
      return route.fulfill({ status: 412, json: { error: { code: 'PRECONDITION_FAILED' } } })
    }
    revision = '9007199254740995'
    return route.fulfill({ json: { data: {
      invitationId: memberInvitationId, relationship: 'MEMBER', redeemedAt, revision, activateBefore: null,
      state: 'PENDING', reason: 'RETRY', completedAt: null, entitlementIds: [], consentChanges: [],
    } } })
  })
  await page.goto('/onboarding')
  await page.getByLabel('邀请凭据', { exact: true }).fill(memberToken)
  await page.getByRole('button', { name: '检查邀请', exact: true }).click()
  await page.getByRole('checkbox', { name: /我已阅读并接受 Managed 当前规则版本 1/ }).check()
  await page.getByRole('checkbox', { name: /确认以当前 SSO 账号/ }).check()
  await page.getByRole('button', { name: '确认兑换', exact: true }).click()
  await expect(page.getByRole('alert')).toContainText('如已提交兑换，请先读取本人回执')
  await page.getByText('查看本人兑换回执与附带权益', { exact: true }).click()
  const reference = await page.getByLabel('邀请兑换回执引用').inputValue()
  expect(reference).toBe(memberInvitationId)
  await page.reload()
  await expect(page.getByLabel('邀请凭据', { exact: true })).toHaveValue('')
  await page.getByText('查看本人兑换回执与附带权益', { exact: true }).click()
  await page.getByLabel('邀请兑换回执引用').fill(reference)
  const read = page.getByRole('button', { name: '读取本人邀请兑换回执' })
  const confirm = page.getByRole('checkbox', { name: '确认提交上述服务器规则变化' })
  const submit = page.getByRole('button', { name: '提交规则变化确认' })
  expect(reads).toBe(0)
  await read.click()
  await expect(page.getByText('附带权益待激活', { exact: true })).toBeVisible()
  await expect(submit).toBeDisabled()
  await page.getByRole('checkbox', { name: /我已阅读并接受 Managed 当前规则版本 2/ }).check()
  await confirm.check()
  await submit.click()
  await expect(page.getByRole('alert')).toContainText('回执或服务器规则已变化')
  await read.click()
  const latest = page.getByRole('checkbox', { name: /我已阅读并接受 Managed 当前规则版本 3/ })
  await expect(latest).not.toBeChecked()
  await expect(submit).toBeDisabled()
  await latest.check()
  await confirm.check()
  await submit.click()
  await expect(page.getByText('附带权益待激活', { exact: true })).toBeVisible()
  await expect(page.getByText(/这不是激活回执/)).toBeVisible()
  await read.click()
  await expect(page.getByText('附带权益已激活', { exact: true })).toBeVisible()
  await expect(page.getByText(`独立权益引用：${entitlementId}。`)).toBeVisible()
  expect({ redemptions, consents, reads }).toEqual({ redemptions: 1, consents: 2, reads: 3 })
})
test('attached signing binds checked revisions, invalidates confirmation on changes and shows bearer only once', async ({ page }) => {
  await page.clock.setFixedTime(new Date(serverFixtureTime))
  let commands = 0; const keys: string[] = []; await page.route('**/api/v1/admin/invitations', route => { commands++; keys.push(route.request().headers()['idempotency-key']!); expect(route.request().postDataJSON()).toEqual({ kind: 'MEMBER_INVITATION', maxRedemptions: 1, lifetimeDays: 7, targetPrincipalId: null, serverEntitlements: [{ serverId, expiresAt: null, expectedServerRevision: '3' }], reason: 'reason', confirmed: true }); return route.fulfill({ json: { data: { invitationId: memberInvitationId, expiresAt: '2099-10-20T00:00:00Z', token: commands === 1 ? memberToken : null, repeated: commands > 1 } } }) })
  await signer(page); const checkbox = page.getByRole('checkbox', { name: /确认封存这些成员服务器权益/ }); await checkbox.check(); await page.getByLabel('附加权益截止 1（可选，绝对UTC Z）').fill('2099-01-01T00:00:00Z'); await expect(checkbox).not.toBeChecked(); await page.getByLabel('附加权益截止 1（可选，绝对UTC Z）').fill(''); await checkbox.check(); await page.getByRole('button', { name: '明确签发附加成员权益邀请' }).click()
  await expect(page.getByLabel('一次性交付邀请码')).toHaveCount(0)
  await page.getByRole('button', { name: '显示邀请码' }).click()
  await expect(page.getByLabel('一次性交付邀请码')).toHaveValue(memberToken)
  await checkbox.check(); await page.getByRole('button', { name: '明确签发附加成员权益邀请' }).click()
  await expect(page.getByText('原请求已签发；重复响应不再交付邀请码。', { exact: false })).toBeVisible()
  await expect(page.getByRole('button', { name: '显示邀请码' })).toHaveCount(0)
  expect(keys[0]).toBe(keys[1]); expect(await page.evaluate(() => `${localStorage.length}:${sessionStorage.length}`)).toBe('0:0')
})
test('attached signing password refusal requires fresh server inspection and never runs on return', async ({ page }) => {
  let commands = 0; await page.route('**/api/v1/admin/invitations', route => { commands++; return route.fulfill({ status: 403, json: { error: { code: 'RECENT_AUTHENTICATION_REQUIRED' } } }) }); await signer(page); await page.getByRole('checkbox', { name: /确认封存这些成员服务器权益/ }).check(); await page.getByRole('button', { name: '明确签发附加成员权益邀请' }).click(); await expect(page.getByText('附带权益的成员邀请签发需要当前登录最近15分钟密码证据', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确签发附加成员权益邀请' })).toBeDisabled(); await page.reload(); await expect(page.getByRole('checkbox', { name: '附带服务器权益', exact: true })).not.toBeChecked(); expect(commands).toBe(1)
})
test('unavailable or stale offers cannot redeem and current plain rules stay escaped on mobile', async ({ page }) => {
  await identity(page); let available = false; let changed = false; let commands = 0; const literal = '<img src=x onerror="window.__memberRulesExecuted=true">'
  await page.route('**/api/v1/invitations/inspect', route => { const offer = available ? { ...memberOfferFixture(), rules: literal, serverRevision: changed ? '4' : '3', rulesVersion: changed ? '2' : '1' } : { ...memberOfferFixture(), usable: false, name: null, serverRevision: null, rulesId: null, rulesVersion: null, rules: null }; return route.fulfill({ json: { data: { ...memberInvitationFixture(), memberServers: [offer] } } }) })
  await page.route('**/api/v1/invitations/redeem', route => { commands++; changed = true; return route.fulfill({ status: 412, json: { error: { code: 'VERSION_CONFLICT' } } }) })
  await page.setViewportSize({ width: 375, height: 812 }); await page.emulateMedia({ reducedMotion: 'reduce' }); await page.goto('/onboarding'); await page.addStyleTag({ content: ':root { font-size: 24px; }' }); await page.getByLabel('邀请凭据', { exact: true }).fill(memberToken); await page.getByRole('button', { name: '检查邀请', exact: true }).click(); await page.getByRole('checkbox', { name: /确认以当前 SSO 账号/ }).check(); await expect(page.getByRole('button', { name: '确认兑换', exact: true })).toBeDisabled(); available = true; await page.getByRole('button', { name: '检查邀请', exact: true }).click(); await expect(page.getByText(literal, { exact: true })).toBeVisible(); expect(await page.evaluate(() => Object.hasOwn(window, '__memberRulesExecuted'))).toBe(false); const consent = page.getByRole('checkbox', { name: /我已阅读并接受 Managed 当前规则版本 1/ }); await consent.focus(); await page.keyboard.press('Space'); await page.getByRole('checkbox', { name: /确认以当前 SSO 账号/ }).check(); await page.getByRole('button', { name: '确认兑换', exact: true }).click(); await expect(page.getByText('附加服务器版本或规则已变化', { exact: false })).toBeVisible(); expect(commands).toBe(1); await page.getByRole('button', { name: '检查邀请', exact: true }).click(); await expect(page.getByRole('checkbox', { name: /我已阅读并接受 Managed 当前规则版本 2/ })).not.toBeChecked(); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true); await page.setViewportSize({ width: 812, height: 375 }); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
})
