<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import {
  changeServerIntake,
  changeServerRole,
  createServer,
  editServer,
  editServerPresentation,
  fetchManagedServers,
  fetchServer,
  fetchServerRoles,
} from '~/utils/servers'
import type { ManagedServerDetail, ManagedServers, ServerDetail, ServerLink, ServerPresentationSettings, ServerRole } from '~/utils/servers'
import type { LifecycleResult } from '~/utils/server-lifecycle'
import type { ExecutionReference } from '~/utils/game-execution'

const props = withDefaults(defineProps<{ initialServer?: string, initialAssignment?: string }>(), { initialServer: '', initialAssignment: '' })
const session = useSession()
const managed = shallowRef<ManagedServers | null>(null)
const checked = shallowRef<ManagedServerDetail | null>(null)
const roles = shallowRef<ServerRole[]>([])
const selected = ref('')
const creation = useServerCreation()
const { name: createName, summary: createSummary, confirmed: createConfirmed, valid: validCreate } = creation
const { busy, error, run, reset } = usePanelRequest()
const editorVersion = ref(0)
const message = ref('')
const execution = shallowRef<ExecutionReference | null>(null)
const section = ref<'settings' | 'review' | 'entitlements' | 'bans' | 'appeals' | 'lifecycle' | 'connections'>('settings')
const sections = [
  { key: 'settings', label: '配置与管理员' },
  { key: 'review', label: '申请审核' },
  { key: 'entitlements', label: '权益与冷却' },
  { key: 'bans', label: '封禁' },
  { key: 'appeals', label: '申诉' },
  { key: 'connections', label: '连接记录' },
  { key: 'lifecycle', label: '生命周期' },
] as const
const executionReference = computed<ExecutionReference | null>(
  () => execution.value ?? (checked.value ? { kind: 'SERVER', reference: checked.value.serverId } : null),
)
let live = true
const platform = computed(() => managed.value?.platformAdministrator === true)

function invalidate() {
  checked.value = null
  roles.value = []
  createConfirmed.value = false
}

function failure(value: unknown) {
  if (!live) return
  invalidate()
  managed.value = null
  execution.value = null
  const code = value instanceof ApiFailure ? value.code : null
  if (
    [
      'SSO_ACCESS_DENIED',
      'SESSION_EXPIRED',
      'PLATFORM_ACCESS_SUSPENDED',
      'ACCESS_DENIED',
      'RESOURCE_NOT_FOUND',
    ].includes(code ?? '')
  )
    clearDrafts()
  error.value =
    code === 'VERSION_CONFLICT'
      ? '服务器或权限已变化，草稿未保存。请明确重读管理列表与详情，再检查提交；不会自动重试。'
      : code === 'RECENT_AUTHENTICATION_REQUIRED'
        ? '当前登录会话需要近期密码确认。完成密码确认后，明确重读列表与详情，再检查提交。'
        : '服务器管理状态暂时无法确认。请检查会话、作用域与服务后明确重读；不会自动重试。'
}

function clearDrafts() {
  editorVersion.value++
  creation.reset()
}

function entitlementChanged() {
  invalidate()
  message.value = '权益已明确延长，原授予与申请历史保持不变。请重新读取服务器与权益详情。'
}

function cooldownChanged() {
  invalidate()
  message.value =
    '已检查的精确冷却来源已提前结束，后续新增冷却仍有效。请重新读取服务器和本人申请状态；此操作未授予白名单。'
}

function lifecycleChanged(result: LifecycleResult) {
  invalidate()
  managed.value = null
  execution.value = { kind: 'SERVER', reference: result.serverId, initialState: result.executionState }
  message.value = `服务器生命周期已确认：${result.state}，${result.changed ? `本次关闭${result.closedApplications}份待审申请` : '当前状态未变更'}，未新增申请冷却。申请入口${result.intake}；邮件渠道不可用、未发送或排队。请重新读取列表与详情，本地结果不是游戏执行回执。`
}

function lifecycleInvalidated(message: string) {
  invalidate()
  managed.value = null
  error.value = message
}

function request<T>(load: () => Promise<T>, apply: (value: T) => void) {
  if (!live || busy.value) return
  message.value = ''
  return run(load, apply, failure)
}

function loadList() {
  if (busy.value) return
  invalidate()
  managed.value = null
  return request(fetchManagedServers, result => {
    managed.value = result
    if (!result.items.some(row => row.serverId === selected.value)) selected.value = ''
  })
}

function loadDetail() {
  const id = selected.value
  if (busy.value || !managed.value?.items.some(row => row.serverId === id)) return
  invalidate()
  return request(async () => {
    const detail = await fetchServer(id)
    if (!live || id !== selected.value) return null
    return { detail, assignments: await fetchServerRoles(id) }
  }, result => {
    if (!result || id !== selected.value) return
    checked.value = result.detail
    roles.value = result.assignments
  })
}

