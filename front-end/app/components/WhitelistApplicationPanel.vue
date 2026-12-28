<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { normalizeServerText } from '~/utils/servers'
import {
  fetchApplication,
  fetchOwnApplications,
  submitApplication,
  submitRenewal,
  withdrawApplication,
} from '~/utils/whitelist-applications'
import type { ApplicationDetail, OwnApplications } from '~/utils/whitelist-applications'
import type { CheckedServerRules } from '~/utils/server-rules'

const props = defineProps<{ checkedRules: CheckedServerRules | null; serverRef: string; focused?: boolean; targetApplication?: string }>()
const emit = defineEmits<{
  reloadRules: [], submitted: [kind: 'INITIAL' | 'RENEWAL', repeated: boolean], accessChanged: []
}>()
const session = useSession()
const server = ref(props.serverRef)
const overview = shallowRef<OwnApplications | null>(null)
const detail = shallowRef<ApplicationDetail | null>(null)
const application = ref('')
const statement = ref('')
const confirmed = ref(false)
const withdrawalConfirmed = ref(false)
const kind = ref<'INITIAL' | 'RENEWAL'>('INITIAL')
const renewalSource = ref('')
const candidate = computed(() =>
  overview.value?.renewalCandidates.find(row => row.entitlementId === renewalSource.value),
)
const busy = ref(false)
const error = ref('')
const message = ref('')
let live = true
let key: string | null = null
let keyContext = ''
const showSubmission = computed(() => {
  const value = overview.value
  return !props.targetApplication && (!props.focused || (!!value && value.intake === 'OPEN' && !value.pendingApplicationId &&
    !value.cooldownUntil && (!value.activeEntitlementIds.length || value.renewalCandidates.length > 0)))
})
const validStatement = computed(() => {
  try {
    normalizeServerText(statement.value, 2000, true, true)
    return true
  } catch {
    return false
  }
})
const canSubmit = computed(() => {
  const value = overview.value
  const rules = props.checkedRules
  if (
    !value ||
    !rules ||
    value.serverId !== server.value ||
    rules.preview.serverId !== server.value ||
    rules.preview.revision !== value.serverRevision ||
    rules.preview.rulesVersion !== value.rulesVersion ||
    rules.preview.intake !== value.intake ||
    rules.acceptance.rulesVersion !== value.rulesVersion ||
    !rules.acceptance.acceptedAt ||
    value.intake !== 'OPEN' ||
    value.pendingApplicationId ||
    value.cooldownUntil
  )
    return false
  return kind.value === 'INITIAL'
    ? !value.activeEntitlementIds.length
    : !!candidate.value &&
        value.activeEntitlementIds.includes(candidate.value.entitlementId) &&
        Date.now() >= Date.parse(candidate.value.windowOpensAt) &&
        Date.now() < Date.parse(candidate.value.expiresAt)
})

function invalidate() {
  overview.value = null
  detail.value = null
  renewalSource.value = ''
  confirmed.value = false
  withdrawalConfirmed.value = false
  message.value = ''
}

function failure(value: unknown) {
  if (!live) return
  invalidate()
  const code = value instanceof ApiFailure ? value.code : null
  const labels: Record<string, string> = {
    SERVER_BANNED: '当前服务器封禁阻止初始申请或续期。请读取本人封禁与申诉状态；冷却豁免不能解除封禁。',
    APPLICATION_INTAKE_PAUSED: '服务器已暂停新申请，现有申请仍可明确撤回。',
    APPLICATION_ALREADY_PENDING: '已有一份待处理申请，请重新读取本人状态。',
    APPLICATION_COOLDOWN: '同服务器申请冷却尚未结束：撤回24小时，拒绝或行政移除7天。请重新读取截止时间。',
    WHITELIST_ENTITLEMENT_EXISTS: '已有一份有效期限内的白名单权益，不能再次提交初始申请。请读取独立权益记录。',
    CURRENT_RULES_ACCEPTANCE_REQUIRED: '请先明确读取并接受当前规则，再检查申请状态。',
    VERSION_CONFLICT: '服务器或申请版本已变化，说明草稿未提交。请重新读取规则、本人状态与详情；不会自动重试。',
    STATE_CONFLICT: '当前状态不允许操作，请明确重新读取后检查；不会自动重试。',
  }
  error.value = labels[code ?? ''] ?? '本人申请状态暂时无法确认。请检查会话与服务，明确重新读取；不会自动重试。'
  if (
    [
      'ACCESS_DENIED',
      'PLATFORM_ACCESS_SUSPENDED',
      'SSO_ACCESS_DENIED',
      'SESSION_EXPIRED',
      'RESOURCE_NOT_FOUND',
    ].includes(code ?? '')
  ) {
    statement.value = ''
    key = null
  }
}

