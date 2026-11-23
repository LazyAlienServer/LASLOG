<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { changeServerIntake, changeServerRole, createServer, editServer, fetchManagedServers, fetchServer, fetchServerRoles, normalizeServerLinks, normalizeServerText } from '~/utils/servers'
import type { ManagedServers, ServerDetail, ServerLink, ServerRole } from '~/utils/servers'
import type { LifecycleResult } from '~/utils/server-lifecycle'
import type { ExecutionReference } from '~/utils/game-execution'
const session = useSession()
const managed = shallowRef<ManagedServers | null>(null)
const checked = shallowRef<ServerDetail | null>(null)
const roles = shallowRef<ServerRole[]>([])
const selected = ref('')
const operation = ref<'PROFILE' | 'RULES' | 'LINKS' | 'INTAKE' | 'ASSIGN' | 'REVOKE'>('PROFILE')
const intake = ref<'OPEN' | 'PAUSED'>('PAUSED')
const name = ref(''); const summary = ref(''); const rules = ref(''); const links = ref<ServerLink[]>([])
const principal = ref(''); const expires = ref(''); const reason = ref(''); const assignment = ref('')
const createName = ref(''); const createSummary = ref(''); const createConfirmed = ref(false)
const confirmed = ref(false); const busy = ref(false); const error = ref(''); const message = ref('')
const execution = shallowRef<ExecutionReference | null>(null)
const section = ref<'settings' | 'review' | 'entitlements' | 'bans' | 'lifecycle' | 'connections'>('settings')
const sections = [{ key: 'settings', label: '配置与管理员' }, { key: 'review', label: '申请审核' }, { key: 'entitlements', label: '权益与冷却' }, { key: 'bans', label: '封禁与申诉' }, { key: 'connections', label: '连接记录' }, { key: 'lifecycle', label: '生命周期' }] as const
const executionReference = computed<ExecutionReference | null>(() => execution.value ?? (checked.value ? { kind: 'SERVER', reference: checked.value.serverId } : null))
let createKey: string | null = null
let live = true
const platform = computed(() => managed.value?.platformAdministrator === true)
const risky = computed(() => operation.value === 'ASSIGN' || operation.value === 'REVOKE')
const selectedRole = computed(() => roles.value.find(row => row.assignmentId === assignment.value && row.state === 'ACTIVE'))
const validCreate = computed(() => { try { normalizeServerText(createName.value, 64, true, false); normalizeServerText(createSummary.value, 500, false, true); return true } catch { return false } })
const validDraft = computed(() => {
  try {
    if (operation.value === 'PROFILE') { normalizeServerText(name.value, 64, true, false); normalizeServerText(summary.value, 500, false, true) }
    else if (operation.value === 'RULES') normalizeServerText(rules.value, 10000, true, true)
    else if (operation.value === 'LINKS') normalizeServerLinks(links.value)
    else if (operation.value === 'INTAKE') { if (!reason.value.trim() || reason.value.length > 512 || [...reason.value].some(char => { const code = char.codePointAt(0)!; return code < 32 || (code >= 127 && code <= 159) }) || (intake.value === 'OPEN' && !checked.value?.rules)) return false }
    else {
      if (!platform.value || !reason.value.trim() || reason.value.length > 512 || [...reason.value].some(char => { const code = char.codePointAt(0)!; return code < 32 || (code >= 127 && code <= 159) })) return false
      if (operation.value === 'REVOKE') return !!selectedRole.value
      if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(principal.value)) return false
      if (expires.value && (!/^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(expires.value) || !Number.isFinite(Date.parse(expires.value)) || Date.parse(expires.value) <= Date.now())) return false
    }
    return true
  }
  catch { return false }
})
function invalidate() { checked.value = null; roles.value = []; confirmed.value = false; createConfirmed.value = false }
function apply(detail: ServerDetail) { if (!live) return; checked.value = detail; name.value = detail.name; summary.value = detail.summary ?? ''; rules.value = detail.rules ?? ''; intake.value = detail.intake; links.value = detail.links.map(row => ({ ...row })); confirmed.value = false }
function failure(value: unknown) {
  if (!live) return
  invalidate(); managed.value = null; execution.value = null
  const code = value instanceof ApiFailure ? value.code : null
  if (['SSO_ACCESS_DENIED', 'SESSION_EXPIRED', 'PLATFORM_ACCESS_SUSPENDED', 'ACCESS_DENIED', 'RESOURCE_NOT_FOUND'].includes(code ?? '')) clearDrafts()
  error.value = code === 'VERSION_CONFLICT' ? '服务器或权限已变化，草稿未保存。请明确重读管理列表与详情，再检查提交；不会自动重试。'
    : code === 'RECENT_AUTHENTICATION_REQUIRED' ? '当前登录会话需要近期密码确认。完成密码确认后，明确重读列表与详情，再检查提交。'
      : '服务器管理状态暂时无法确认。请检查会话、作用域与服务后明确重读；不会自动重试。'
}
function clearDrafts() { name.value = ''; summary.value = ''; rules.value = ''; links.value = []; principal.value = ''; expires.value = ''; reason.value = ''; assignment.value = ''; createName.value = ''; createSummary.value = ''; createKey = null }
function entitlementChanged() { invalidate(); message.value = '权益已明确延长，原授予与申请历史保持不变。请重新读取服务器与权益详情。' }
function cooldownChanged() { invalidate(); message.value = '已检查的精确冷却来源已提前结束，后续新增冷却仍有效。请重新读取服务器和本人申请状态；此操作未授予白名单。' }
function banChanged(state: string) { invalidate(); message.value = `封禁治理结果已确认：${state}。EXPIRED／MOOT表示到期或已无待决事项，不代表人工解封或接受。请重新读取封禁、申诉、申请和权益状态；解封不授予白名单，本地记录不是游戏执行回执。` }
function lifecycleChanged(result: LifecycleResult) { invalidate(); managed.value = null; execution.value = { kind: 'SERVER', reference: result.serverId, initialState: result.executionState }; message.value = `服务器生命周期已确认：${result.state}，${result.changed ? `本次关闭${result.closedApplications}份待审申请` : '当前状态未变更'}，未新增申请冷却。申请入口${result.intake}；邮件渠道不可用、未发送或排队。请重新读取列表与详情，本地结果不是游戏执行回执。` }
function lifecycleInvalidated(message: string) { invalidate(); managed.value = null; error.value = message }
async function loadList() {
  if (busy.value) return
  invalidate(); managed.value = null; busy.value = true; error.value = ''; message.value = ''
  try { const result = await fetchManagedServers(); if (!live) return; managed.value = result; if (!result.items.some(row => row.serverId === selected.value)) selected.value = '' }
  catch (value) { failure(value) }
  finally { busy.value = false }
}
async function loadDetail() {
  if (busy.value || !managed.value?.items.some(row => row.serverId === selected.value)) return
  invalidate(); busy.value = true; error.value = ''; message.value = ''; const id = selected.value
  try { const detail = await fetchServer(id); const assignments = await fetchServerRoles(id); if (!live || id !== selected.value) return; apply(detail); roles.value = assignments }
  catch (value) { failure(value) }
  finally { busy.value = false }
}
async function create() {
  if (busy.value || !platform.value || !createConfirmed.value || !validCreate.value) return
  busy.value = true; error.value = ''; message.value = ''; createKey ??= crypto.randomUUID()
  try { const result = await createServer(createName.value, createSummary.value, createKey); if (!live) return; invalidate(); managed.value = null; createKey = null; createName.value = ''; createSummary.value = ''; message.value = `服务器配置已${result.repeated ? '确认先前提交' : '创建'}：${result.serverId}。申请入口保持暂停；请明确重读列表。` }
  catch (value) { failure(value) }
  finally { busy.value = false; createConfirmed.value = false }
}
async function save() {
  if (busy.value || !checked.value || checked.value.state !== 'ACTIVE' || !confirmed.value || !validDraft.value) return
  const current = checked.value; busy.value = true; error.value = ''; message.value = ''
  try {
    if (operation.value === 'ASSIGN' || operation.value === 'REVOKE') { await changeServerRole(current, operation.value === 'ASSIGN' ? principal.value : selectedRole.value!.principalId, operation.value === 'ASSIGN' ? expires.value : '', reason.value, operation.value === 'REVOKE' ? assignment.value : null); if (!live) return; invalidate(); message.value = '服务器管理员变更已提交，请明确重读详情与作用域记录。' }
    else if (operation.value === 'INTAKE') { const result = await changeServerIntake(current, intake.value, reason.value); if (!live) return; apply(result); message.value = '申请入口已确认。暂停只阻止新申请，不关闭已有待处理申请。' }
    else { const result = await editServer(current, operation.value, name.value, summary.value, rules.value, links.value); if (!live) return; apply(result); message.value = result.revision === current.revision ? '输入未发生变化，已确认当前服务器版本。' : '服务器配置已保存，游戏资格与申请入口未改变。' }
  }
  catch (value) { failure(value) }
  finally { busy.value = false; confirmed.value = false }
}
watch(selected, () => { invalidate(); execution.value = null; clearDrafts(); message.value = ''; operation.value = 'PROFILE'; section.value = 'settings' }, { flush: 'sync' })
watch([operation, name, summary, rules, links, principal, expires, reason, assignment, intake], () => { confirmed.value = false; message.value = '' }, { deep: true, flush: 'sync' })
watch([createName, createSummary], () => { createConfirmed.value = false; createKey = null }, { flush: 'sync' })
watch(() => session.state.value.status === 'authenticated' ? session.state.value.user.sub : null, () => { live = false; invalidate(); execution.value = null; managed.value = null; clearDrafts() })
onBeforeUnmount(() => { live = false; invalidate(); managed.value = null; clearDrafts() })
</script>

