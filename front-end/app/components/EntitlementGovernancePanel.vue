<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import {
  endEntitlement,
  fetchEntitlementDetail,
  fetchGovernanceTarget,
  governanceReason,
  grantEntitlement,
} from '~/utils/entitlement-governance'
import type { EntitlementDetail, GovernanceTarget, GameExecutionState } from '~/utils/entitlement-governance'
import { extendEntitlement, laterExpiry } from '~/utils/extension-cooldown'
import { personName } from '~/utils/known-principals'
import type { KnownPrincipal } from '~/utils/known-principals'

const props = withDefaults(defineProps<{ serverRef: string, focusPrincipal?: string }>(), { focusPrincipal: '' })
const emit = defineEmits<{ changed: [] }>()
const session = useSession()
const principal = ref(props.focusPrincipal)
const operation = ref<'GRANT' | 'REMOVE' | 'EXTEND'>(props.focusPrincipal ? 'EXTEND' : 'GRANT')
const selectedPerson = shallowRef<KnownPrincipal | null>(null)
const target = shallowRef<GovernanceTarget | null>(null)
const detail = shallowRef<EntitlementDetail | null>(null)
const entitlement = ref('')
const reason = ref('')
const expires = ref('')
const confirmed = ref(false)
const indefinite = ref(false)
const executionState = ref<GameExecutionState>()
const busy = ref(false)
const error = ref('')
const message = ref('')
let live = true
let generation = 0
let key: string | null = null
const valid = computed(() => {
  try {
    governanceReason(reason.value)
    if (operation.value === 'REMOVE' || (operation.value === 'EXTEND' && indefinite.value)) return true
    if (!expires.value) return operation.value === 'GRANT'
    return (
      /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(expires.value) &&
      Number.isFinite(Date.parse(expires.value)) &&
      Date.parse(expires.value) > Date.now() &&
      (operation.value !== 'EXTEND' ||
        (!!detail.value?.expiresAt && laterExpiry(expires.value, detail.value.expiresAt)))
    )
  } catch {
    return false
  }
})
const eligible = computed(
  () =>
    !!target.value &&
    (target.value.member || target.value.visitorQualified) &&
    !target.value.suspended &&
    !target.value.terminal &&
    !target.value.pendingApplicationId,
)
const ready = computed(
  () =>
    !!target.value &&
    (operation.value === 'GRANT'
      ? eligible.value
      : detail.value?.state === 'ACTIVE' &&
        (operation.value !== 'EXTEND' ||
          (!!detail.value.expiresAt && Date.parse(detail.value.expiresAt) > Date.now()))),
)

const impact = useOperationImpact(() => {
  const row = detail.value
  if (operation.value !== 'REMOVE' || !ready.value || !row) return null
  return {
    action: 'SERVER_ENTITLEMENT_REMOVE', scopeId: row.serverId, targetId: row.entitlementId,
    versions: [row.revision], intent: reason.value,
  }
}, () => { confirmed.value = false })

function clearConfirmation() {
  confirmed.value = false
  key = null
  message.value = ''
}

function invalidate() {
  generation++
  target.value = null
  detail.value = null
  executionState.value = undefined
  clearConfirmation()
}

function clearSelection() {
  selectedPerson.value = null
  principal.value = ''
  invalidate()
}

function selectPerson(person: KnownPrincipal) {
  selectedPerson.value = person
  principal.value = person.principalId
  invalidate()
}

function failure(value: unknown) {
  invalidate()
  const code = value instanceof ApiFailure ? value.code : null
  error.value =
    code === 'RECENT_AUTHENTICATION_REQUIRED'
      ? '行政移除需要当前浏览器登录最近15分钟的密码证据。完成密码认证后，重新检查目标与权益，再明确提交；不会自动执行。'
      : code === 'SERVER_BANNED'
        ? '目标当前被此服务器封禁，不能直接授予或延长权益；请重新检查封禁状态。'
        : [
              'VERSION_CONFLICT',
              'STATE_CONFLICT',
              'IDEMPOTENCY_CONFLICT',
              'APPLICATION_ALREADY_PENDING',
              'WHITELIST_ENTITLEMENT_EXISTS',
            ].includes(code ?? '')
          ? '目标、版本、待处理申请或权益状态已变化。请重新检查目标与权益；不会自动重试。'
          : '权益管理状态暂时无法确认。请检查会话、当前管理作用域与服务，再明确重新检查。'
  if (
    [
      'ACCESS_DENIED',
      'PLATFORM_ACCESS_SUSPENDED',
      'SSO_ACCESS_DENIED',
      'SESSION_EXPIRED',
      'RESOURCE_NOT_FOUND',
    ].includes(code ?? '')
  ) {
    reason.value = ''
    expires.value = ''
  }
}