async function load() {
  if (busy.value || !live) return
  const id = server.value.trim()
  invalidate()
  busy.value = true
  error.value = ''
  try {
    const result = await fetchOwnApplications(id)
    if (!live || id !== server.value.trim()) return
    overview.value = result
    if (props.focused) kind.value = result.activeEntitlementIds.length ? 'RENEWAL' : 'INITIAL'
    if (result.renewalCandidates.length === 1) renewalSource.value = result.renewalCandidates[0]!.entitlementId
    if (props.targetApplication) application.value = props.targetApplication
    else if (props.focused && result.pendingApplicationId) application.value = result.pendingApplicationId
  } catch (value) {
    failure(value)
  } finally {
    busy.value = false
  }
  if (live && application.value && (props.targetApplication || props.focused)) await inspect()
}

async function inspect() {
  if (busy.value || !overview.value || !application.value) return
  detail.value = null
  withdrawalConfirmed.value = false
  busy.value = true
  error.value = ''
  try {
    const result = await fetchApplication(overview.value.serverId, application.value)
    if (live) detail.value = result
  } catch (value) {
    failure(value)
  } finally {
    busy.value = false
  }
}

async function submit() {
  if (
    busy.value ||
    !canSubmit.value ||
    !confirmed.value ||
    !validStatement.value ||
    !overview.value ||
    !props.checkedRules
  )
    return
  busy.value = true
  error.value = ''
  message.value = ''
  const context = `${kind.value}:${server.value}:${candidate.value?.entitlementId}:${candidate.value?.revision}:${props.checkedRules.acceptance.rulesId}:${overview.value.rulesVersion}:${normalizeServerText(statement.value, 2000, true, true)}`
  if (!key || keyContext !== context) {
    key = crypto.randomUUID()
    keyContext = context
  }
  const submittedKind = kind.value
  try {
    const result = await (submittedKind === 'RENEWAL'
      ? submitRenewal(props.checkedRules, overview.value, statement.value, key, renewalSource.value)
      : submitApplication(props.checkedRules, overview.value, statement.value, key))
    if (!live) return
    invalidate()
    statement.value = ''
    key = null
    message.value = `${submittedKind === 'RENEWAL' ? '续期申请' : '申请'}${result.repeated ? '原始提交已确认' : '已提交'}：${result.applicationId}。提交不延长权益，也不是白名单或入服许可；请重新读取本人状态。`
    emit('submitted', submittedKind, result.repeated)
  } catch (value) {
    failure(value)
  } finally {
    busy.value = false
    confirmed.value = false
  }
}

async function withdraw() {
  if (busy.value || !detail.value || detail.value.state !== 'SUBMITTED' || !withdrawalConfirmed.value) return
  busy.value = true
  error.value = ''
  try {
    const result = await withdrawApplication(detail.value)
    if (!live) return
    invalidate()
    message.value =
      result.state === 'WITHDRAWN'
        ? '申请已撤回，原始结束时间起算24小时后可重新申请同一服务器。请重新读取本人状态。'
        : '实际结果：VISITOR_ACCESS_ENDED，最后访客支持已先结束，申请已关闭、未执行撤回，不新增冷却。请重新读取。'
    emit('accessChanged')
  } catch (value) {
    failure(value)
  } finally {
    busy.value = false
    withdrawalConfirmed.value = false
  }
}

watch(
  () => props.serverRef,
  value => {
    server.value = value
  },
  { flush: 'sync' },
)
watch(
  server,
  () => {
    invalidate()
    statement.value = ''
    application.value = ''
    key = null
    error.value = ''
  },
  { flush: 'sync' },
)
watch(
  statement,
  () => {
    confirmed.value = false
    key = null
    message.value = ''
  },
  { flush: 'sync' },
)
watch(
  kind,
  () => {
    confirmed.value = false
    key = null
    message.value = ''
  },
  { flush: 'sync' },
)
watch(
  renewalSource,
  () => {
    confirmed.value = false
    key = null
    message.value = ''
  },
  { flush: 'sync' },
)
watch(
  application,
  () => {
    detail.value = null
    withdrawalConfirmed.value = false
  },
  { flush: 'sync' },
)
watch(
  () => props.checkedRules,
  () => {
    confirmed.value = false
  },
  { flush: 'sync' },
)
watch(
  () => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null),
  () => {
    live = false
    invalidate()
    statement.value = ''
    key = null
  },
  { flush: 'sync' },
)
onMounted(() => { if (props.focused) void load() })
onBeforeUnmount(() => {
  live = false
  invalidate()
  statement.value = ''
  key = null
})
</script>

