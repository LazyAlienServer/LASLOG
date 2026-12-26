import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
const actor = 'd3254809-8807-48df-b3be-8b849d233bc1'
const target = 'dd254809-8807-48df-b3be-8b849d233bc2'
const impact = { revision: '9007199254740993', action: 'DEMOTE', target: { principalId: target, issuer: 'https://auth.example', subject: target, active: true, member: true, suspended: false, usable: true }, impacts: [{ domain: 'platform', resourceId: target, effect: 'END_MEMBERSHIP', version: '0' }, { domain: 'platform', resourceId: target, effect: 'REVOKE_PLATFORM_ADMINISTRATOR', version: '0' }], impactDigest: 'a'.repeat(64), remainingUsableAdministrators: '1' }
const person = { principalId: target, handle: 'next-member', displayName: 'Next Member', relationship: 'MEMBER', administrator: true, hasAvatar: false, suspended: false, initializationState: 'READY' }
async function identity(page: Page) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: actor, username: 'Fixture' } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: 'MEMBER', principalId: actor, administrator: true, revision: '0', initialization: { state: 'READY', missing: [] } } } }))
  await page.route(`**/api/v1/admin/people/${target}`, route => route.fulfill({ json: { data: { person, platformAppointment: true } } }))
}
async function preview(page: Page) {
  await expect(page.getByText('治理目标：Next Member')).toBeVisible()
  await page.getByLabel('治理动作', { exact: true }).selectOption('DEMOTE')
  await page.getByRole('button', { name: '检查治理影响' }).click()
  await expect(page.getByText('已验证目标：', { exact: false })).toBeVisible()
}
test('demotion previews responsibility impact and requires one explicit digest-bound command', async ({ page }) => {
  await identity(page)
  let commands = 0
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: 'MEMBER', principalId: actor, administrator: commands === 0, revision: String(commands), initialization: { state: 'READY', missing: [] } } } }))
  await page.route(`**/api/v1/admin/platform-access/${target}/impact?*`, route => route.fulfill({ json: { data: impact } }))
  await page.route(`**/api/v1/admin/platform-access/${target}`, route => {
    commands++
    expect(route.request().postDataJSON()).toEqual({ action: 'DEMOTE', reason: '责任交接', confirmed: true, expectedRevision: impact.revision, expectedImpactDigest: impact.impactDigest })
    expect(route.request().headers()['x-csrf-token']).toContain('fixture-proof')
    return route.fulfill({ json: { data: { principalId: target, member: false, suspended: false, revision: '9007199254740994', changed: true } } })
  })
  await page.goto(`/admin/members/${target}`)
  await preview(page)
  await expect(page.getByText('撤销平台管理员分配', { exact: false })).toBeVisible()
  expect(commands).toBe(0)
  await page.getByLabel('治理原因', { exact: true }).fill('责任交接')
  await expect(page.getByRole('button', { name: '明确提交平台治理' })).toBeDisabled()
  await page.getByRole('checkbox', { name: /确认以当前账号对上述主体执行所选动作/ }).check()
  await page.getByRole('button', { name: '明确提交平台治理' }).click()
  await expect(page.getByRole('heading', { name: '此页面需要平台管理员权限' })).toBeVisible()
  await expect(page.getByRole('heading', { name: '平台访问与成员治理' })).toHaveCount(0)
  expect(commands).toBe(1)
  expect(await page.evaluate(() => `${localStorage.length}:${sessionStorage.length}`)).toBe('0:0')
})
test('changed impact refuses once and does not automatically repeat a high-risk operation', async ({ page }) => {
  await identity(page)
  let commands = 0
  await page.route(`**/api/v1/admin/platform-access/${target}/impact?*`, route => route.fulfill({ json: { data: impact } }))
  await page.route(`**/api/v1/admin/platform-access/${target}`, route => { commands++; return route.fulfill({ status: 412, json: { error: { code: 'VERSION_CONFLICT' } } }) })
  await page.goto(`/admin/members/${target}`)
  await preview(page)
  await page.getByLabel('治理原因', { exact: true }).fill('原因')
  await page.getByRole('checkbox', { name: /确认以当前账号对上述主体执行所选动作/ }).check()
  await page.getByRole('button', { name: '明确提交平台治理' }).click()
  await expect(page.getByText('平台状态或责任影响已变化', { exact: false })).toBeVisible()
  await expect(page.getByRole('button', { name: '明确提交平台治理' })).toHaveCount(0)
  expect(commands).toBe(1)
})
test('last usable administrator is explained and cannot be confirmed in the preview UI', async ({ page }) => {
  await identity(page)
  await page.route(`**/api/v1/admin/platform-access/${target}/impact?*`, route => route.fulfill({ json: { data: { ...impact, remainingUsableAdministrators: '0' } } }))
  await page.goto(`/admin/members/${target}`)
  await preview(page)
  await expect(page.getByText('此操作会失去最后一位可用管理员', { exact: false })).toBeVisible()
  await expect(page.getByRole('checkbox', { name: /确认以当前账号对上述主体执行所选动作/ })).toBeDisabled()
  await expect(page.getByRole('button', { name: '明确提交平台治理' })).toBeDisabled()
})
test('loss of the other usable administrator after inspection blocks the old confirmation', async ({ page }) => {
  await identity(page)
  let remaining = '1'
  let commands = 0
  await page.route(`**/api/v1/admin/platform-access/${target}/impact?*`, route => route.fulfill({ json: { data: { ...impact, remainingUsableAdministrators: remaining } } }))
  await page.route(`**/api/v1/admin/platform-access/${target}`, route => {
    commands++
    return route.fulfill({ status: 500 })
  })
  await page.goto(`/admin/members/${target}`)
  await preview(page)
  await page.getByLabel('治理原因', { exact: true }).fill('交接')
  const confirm = page.getByRole('checkbox', { name: /确认以当前账号/ })
  await confirm.check()
  remaining = '0'
  await page.getByRole('button', { name: '明确提交平台治理' }).click()
  await expect(page.getByText('此操作会失去最后一位可用管理员，必须先建立另一位可用管理员。')).toBeVisible()
  await expect(confirm).toBeDisabled()
  await expect(confirm).not.toBeChecked()
  expect(commands).toBe(0)
})