function create() {
  if (busy.value || !platform.value) return
  const draft = creation.prepare()
  if (!draft) return
  return request(() => createServer(draft.name, draft.summary, draft.key), result => {
    invalidate()
    managed.value = null
    creation.reset()
    message.value = `服务器配置已${result.repeated ? '确认先前提交' : '创建'}：${result.serverId}。申请入口保持暂停；请明确重读列表。`
  })
}

function saveRole(principal: string, expires: string, reason: string, assignment: string | null) {
  const current = checked.value
  if (!platform.value || current?.state !== 'ACTIVE') return
  return request(() => changeServerRole(current, principal, expires, reason, assignment), () => {
    invalidate()
    message.value = '服务器管理员变更已提交，请明确重读详情与作用域记录。'
  })
}

function saveIntake(intake: ServerDetail['intake'], reason: string) {
  const current = checked.value
  if (current?.state !== 'ACTIVE') return
  return request(() => changeServerIntake(current, intake, reason), result => {
    checked.value = result
    message.value = '申请入口已确认。暂停只阻止新申请，不关闭已有待处理申请。'
  })
}

function saveEdit(operation: 'PROFILE' | 'RULES' | 'LINKS', name: string, summary: string, rules: string, links: ServerLink[]) {
  const current = checked.value
  if (current?.state !== 'ACTIVE') return
  return request(() => editServer(current, operation, name, summary, rules, links), result => {
    checked.value = result
    message.value =
      result.revision === current.revision
        ? '输入未发生变化，已确认当前服务器版本。'
        : '服务器配置已保存，游戏资格与申请入口未改变。'
  })
}

function savePresentation(settings: ServerPresentationSettings) {
  const current = checked.value
  if (current?.state !== 'ACTIVE') return
  return request(() => editServerPresentation(current, settings), result => {
    checked.value = result
    message.value = result.revision === current.revision
      ? '输入未发生变化，已确认当前服务器版本。'
      : '服务器展示设置已保存，游戏资格与网关配置未改变。'
  })
}