<template>
  <section class="entry-panel application-panel" aria-labelledby="own-applications-heading" :aria-busy="busy">
    <h3 id="own-applications-heading">本人白名单申请与续期</h3>
    <p>提交只建立待处理申请，不授予白名单或游戏访问。申请绑定本人账号，不需要 Minecraft UUID、联系方式或附件。</p>
    <p v-if="!focused">访客须有该服务器独立资格。最后支持结束会关闭待审访客初始／续期申请，不新增冷却；升级成员不转换旧访客权益来源。</p>
    <div v-if="focused" class="actions">
      <button type="button" class="button secondary" :disabled="busy" @click="load">刷新申请状态</button>
      <button type="button" class="button secondary" :disabled="busy" @click="emit('reloadRules')">重新检查规则与申请</button>
    </div>
    <form v-else class="entry-form" @submit.prevent="load">
      <label for="application-server">本人申请的服务器引用</label>
      <input id="application-server" v-model="server" :disabled="busy" autocomplete="off" required />
      <p>当前预览会填入引用。已有历史可用原服务器引用读取，成员降级不会重开已关闭申请。</p>
      <button class="button secondary" :disabled="busy || !server.trim()">读取本人申请状态</button>
    </form>
    <div v-if="overview" class="entry-confirm">
      <p v-if="focused && (checkedRules?.preview.revision !== overview.serverRevision || checkedRules?.preview.rulesVersion !== overview.rulesVersion || checkedRules?.preview.intake !== overview.intake)" role="alert">规则或服务器资料已变化，请重新检查规则与申请。</p>
      <p>当前申请入口：{{ overview.intake === 'OPEN' ? '开放' : '暂停新申请' }} · 当前规则 {{ overview.rulesVersion }}</p>
      <p v-if="overview.pendingApplicationId">有一份待处理申请：{{ overview.pendingApplicationId }}</p>
      <p v-if="overview.cooldownUntil">同服务器重新申请冷却至：{{ overview.cooldownUntil }}</p>
      <p v-if="overview.activeEntitlementIds.length">当前有 {{ overview.activeEntitlementIds.length }} 份有效来源支持，不能再次提交初始申请；来源汇总不是游戏侧准入回执。</p>
      <template v-if="showSubmission">
        <template v-if="overview.renewalCandidates.length">
          <label for="renewal-source">需要续期的精确权益来源</label>
          <select id="renewal-source" v-model="renewalSource" :disabled="busy">
            <option value="">请选择来源</option>
            <option
              v-for="row in overview.renewalCandidates"
              :key="row.entitlementId"
              :value="row.entitlementId"
            >{{ row.entitlementId }} · 到期 {{ row.expiresAt }}</option>
          </select>
        </template>
        <p v-if="candidate">可检查续期的原权益：{{ candidate.entitlementId }} · 权益版本 {{ candidate.revision }} · 原到期 {{ candidate.expiresAt }} · 续期窗口开始 {{ candidate.windowOpensAt }}。同服务器仍最多一份待审申请。</p>
        <label v-if="!focused" for="application-kind">本人申请类型</label>
        <select v-if="!focused" id="application-kind" v-model="kind" :disabled="busy">
          <option value="INITIAL">初始申请</option>
          <option value="RENEWAL">有效定期权益续期</option>
        </select>
        <p v-if="kind === 'RENEWAL'">仅在到期前30天且尚未到期时提交。待审不自动延期；拒绝或撤回不缩短现有期限。自然到期仍会失效，行政移除或主动放弃会关闭待审续期。</p>
        <p v-if="!canSubmit && !focused">提交前须重读当前规则并接受、检查开放入口、待处理申请、已有权益及冷却。</p>
        <p v-if="focused && !checkedRules?.acceptance.acceptedAt">请先阅读并接受当前规则，填写说明后再确认提交。</p>
        <form class="entry-form" @submit.prevent="submit">
          <label for="application-statement">申请说明（必填，最多2000字符）</label>
          <textarea id="application-statement" v-model="statement" rows="5" :disabled="busy" aria-describedby="application-statement-count" />
          <p id="application-statement-count">{{ [...statement].length }} / 2000 Unicode码点 · 提交后不可编辑，撤回会产生24小时冷却。</p>
          <p v-if="!validStatement && statement" role="alert">请检查说明的长度和纯文本格式。</p>
          <label class="checkbox-label">
            <input v-model="confirmed" type="checkbox" :disabled="busy || !canSubmit || !validStatement" />确认以本人账号、已检查的当前规则版本提交这份说明。</label>
          <button
            class="button primary"
            :disabled="busy || !canSubmit || !validStatement || !confirmed"
          >{{ kind === 'RENEWAL' ? '明确提交续期申请' : '明确提交初始申请' }}</button>
        </form>
      </template>
      <p>本人最近100份申请记录</p>
      <p v-if="!overview.items.length">本人没有申请历史。</p>
      <form v-else class="entry-form" @submit.prevent="inspect">
        <label for="application-selection">本人申请记录</label>
        <select id="application-selection" v-model="application" :disabled="busy">
          <option value="">请选择</option>
          <option
            v-for="row in overview.items"
            :key="row.applicationId"
            :value="row.applicationId"
          >{{ row.state }} · {{ row.applicationId }}</option>
        </select>
        <button class="button secondary" :disabled="busy || !application">明确读取本人申请详情</button>
      </form>
    </div>
    <div v-if="detail" class="entry-confirm">
      <p>申请 {{ detail.applicationId }} · {{ detail.state }} · 已检查版本 {{ detail.revision }}</p>
      <p v-if="detail.renewal">续期原权益 {{ detail.renewal.entitlementId }} · 提交时原到期 {{ detail.renewal.submittedExpiresAt }}</p>
      <p v-if="detail.renewalOutcome">续期原始结果：{{ detail.renewalOutcome.mode === 'EXTENDED' ? '延长原权益' : '到期后创建新权益' }} · {{ detail.renewalOutcome.entitlementId }} · 结果版本 {{ detail.renewalOutcome.revision }} · 当时批准期限 {{ detail.renewalOutcome.expiresAt ?? '无限期' }}</p>
      <p>提交时接受的规则版本 {{ detail.rulesVersion }} · {{ detail.submittedAt }}</p>
      <p class="application-statement">
        <RetainedText :text="detail.statement" :expired="detail.expiredTextFields?.includes('statement')" />
      </p>
      <p v-if="detail.endedAt">结束时间 {{ detail.endedAt }} · {{ detail.endReason }}</p>
      <div v-if="detail.review">
        <p>审核决定：{{ detail.review.decision }} · {{ detail.review.reviewedAt }}</p>
        <p v-if="detail.review.actorKind === 'SYSTEM'">SYSTEM因服务器封禁自动拒绝，封禁引用：{{ detail.review.banId }}。这不是人工审核，不会因解封重新打开。</p>
        <p v-else>审核人主体引用：{{ detail.review.reviewerPrincipalId }} · {{ detail.review.selfReview ? '自审' : '普通审核' }}</p>
        <p class="application-statement">审核意见：<RetainedText
            :text="detail.review.note"
            :expired="detail.expiredTextFields?.includes('review.note')"
            absent="无附加意见"
          />
        </p>
        <p v-if="detail.review.entitlementId">原批准权益引用：{{ detail.review.entitlementId }}。请单独读取当前权益状态，批准历史不会因到期而改写。</p>
      </div>
      <form v-if="detail.state === 'SUBMITTED'" class="entry-form" @submit.prevent="withdraw">
        <p>撤回不可撤销，同服务器需等待24小时。申请入口暂停不妨碍本人撤回；续期撤回不缩短现有权益期限。</p>
        <label class="checkbox-label">
          <input v-model="withdrawalConfirmed" type="checkbox" :disabled="busy" />确认撤回这份本人待处理申请，并接受24小时重新申请冷却。</label>
        <button class="button secondary" :disabled="busy || !withdrawalConfirmed">明确撤回本人申请</button>
      </form>
    </div>
    <p v-if="detail">提交资格来源：{{ detail.source === 'VISITOR_SELF' ? '访客独立服务器资格' : '平台成员' }}。{{ detail.endReason === 'VISITOR_ACCESS_ENDED' ? '最后访客支持已结束，旧申请不会重开；此关闭不新增冷却。' : '' }}</p>
    <OwnEntitlementPanel v-if="!focused" :key="server" :server-ref="server" @ended="invalidate" />
    <OwnBanPanel v-if="!focused" :key="`bans:${server}`" :server-ref="server" />
    <p v-if="busy" role="status">正在读取或提交本人申请，请等待。</p>
    <p v-if="error" role="alert" class="caption">{{ error }}</p>
    <p v-if="message" role="status" class="caption">{{ message }}</p>
  </section>
</template>

<style scoped>
.application-panel { overflow-wrap: anywhere; }
.application-statement { white-space: pre-wrap; }
</style>