async function inspectTarget() {
  if (busy.value || !principal.value.trim()) return
  invalidate()
  const current = generation
  busy.value = true
  error.value = ''
  try {
    const result = await fetchGovernanceTarget(props.serverRef, principal.value.trim())
    if (live && current === generation) target.value = result
  } catch (value) {
    if (live && current === generation) failure(value)
  } finally {
    if (live) busy.value = false
  }
}

async function inspectEntitlement() {
  if (busy.value || !target.value?.entitlements.some(row => row.entitlementId === entitlement.value)) return
  detail.value = null
  executionState.value = undefined
  clearConfirmation()
  const current = generation
  const owner = target.value.principalId
  busy.value = true
  error.value = ''
  try {
    const result = await fetchEntitlementDetail(props.serverRef, entitlement.value)
    if (result.principalId !== owner) throw new Error('Wrong holder')
    if (live && current === generation) detail.value = result
  } catch (value) {
    if (live && current === generation) failure(value)
  } finally {
    if (live) busy.value = false
  }
}

async function submit() {
  if (busy.value || !ready.value || !valid.value || !confirmed.value || !target.value) return
  if (operation.value === 'REMOVE' && (!await impact.verify() || !confirmed.value)) return
  if (!target.value) return
  const current = generation
  const checked = target.value
  const checkedDetail = detail.value
  busy.value = true
  error.value = ''
  message.value = ''
  try {
    if (operation.value === 'GRANT') {
      key ??= crypto.randomUUID()
      const result = await grantEntitlement(props.serverRef, checked, reason.value, expires.value, key)
      if (!live || current !== generation) return
      invalidate()
      message.value = `${result.repeated ? '原始直接授予已确认，未重新授予或续期' : checked.member ? '独立成员权益已直接授予' : '独立访客权益已直接授予'}：${result.entitlementId}。请重新检查目标；授予不替持有人接受规则，也不是游戏执行回执。`
    } else if (operation.value === 'EXTEND' && checkedDetail) {
      await extendEntitlement(checkedDetail, indefinite.value ? null : expires.value, reason.value)
      if (!live || current !== generation) return
      invalidate()
      emit('changed')
    } else if (checkedDetail) {
      const result = await endEntitlement(checkedDetail, 'remove', reason.value)
      if (!live || current !== generation) return
      invalidate()
      detail.value = result
      executionState.value = result.executionState
      message.value =
        result.state === 'ADMINISTRATIVE_REMOVAL'
          ? '行政移除已确认，同服务器重新申请冷却7天。原批准结果与来源历史保持不变；邮件渠道不可用，没有发送邮件。请重新检查后再操作。'
          : `实际结果：${result.state}，资格或期限已先结束，未执行行政移除、不新增冷却。请重新检查。`
    }
  } catch (value) {
    if (live && current === generation) failure(value)
  } finally {
    if (live) {
      busy.value = false
      confirmed.value = false
    }
  }
}

watch(
  principal,
  () => {
    invalidate()
    entitlement.value = ''
    error.value = ''
  },
  { flush: 'sync' },
)
watch(
  operation,
  (next, previous) => {
    if (next === 'GRANT' || previous === 'GRANT') clearSelection()
    detail.value = null
    executionState.value = undefined
    indefinite.value = false
    expires.value = ''
    clearConfirmation()
    error.value = ''
  },
  { flush: 'sync' },
)
watch(
  entitlement,
  () => {
    detail.value = null
    executionState.value = undefined
    clearConfirmation()
  },
  { flush: 'sync' },
)
watch([reason, expires, indefinite], clearConfirmation, { flush: 'sync' })
watch(
  () => props.serverRef,
  () => {
    clearSelection()
    entitlement.value = ''
    reason.value = ''
    expires.value = ''
  },
  { flush: 'sync' },
)
watch(
  () => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null),
  () => {
    live = false
    invalidate()
    reason.value = ''
    expires.value = ''
  },
  { flush: 'sync' },
)
onMounted(() => { if (props.focusPrincipal) void inspectTarget() })
onBeforeUnmount(() => {
  live = false
  invalidate()
  reason.value = ''
  expires.value = ''
})
</script>

