<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { createBan, fetchBanTarget, fetchBan, liftBan, fetchAppeal, reviewAppeal } from '~/utils/bans'
import type { BanTarget, BanDetail, AppealDetail } from '~/utils/bans'
import { governanceReason } from '~/utils/entitlement-governance'
import { normalizeServerText } from '~/utils/servers'
import type { ExecutionReference } from '~/utils/game-execution'

const props = defineProps<{
  serverRef: string
  focus: { action: 'CREATE' } | { action: 'REVIEW' | 'LIFT', id: string, principal: string, pending: boolean, self: boolean }
}>()
const emit = defineEmits<{ changed: [state: string]; execution: [checked: ExecutionReference]; stopped: []; inspected: []; busy: [value: boolean] }>()
const session = useSession()
const principal = ref('')
const action = computed(() => props.focus.action)
const target = shallowRef<BanTarget | null>(null)
const checkedBan = shallowRef<BanDetail | null>(null)
const appeal = shallowRef<AppealDetail | null>(null)
const reason = ref('')
const expires = ref('')
const decision = ref<'ACCEPT' | 'REJECT'>('REJECT')
const confirmed = ref(false)
const busy = ref(false)
const error = ref('')
let generation = 0
let live = true
let key: string | null = null
const valid = computed(() => {
  try {
    if (action.value === 'REVIEW') normalizeServerText(reason.value, 512, decision.value === 'REJECT', false)
    else governanceReason(reason.value)
    if (reason.value.length > 512) return false
    return (
      action.value !== 'CREATE' ||
      !expires.value ||
      (/^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(expires.value) &&
        Number.isFinite(Date.parse(expires.value)) &&
        Date.parse(expires.value) > Date.now())
    )
  } catch {
    return false
  }
})
const ready = computed(() =>
  action.value === 'CREATE'
    ? !!target.value &&
      !target.value.selfTarget &&
      !target.value.items.some(
        row => row.state === 'ACTIVE' && (!row.expiresAt || Date.parse(row.expiresAt) > Date.now()),
      )
    : action.value === 'LIFT'
      ? checkedBan.value?.state === 'ACTIVE' && target.value?.selfTarget === false
      : !!appeal.value && appeal.value.state === 'SUBMITTED' && checkedBan.value?.state === 'ACTIVE'
        && !(props.focus.action === 'REVIEW' && props.focus.self),
)

const impact = useOperationImpact(() => {
  if (action.value !== 'CREATE' || !target.value || !ready.value) return null
  return {
    action: 'SERVER_BAN', scopeId: target.value.serverId, targetId: target.value.principalId,
    versions: [target.value.serverRevision], intent: `${expires.value}:${reason.value}`,
  }
}, () => { confirmed.value = false })

function clearConfirmation() {
  confirmed.value = false
  key = null
}

function invalidate() {
  generation++
  target.value = null
  checkedBan.value = null
  appeal.value = null
  clearConfirmation()
}

function failure(value: unknown) {
  invalidate()
  emit('stopped')
  const code = value instanceof ApiFailure ? value.code : null
  error.value =
    code === 'RECENT_AUTHENTICATION_REQUIRED'
      ? '解封或接受申诉需要当前登录最近15分钟密码证据。认证返回后重新检查并明确提交，不会自动执行。'
      : ['STATE_CONFLICT', 'VERSION_CONFLICT', 'IDEMPOTENCY_CONFLICT'].includes(code ?? '')
        ? '封禁、申诉或作用域版本已变化，请重新检查；不会自动重试。'
        : '封禁治理暂时无法确认。请检查会话、目标与实际服务器作用域，不能对本人封禁／解封／审核申诉。'
}

async function run<T>(request: () => Promise<T>, apply: (row: T) => void) {
  if (busy.value) return
  const current = generation
  busy.value = true
  error.value = ''
  try {
    const result = await request()
    if (live && current === generation) apply(result)
  } catch (value) {
    if (live && current === generation) failure(value)
  } finally {
    if (live) busy.value = false
  }
}