watch(
  selected,
  () => {
    invalidate()
    execution.value = null
    clearDrafts()
    message.value = ''
    section.value = 'settings'
  },
  { flush: 'sync' },
)
watch(
  () => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null),
  () => {
    live = false
    reset()
    invalidate()
    execution.value = null
    managed.value = null
    clearDrafts()
  },
  { flush: 'sync' },
)
onMounted(async () => {
  if (!props.initialServer) return
  await loadList()
  if (!live || !managed.value?.items.some(row => row.serverId === props.initialServer)) {
    if (live && !error.value) error.value = '当前管理范围中没有此服务器。'
    return
  }
  selected.value = props.initialServer
  await loadDetail()
})
onBeforeUnmount(() => {
  live = false
  invalidate()
  managed.value = null
  clearDrafts()
})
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
      <select id="server-selection" v-model="selected" :disabled="busy">
        <option value="">请选择</option>
        <option
          v-for="row in managed.items"
          :key="row.serverId"
          :value="row.serverId"
        >{{ row.name }} · {{ row.serverId }}</option>
      </select>
      <button class="button secondary" :disabled="busy || !selected">明确读取服务器详情</button>
    </form>
    <details v-if="platform" class="server-section">
      <summary>创建服务器配置</summary>
      <form class="entry-confirm" @submit.prevent="create">
        <p>仅创建 ACTIVE 配置，申请入口保持 PAUSED；不会自动任命管理员。提交时检查当前登录会话最近15分钟的密码证据。</p>
        <label for="server-create-name">新服务器名称（1–64字符）</label>
        <input id="server-create-name" v-model="createName" :disabled="busy" autocomplete="off" required />
        <label for="server-create-summary">新服务器简介（可选，500字符）</label>
        <textarea id="server-create-summary" v-model="createSummary" :disabled="busy" rows="3" />
        <p v-if="!validCreate">请按 Unicode 码点检查名称与简介长度，不得输入控制字符。</p>
        <label class="checkbox-label">
          <input v-model="createConfirmed" type="checkbox" :disabled="busy || !validCreate" />确认创建这项服务器配置。</label>
        <button class="button primary" :disabled="busy || !createConfirmed || !validCreate">明确创建服务器</button>
      </form>
    </details>
    <div v-if="checked" class="entry-confirm">
      <p>服务器引用：{{ checked.serverId }} · 已检查版本 {{ checked.revision }}</p>
      <p>状态：{{ checked.state }} · 申请入口：{{ checked.intake }}（{{ checked.intake === 'OPEN' ? '开放' : '暂停' }}）</p>
      <p>已保存名称：{{ checked.name }}</p>
      <p class="server-text">已保存简介：{{ checked.summary ?? '未设置' }}</p>
      <p class="server-text">已保存连接地址设置：{{ checked.presentation.connectionAddressOverride ?? '继承平台默认地址' }}</p>
      <details>
        <summary>已发布纯文本规则（版本 {{ checked.rulesVersion }}）</summary>
        <p class="server-text">{{ checked.rules ?? '尚未发布' }}</p>
      </details>
      <ul v-if="checked.links.length" class="server-links">
        <li v-for="(link, index) in checked.links" :key="index">
          <a :href="link.url" target="_blank" rel="noopener noreferrer">{{ link.label }}（外部 HTTPS 链接）</a>
        </li>
      </ul>
      <details>
        <summary>已检查的服务器管理员记录（{{ roles.length }}项）</summary>
        <ul class="server-role-list">
          <li
            v-for="role in roles"
            :key="role.assignmentId"
          >{{ role.principalId }} · {{ role.state }} · {{ role.expiresAt ?? '无绝对到期时间' }}</li>
        </ul>
      </details>
    </div>
    <div v-if="managed || selected || executionReference" class="resource-tabs" role="group" aria-label="服务器管理分区">
      <button
        v-for="tab in sections.filter(item => checked?.state !== 'ARCHIVED' || (item.key !== 'review' && item.key !== 'entitlements'))"
        :key="tab.key"
        type="button"
        :class="{ 'is-active': section === tab.key }"
        :aria-pressed="section === tab.key"
        @click="section = tab.key"
      >{{ tab.label }}</button>
    </div>
    <ServerLifecyclePanel
      v-if="checked && section === 'lifecycle'"
      :key="`lifecycle:${checked.serverId}:${checked.revision}`"
      :checked="checked"
      :platform="platform"
      @changed="lifecycleChanged"
      @invalidated="lifecycleInvalidated"
    />
    <GameExecutionState
      v-if="executionReference && (execution || section === 'lifecycle')"
      :key="`${executionReference.kind}:${executionReference.reference}`"
      :checked="executionReference"
      :section="section"
    />
    <ServerDeletionPanel v-if="platform && section === 'lifecycle'" />
    <p v-if="checked?.state === 'ARCHIVED'">服务器已归档，普通配置与新增／延长白名单不可用；封禁与申诉治理继续。恢复后须另行检查规则与运行状态并明确开放申请入口。</p>
    <ServerSettingsForm
      v-if="selected && (!checked || checked.state === 'ACTIVE')"
      :key="editorVersion"
      :visible="section === 'settings'"
      :checked="checked"
      :roles="roles"
      :initial-assignment="selected === initialServer ? initialAssignment : ''"
      :platform="platform"
      :busy="busy"
      @edited="message = ''"
      @presentation="savePresentation"
      @role="saveRole"
      @intake="saveIntake"
      @edit="saveEdit"
    />
    <p v-if="busy" role="status">正在确认服务器状态或提交，请等待。</p>
    <p v-if="error" role="alert" class="caption">{{ error }}</p>
    <p v-if="message" role="status" class="caption">{{ message }}</p>
    <ServerQueuePanel v-if="checked?.state === 'ACTIVE' && section === 'review'" view="applications" title="申请审核" :fixed-server="checked.serverId" />
    <ServerQueuePanel v-if="checked?.state === 'ACTIVE' && section === 'entitlements'" view="entitlements" title="当前有效白名单权益" :fixed-server="checked.serverId" />
    <EntitlementGovernancePanel
      v-if="checked?.state === 'ACTIVE' && section === 'entitlements'"
      :key="`${checked.serverId}:${checked.revision}`"
      :server-ref="checked.serverId"
      @changed="entitlementChanged"
    />
    <WhitelistCooldownPanel
      v-if="checked?.state === 'ACTIVE' && platform && section === 'entitlements'"
      :key="`cooldown:${checked.serverId}:${checked.revision}`"
      :server-ref="checked.serverId"
      @changed="cooldownChanged"
    />
    <ServerQueuePanel v-if="checked && section === 'bans'" view="bans" title="服务器封禁" :fixed-server="checked.serverId" />
    <ServerQueuePanel v-if="checked && section === 'appeals'" view="appeals" title="服务器封禁申诉" :fixed-server="checked.serverId" />
    <MinecraftConnectionPanel
      v-if="checked && section === 'connections'"
      :key="`connections:${checked.serverId}`"
      :server-id="checked.serverId"
    />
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
</style>