test('changing action invalidates impact and mobile large text keeps all resource references visible', async ({ page }) => {
  await identity(page)
  await page.route(`**/api/v1/admin/platform-access/${target}/impact?*`, route => route.fulfill({ json: { data: impact } }))
  await page.setViewportSize({ width: 375, height: 812 })
  await page.goto(`/admin/members/${target}`)
  await page.addStyleTag({ content: ':root { font-size: 24px; }' })
  await preview(page)
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  await page.getByLabel('治理动作', { exact: true }).selectOption('SUSPEND')
  await expect(page.getByRole('button', { name: '明确提交平台治理' })).toHaveCount(0)
})
test('pending demotion survives form invalidation and only explicit status read confirms physical execution', async ({ page }) => {
  await identity(page); let commands = 0; let reads = 0
  await page.route(`**/api/v1/admin/platform-access/${target}/impact?*`, route => route.fulfill({ json: { data: impact } }))
  await page.route(`**/api/v1/admin/platform-access/${target}`, route => { commands++; return route.fulfill({ status: 202, headers: { 'X-Game-Execution': 'ENFORCEMENT_PENDING' }, json: { data: { principalId: target, member: false, suspended: false, revision: '9007199254740994', changed: true } } }) })
  await page.route(`**/api/v1/admin/platform-access/${target}/execution`, route => { reads++; return route.fulfill({ json: { data: { state: 'APPLIED', pendingCommands: '0', appliedCommands: '3' } } }) })
  await page.route(`**/api/v1/admin/people/${target}`, route => route.fulfill({ json: { data: { person: commands ? { ...person, relationship: 'VISITOR', administrator: false } : person, platformAppointment: commands === 0 } } }))
  await page.goto(`/admin/members/${target}`); await preview(page); await page.getByLabel('治理原因', { exact: true }).fill('交接'); await page.getByRole('checkbox', { name: /确认以当前账号/ }).check(); await page.getByRole('button', { name: '明确提交平台治理' }).click()
  await expect(page.getByText('游戏执行待确认', { exact: false })).toBeVisible(); expect(reads).toBe(0); await page.getByRole('button', { name: '读取此范围的游戏执行状态' }).click(); await expect(page.getByText('此范围已记录的游戏执行指令均有回执', { exact: false })).toBeVisible(); expect(commands).toBe(1); expect(reads).toBe(1)
  await expect(page.getByRole('option', { name: '成员降为访客' })).toHaveCount(0)
  await expect(page.getByRole('button', { name: '成员联络的受控查阅' })).toHaveCount(0)
})
test('known principal or gateway execution inspector is read-only and status failure stays unknown', async ({ page }) => {
  await identity(page); let reads = 0
  await page.route(`**/api/v1/admin/gateways/${target}/execution`, route => { reads++; return route.fulfill({ status: 503, json: { error: { code: 'AUTHORIZATION_STATE_UNAVAILABLE' } } }) })
  await page.setViewportSize({ width: 375, height: 812 }); await page.emulateMedia({ reducedMotion: 'reduce' }); await page.goto('/admin/operations'); await page.getByLabel('执行检查对象').selectOption('GATEWAY'); await page.getByLabel('已知对象引用').fill(target); await page.getByRole('button', { name: '选择执行检查对象' }).click(); expect(reads).toBe(0)
  const button = page.getByRole('button', { name: '读取此范围的游戏执行状态' }); await button.focus(); await page.keyboard.press('Enter'); await expect(page.getByText('游戏执行状态暂时无法确认', { exact: false })).toBeVisible(); expect(reads).toBe(1); await page.addStyleTag({ content: ':root { font-size: 24px; }' }); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.getByLabel('已知对象引用').fill(actor); await expect(page.getByRole('button', { name: '读取此范围的游戏执行状态' })).toHaveCount(0); expect(reads).toBe(1)
})