function inspectTarget() {
  if (!principal.value.trim() || busy.value) return
  invalidate()
  void run(
    () => fetchBanTarget(props.serverRef, principal.value.trim()),
    row => {
      target.value = row
    },
  )
}

function inspectAppeal() {
  const focus = props.focus
  if (focus.action !== 'REVIEW' || busy.value) return
  appeal.value = null
  checkedBan.value = null
  clearConfirmation()
  void run(
    async () => {
      const row = await fetchAppeal(props.serverRef, focus.id, false)
      const ban = await fetchBan(props.serverRef, row.banId)
      if (ban.principalId !== row.principalId || row.principalId !== focus.principal) throw new Error('Wrong appellant')
      return { row, ban }
    },
    value => {
      appeal.value = value.row
      checkedBan.value = value.ban
      if (focus.pending && (value.row.state !== 'SUBMITTED' || value.ban.state !== 'ACTIVE')) {
        error.value = '此申诉已不再待审，连续处理已停止。'
        emit('stopped')
      } else if (value.row.state === 'SUBMITTED' && value.ban.state === 'ACTIVE') emit('inspected')
    },
  )
}

function inspectFocusedBan() {
  const focus = props.focus
  if (focus.action !== 'LIFT') return
  void run(async () => {
    const ban = await fetchBan(props.serverRef, focus.id)
    if (ban.principalId !== focus.principal) throw new Error('Wrong holder')
    const holder = ban.state === 'ACTIVE' && !focus.self ? await fetchBanTarget(props.serverRef, focus.principal) : null
    return { ban, holder }
  }, result => {
    checkedBan.value = result.ban
    target.value = result.holder
  })
}

async function submit() {
  if (busy.value || !ready.value || !valid.value || !confirmed.value) return
  if (action.value === 'CREATE' && (!await impact.verify() || !confirmed.value || !valid.value)) return
  void run(
    async () => {
      if (action.value === 'CREATE') {
        key ??= crypto.randomUUID()
        const row = await createBan(target.value!, reason.value, expires.value, key)
        if (live)
          emit('execution', {
            kind: 'BAN',
            reference: row.id,
            scope: props.serverRef,
            initialState: row.executionState,
          })
        return row.repeated ? '原始创建回执（未重新封禁）' : '已创建封禁'
      }
      if (action.value === 'LIFT') return (await liftBan(checkedBan.value!, reason.value)).state
      const row = await reviewAppeal(appeal.value!, checkedBan.value!, decision.value, reason.value)
      if (row.state !== (decision.value === 'ACCEPT' ? 'ACCEPTED' : 'REJECTED')) {
        throw new Error('Appeal changed')
      }
      return row.state
    },
    state => {
      invalidate()
      reason.value = ''
      emit('changed', state)
    },
  )
}