<template>
  <section class="entry-panel server-management" aria-labelledby="server-management-heading" :aria-busy="busy">
    <h3 id="server-management-heading">受管服务器配置</h3>
    <p>平台管理员管理全部服务器；固定服务器管理员仅管理服务端确认的自身作用域。配置不授予玩家、白名单或游戏资格。</p>
    <p class="caption">重新读取详情会替换未保存草稿。草稿只在当前页面保留；动作、目标或文本变化后必须重新确认。</p>
    <button class="button secondary" :disabled="busy" @click="loadList">读取服务器管理列表</button>
    <p v-if="managed && managed.items.length === 0">当前没有可管理的服务器。列表由当前成员、账号与作用域共同决定。</p>
    <form v-if="managed && managed.items.length" class="entry-form" @submit.prevent="loadDetail">
      <label for="server-selection">选择受管服务器</label>
      <select id="server-selection" v-model="selected" :disabled="busy"><option value="">请选择</option><option v-for="row in managed.items" :key="row.serverId" :value="row.serverId">{{ row.name }} · {{ row.serverId }}</option></select>
      <button class="button secondary" :disabled="busy || !selected">明确读取服务器详情</button>
    </form>
    <details v-if="platform" class="server-section">
      <summary>创建服务器配置</summary>
      <form class="entry-confirm" @submit.prevent="create">
        <p>仅创建 ACTIVE 配置，申请入口保持 PAUSED；不会自动任命管理员。提交时检查当前登录会话最近15分钟的密码证据。</p>
        <label for="server-create-name">新服务器名称（1–64字符）</label><input id="server-create-name" v-model="createName" :disabled="busy" autocomplete="off" required />
        <label for="server-create-summary">新服务器简介（可选，500字符）</label><textarea id="server-create-summary" v-model="createSummary" :disabled="busy" rows="3" />
        <p v-if="!validCreate">请按 Unicode 码点检查名称与简介长度，不得输入控制字符。</p>
        <label class="checkbox-label"><input v-model="createConfirmed" type="checkbox" :disabled="busy || !validCreate" />确认创建这项服务器配置。</label>
        <button class="button primary" :disabled="busy || !createConfirmed || !validCreate">明确创建服务器</button>
      </form>
    </details>
    <div v-if="checked" class="entry-confirm">
      <p>服务器引用：{{ checked.serverId }} · 已检查版本 {{ checked.revision }}</p>
      <p>状态：{{ checked.state }} · 申请入口：{{ checked.intake }}（{{ checked.intake === 'OPEN' ? '开放' : '暂停' }}）</p>
      <p>已保存名称：{{ checked.name }}</p><p class="server-text">已保存简介：{{ checked.summary ?? '未设置' }}</p>
      <details><summary>已发布纯文本规则（版本 {{ checked.rulesVersion }}）</summary><p class="server-text">{{ checked.rules ?? '尚未发布' }}</p></details>
      <ul v-if="checked.links.length" class="server-links"><li v-for="(link, index) in checked.links" :key="index"><a :href="link.url" target="_blank" rel="noopener noreferrer">{{ link.label }}（外部 HTTPS 链接）</a></li></ul>
      <details><summary>已检查的服务器管理员记录（{{ roles.length }}项）</summary><ul class="server-role-list"><li v-for="role in roles" :key="role.assignmentId">{{ role.principalId }} · {{ role.state }} · {{ role.expiresAt ?? '无绝对到期时间' }}</li></ul></details>
    </div>
    <div v-if="managed || selected || executionReference" class="resource-tabs" role="group" aria-label="服务器管理分区"><button v-for="tab in sections" :key="tab.key" type="button" :class="{ 'is-active': section === tab.key }" :aria-pressed="section === tab.key" @click="section = tab.key">{{ tab.label }}</button></div>
    <ServerLifecyclePanel v-if="checked && section === 'lifecycle'" :key="`lifecycle:${checked.serverId}:${checked.revision}`" :checked="checked" :platform="platform" @changed="lifecycleChanged" @invalidated="lifecycleInvalidated" />
    <GameExecutionState v-if="executionReference && (execution || section === 'lifecycle')" :key="`${executionReference.kind}:${executionReference.reference}`" :checked="executionReference" />
    <ServerDeletionPanel v-if="platform && section === 'lifecycle'" />
    <p v-if="checked?.state === 'ARCHIVED'">服务器已归档，普通配置与新增／延长白名单不可用；封禁与申诉治理继续。恢复后须另行检查规则与运行状态并明确开放申请入口。</p>
    <form v-if="selected && section === 'settings' && (!checked || checked.state === 'ACTIVE')" class="entry-confirm" @submit.prevent="save">
      <p v-if="!checked">服务器版本尚未确认，不能提交。请明确重新读取。</p>
      <label for="server-operation">服务器配置操作</label>
      <select id="server-operation" v-model="operation" :disabled="busy"><option value="PROFILE">修改名称与简介</option><option value="RULES">发布新规则版本</option><option value="LINKS">替换资源链接</option><option value="INTAKE">切换申请入口</option><option v-if="platform" value="ASSIGN">任命固定服务器管理员</option><option v-if="platform" value="REVOKE">撤销固定服务器管理员</option></select>
      <template v-if="operation === 'PROFILE'"><label for="server-name">服务器名称（1–64字符）</label><input id="server-name" v-model="name" :disabled="busy" autocomplete="off" /><label for="server-summary">服务器简介（可选，500字符）</label><textarea id="server-summary" v-model="summary" :disabled="busy" rows="3" /></template>
      <template v-else-if="operation === 'RULES'"><label for="server-rules">新规则正文（纯文本，10000字符）</label><textarea id="server-rules" v-model="rules" :disabled="busy" rows="8" /><p>每次正文变更发布不可变新版本。这里不替玩家接受规则。</p></template>
      <template v-else-if="operation === 'LINKS'">
        <p>最多20条名称64字符／HTTPS地址2048字符。空列表将清除现有链接；不会抓取或嵌入远程内容。</p>
        <fieldset v-for="(link, index) in links" :key="index" class="server-link-editor"><legend>资源链接 {{ index + 1 }}</legend><label :for="`server-link-label-${index}`">链接名称</label><input :id="`server-link-label-${index}`" v-model="link.label" :disabled="busy" autocomplete="off" /><label :for="`server-link-url-${index}`">HTTPS链接地址</label><input :id="`server-link-url-${index}`" v-model="link.url" :disabled="busy" type="url" autocomplete="off" /><button class="button secondary" type="button" :disabled="busy" @click="links.splice(index, 1)">移除链接 {{ index + 1 }}</button></fieldset>
        <button class="button secondary" type="button" :disabled="busy || links.length >= 20" @click="links.push({ label: '', url: '' })">添加资源链接</button>
      </template>
      <template v-else-if="operation === 'INTAKE'"><label for="server-intake">新的申请入口</label><select id="server-intake" v-model="intake" :disabled="busy"><option value="PAUSED">PAUSED · 暂停新申请</option><option value="OPEN">OPEN · 开放新申请</option></select><p>开放前必须已有当前规则。暂停不关闭待处理申请，也不代表归档。</p><label for="server-intake-reason">申请入口切换原因</label><input id="server-intake-reason" v-model="reason" :disabled="busy" autocomplete="off" /></template>
      <template v-else>
        <p>仅普通平台管理员可任免。目标必须是已知且当前合资格的成员；此角色不可委派。提交时检查当前登录会话最近15分钟密码证据。</p>
        <template v-if="operation === 'ASSIGN'"><label for="server-role-principal">目标 LAS LOG 主体引用</label><input id="server-role-principal" v-model="principal" :disabled="busy" autocomplete="off" /><label for="server-role-expiry">绝对到期时间（可选，UTC Z）</label><input id="server-role-expiry" v-model="expires" :disabled="busy" autocomplete="off" aria-describedby="server-expiry-help" /><p id="server-expiry-help">例如 2027-01-01T00:00:00Z。留空为无绝对期限；暂停、撤销、成员降级仍会限制权限。</p></template>
        <template v-else><label for="server-role-assignment">撤销的当前管理员记录</label><select id="server-role-assignment" v-model="assignment" :disabled="busy"><option value="">请选择</option><option v-for="role in roles.filter(row => row.state === 'ACTIVE')" :key="role.assignmentId" :value="role.assignmentId">{{ role.principalId }} · {{ role.assignmentId }}</option></select></template>
        <label for="server-role-reason">管理员任免原因（最多512字符）</label><input id="server-role-reason" v-model="reason" :disabled="busy" autocomplete="off" />
      </template>
      <p v-if="!validDraft">请检查当前动作的字段、长度、安全链接、已知目标与有效期。</p>
      <label class="checkbox-label"><input v-model="confirmed" type="checkbox" :disabled="busy || !checked || !validDraft" />确认将所选操作提交到已检查的服务器与版本。</label>
      <button class="button primary" :disabled="busy || !checked || checked.state !== 'ACTIVE' || !confirmed || !validDraft">{{ risky ? '明确提交服务器管理员变更' : '明确保存服务器配置' }}</button>
    </form>
    <p v-if="busy" role="status">正在确认服务器状态或提交，请等待。</p><p v-if="error" role="alert" class="caption">{{ error }}</p><p v-if="message" role="status" class="caption">{{ message }}</p>
    <WhitelistReviewPanel v-if="checked?.state === 'ACTIVE' && section === 'review'" :server-ref="checked.serverId" />
    <EntitlementGovernancePanel v-if="checked?.state === 'ACTIVE' && section === 'entitlements'" :key="`${checked.serverId}:${checked.revision}`" :server-ref="checked.serverId" @changed="entitlementChanged" />
    <WhitelistCooldownPanel v-if="checked?.state === 'ACTIVE' && platform && section === 'entitlements'" :key="`cooldown:${checked.serverId}:${checked.revision}`" :server-ref="checked.serverId" @changed="cooldownChanged" />
    <BanManagementPanel v-if="checked && section === 'bans'" :key="`ban:${checked.serverId}:${checked.revision}`" :server-ref="checked.serverId" @execution="execution = $event" @changed="banChanged" />
    <MinecraftConnectionPanel v-if="checked && section === 'connections'" :key="`connections:${checked.serverId}`" :server-id="checked.serverId" />
    <p class="caption">上述提交确认领域记录；游戏执行通过单独状态检查确认，pending 不表示玩家已断开。永久删除另由受控执行者与独立台账完成。</p>
  </section>
</template>

<style scoped>
.server-management {
  min-width: 0;
  overflow-wrap: anywhere;
}
.server-section { margin-block: 24px; }

.server-section > summary, .server-management details > summary {
  min-height: 44px;
  cursor: pointer;
}
.server-text { white-space: pre-wrap; }

.server-links, .server-role-list {
  display: grid;
  gap: 12px;
  padding-left: 20px;
}

.server-links a {
  display: inline-block;
  min-height: 44px;
  text-decoration: underline;
}

.server-link-editor {
  display: grid;
  gap: 12px;
  min-width: 0;
  margin: 0;
  padding: 16px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
}
</style>