<template>
  <section
    class="entry-panel entitlement-governance"
    aria-labelledby="entitlement-governance-heading"
    :aria-busy="busy"
  >
    <h3 id="entitlement-governance-heading">白名单权益管理</h3>
    <p>直接授予无需额外密码，必填理由；不绕过待处理申请，不替持有人接受规则。访客须已有独立服务器资格，服务器管理员不能通过授予创建或扩大资格。</p>
    <form v-if="operation !== 'GRANT'" class="entry-form" @submit.prevent="inspectTarget">
      <label for="entitlement-target">权益目标 LAS LOG 主体引用</label>
      <input id="entitlement-target" v-model="principal" :disabled="busy" :readonly="!!focusPrincipal" autocomplete="off" required />
      <button class="button secondary" :disabled="busy || !principal.trim()">明确检查权益目标</button>
    </form>
    <label for="entitlement-operation">权益管理操作</label>
    <select id="entitlement-operation" v-model="operation" class="governance-selection" :disabled="busy">
      <option v-if="!focusPrincipal" value="GRANT">直接授予独立权益</option>
      <option value="REMOVE">行政移除指定权益</option>
      <option value="EXTEND">直接延长有效定期权益</option>
    </select>
    <KnownPrincipalPicker
      v-if="operation === 'GRANT'"
      :server-id="serverRef"
      :disabled="busy"
      @invalidated="clearSelection"
      @selected="selectPerson"
    />
    <div v-if="operation === 'GRANT' && selectedPerson" class="entry-confirm">
      <p>已选权益目标：{{ personName(selectedPerson) }}<template v-if="selectedPerson.displayName && selectedPerson.handle"> · @{{ selectedPerson.handle }}</template>
      </p>
      <button class="button secondary" :disabled="busy" @click="inspectTarget">检查目标与当前权益</button>
    </div>
    <div v-if="target" class="entry-confirm">
      <p>已检查目标：{{ personName(target.person) }}<template v-if="target.person?.displayName && target.person.handle"> · @{{ target.person.handle }}</template> · 服务器版本 {{ target.serverRevision }}</p>
      <p>成员 {{ target.member ? '是' : '否' }} · 暂停 {{ target.suspended ? '是' : '否' }} · 终止 {{ target.terminal ? '是' : '否' }}</p>
      <p v-if="target.pendingApplicationId">有待处理申请：{{ target.pendingApplicationId }}，不能直接授予。</p>
      <p v-if="operation === 'GRANT' && !eligible">当前快照不满足直接授予条件。请处理已有申请／权益或检查目标资格。</p>
      <form v-if="operation !== 'GRANT'" class="entry-form" @submit.prevent="inspectEntitlement">
        <label for="entitlement-selection">目标的权益记录</label>
        <select id="entitlement-selection" v-model="entitlement" :disabled="busy">
          <option value="">请选择</option>
          <option
            v-for="row in target.entitlements"
            :key="row.entitlementId"
            :value="row.entitlementId"
          >{{ row.state }} · {{ row.source }} · {{ row.expiresAt ?? '无限期' }} · {{ row.entitlementId }}</option>
        </select>
        <p v-if="!target.entitlements.length">该目标没有此服务器的权益记录。</p>
        <button class="button secondary" :disabled="busy || !entitlement">明确检查指定权益详情</button>
      </form>
    </div>
    <p v-if="target">独立访客资格：{{ target.visitorQualified ? '当前存在支持' : '当前无支持' }}。此快照不是执行许可；命令会再次检查。</p>
    <EntitlementSupportFacts v-if="target" :support="target.support" />
    <p>直接授予会新增一份独立来源，不覆盖、缩短或续期其他来源。行政移除只结束精确选中的一份；其他有效来源仍可继续支持，禁止主体入服应使用封禁。</p>
    <div v-if="detail" class="entry-confirm">
      <EntitlementFacts :detail="detail" />
      <EntitlementExtensionHistory
        :key="`${detail.entitlementId}:${detail.revision}`"
        :server-ref="detail.serverId"
        :entitlement-ref="detail.entitlementId"
        :own="false"
      />
    </div>
    <EntitlementExecutionState
      v-if="detail && detail.state !== 'ACTIVE'"
      :key="detail.entitlementId"
      :server-ref="detail.serverId"
      :entitlement-ref="detail.entitlementId"
      :own="false"
      :initial-state="executionState"
    />
    <form v-if="target" class="entry-form" @submit.prevent="submit">
      <label for="entitlement-reason">{{ operation === 'GRANT' ? '直接授予理由' : operation === 'EXTEND' ? '直接延长理由' : '行政移除理由' }}（必填，最多512字符）</label>
      <input
        id="entitlement-reason"
        v-model="reason"
        :disabled="busy"
        autocomplete="off"
        aria-describedby="entitlement-reason-help"
      />
      <p id="entitlement-reason-help">单行纯文本；自授同样需要理由，实际操作人由服务端确认。</p>
      <template v-if="operation === 'GRANT'">
        <label for="entitlement-expiry">直接授予到期时间（可选，UTC Z）</label>
        <input id="entitlement-expiry" v-model="expires" :disabled="busy" autocomplete="off" />
        <p>留空为无绝对期限，例如 2027-01-01T00:00:00Z。终态记录不会复活。</p>
      </template>
      <template v-else-if="operation === 'EXTEND'">
        <p>只延长当前有效定期权益，无需额外密码。原到期：{{ detail?.expiresAt ?? '尚未检查或已无限期' }}。不会复活终态或替持有人接受规则。</p>
        <label class="checkbox-label">
          <input v-model="indefinite" type="checkbox" :disabled="busy" />明确将定期权益改为无限期。</label>
        <template v-if="!indefinite">
          <label for="entitlement-extension-expiry">延长后的到期时间（UTC Z，须晚于原到期）</label>
          <input id="entitlement-extension-expiry" v-model="expires" :disabled="busy" autocomplete="off" />
        </template>
      </template>
      <template v-else>
        <p class="governance-warning">行政移除不是封禁。提交须当前登录最近15分钟密码证据，认证返回后须重新检查并明确提交。</p>
        <OperationImpact
          v-if="ready"
          inspectable
          :items="impact.reading.value?.items"
          :status="impact.status.value"
          :pending="impact.pending.value"
          :disabled="busy || !valid"
          @inspect="impact.inspect"
        />
      </template>
      <p v-if="reason && !valid" role="alert">请检查理由长度、纯文本格式和未来 UTC 到期时间。</p>
      <label class="checkbox-label">
        <input v-model="confirmed" type="checkbox" :disabled="busy || !ready || !valid || (operation === 'REMOVE' && (!impact.ready.value || impact.pending.value))" />确认将此权益动作提交到已检查的目标、服务器与精确版本。</label>
      <button
        class="button"
        :class="operation === 'REMOVE' ? 'secondary' : 'primary'"
        :disabled="busy || !ready || !valid || !confirmed || impact.pending.value"
      >{{ operation === 'GRANT' ? target.member ? '明确直接授予成员权益' : '明确直接授予访客权益' : operation === 'EXTEND' ? '明确直接延长指定权益' : '明确行政移除指定权益' }}</button>
    </form>
    <p v-if="busy" role="status">正在确认权益管理权限与当前状态。</p>
    <p v-if="error" role="alert" class="caption">{{ error }}</p>
    <p v-if="message" role="status" class="caption">{{ message }}</p>
  </section>
</template>

<style scoped>
.entitlement-governance {
  min-width: 0;
  overflow-wrap: anywhere;
}

.governance-selection {
  width: 100%;
  min-width: 0;
  min-height: 44px;
  padding: 10px 12px;
  margin-block: 12px 20px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: var(--color-surface);
  color: var(--color-foreground);
  font: inherit;
}

.governance-selection:focus-visible {
  outline: 3px solid var(--color-focus);
  outline-offset: 3px;
}

.governance-warning {
  padding: 16px;
  border-left: 3px solid var(--color-warning);
  background: var(--color-warning-soft);
  color: var(--color-warning);
}
</style>