watch(principal, invalidate, { flush: 'sync' })
watch([reason, expires, decision], clearConfirmation, { flush: 'sync' })
watch(
  () => props.serverRef,
  () => {
    invalidate()
    principal.value = ''
    reason.value = ''
  },
  { flush: 'sync' },
)
watch(
  () => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null),
  () => {
    live = false
    invalidate()
    reason.value = ''
  },
  { flush: 'sync' },
)
watch(busy, value => emit('busy', value), { flush: 'sync' })
onMounted(() => {
  if (props.focus.action === 'REVIEW') inspectAppeal()
  if (props.focus.action === 'LIFT') inspectFocusedBan()
})
onBeforeUnmount(() => {
  live = false
  invalidate()
  reason.value = ''
})
</script>
<template>
  <section class="entry-panel ban-management" aria-labelledby="ban-management-heading" :aria-busy="busy">
    <h3 id="ban-management-heading">服务器封禁与申诉治理</h3>
    <p>封禁保留独立白名单权益，但阻止新申请／续期／批准／直接授予及延长。不能对本人封禁、解封或审核本人申诉；施加封禁者可以审核其他人的申诉。</p>
    <template v-if="action === 'CREATE'">
      <form class="entry-form" @submit.prevent="inspectTarget">
        <label for="ban-target">封禁目标 LAS LOG 主体引用</label>
        <input id="ban-target" v-model="principal" :disabled="busy" autocomplete="off" />
        <button class="button secondary" :disabled="busy || !principal.trim()">明确检查封禁目标</button>
      </form>
      <div v-if="target" class="entry-confirm">
        <p>已检查封禁目标 {{ target.principalId }} · 服务器版本 {{ target.serverRevision }}</p>
        <p v-if="target.selfTarget">目标为本人，禁止创建或解除本人封禁。</p>
      </div>
    </template>
    <button v-if="focus.action !== 'CREATE' && error" class="button secondary" :disabled="busy" @click="focus.action === 'REVIEW' ? inspectAppeal() : inspectFocusedBan()">重新读取精确记录</button>
    <div v-if="checkedBan" class="entry-confirm">
      <BanFacts :ban="checkedBan" />
    </div>
    <div v-if="appeal" class="entry-confirm">
      <p>申诉 {{ appeal.appealId }} · {{ appeal.state }} · 已检查版本 {{ appeal.revision }}</p>
      <p class="appeal-text">申诉说明：<RetainedText :text="appeal.statement" :expired="appeal.expiredTextFields?.includes('statement')" />
      </p>
      <p>原始审核意见：<RetainedText :text="appeal.note" :expired="appeal.expiredTextFields?.includes('note')" absent="无附加意见" />
      </p>
    </div>
    <form v-if="(action === 'CREATE' && target) || ready" class="entry-form" @submit.prevent="submit">
      <template v-if="action === 'REVIEW'">
        <label for="ban-review-decision">申诉审核决定</label>
        <select id="ban-review-decision" v-model="decision" :disabled="busy">
          <option value="REJECT">拒绝（同一封禁7天申诉冷却）</option>
          <option value="ACCEPT">接受并解除封禁</option>
        </select>
      </template>
      <label for="ban-reason">{{ action === 'REVIEW' ? '申诉审核意见（拒绝必填，最多512字符）' : '封禁治理理由（必填，最多512字符）' }}</label>
      <input id="ban-reason" v-model="reason" :disabled="busy" autocomplete="off" />
      <template v-if="action === 'CREATE'">
        <label for="ban-expiry">封禁到期时间（可选，UTC Z）</label>
        <input id="ban-expiry" v-model="expires" :disabled="busy" autocomplete="off" />
        <p>留空无限期；创建无需额外密码。有待审申请被拒绝时才新增该申请的7天冷却。</p>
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
      <p v-else-if="action === 'LIFT' || decision === 'ACCEPT'">此解封操作要求当前浏览器登录最近15分钟密码证据。解封只解除限制，不创建或恢复已结束的权益。</p>
      <p v-if="reason && !valid" role="alert">请检查单行理由长度及未来UTC到期时间。</p>
      <label class="checkbox-label">
        <input v-model="confirmed" type="checkbox" :disabled="busy || !ready || !valid || (action === 'CREATE' && (!impact.ready.value || impact.pending.value))" />确认对已检查的目标、封禁／申诉及精确版本提交所选动作。</label>
      <button class="button secondary" :disabled="busy || !ready || !valid || !confirmed || impact.pending.value">明确提交封禁治理动作</button>
    </form>
    <p v-if="busy" role="status">正在确认封禁治理状态。</p>
    <p v-if="error" role="alert" class="caption">{{ error }}</p>
  </section>
</template>
<style scoped>
.ban-management { overflow-wrap: anywhere; }
.appeal-text { white-space: pre-wrap; }
</style>
