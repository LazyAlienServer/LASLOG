<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { createBan, fetchBanTarget, fetchBan, liftBan, fetchAppealQueue, fetchAppeal, reviewAppeal } from '~/utils/bans'
import type { BanTarget, BanDetail, AppealDetail } from '~/utils/bans'
import { governanceReason } from '~/utils/entitlement-governance'
import { normalizeServerText } from '~/utils/servers'
import type { ExecutionReference } from '~/utils/game-execution'

const props = defineProps<{ serverRef: string }>()
const emit = defineEmits<{ changed: [state: string]; execution: [checked: ExecutionReference] }>()
const session = useSession()
const principal = ref('')
const action = ref<'CREATE' | 'LIFT' | 'REVIEW'>('CREATE')
const selectedBan = ref('')
const selectedAppeal = ref('')
const target = shallowRef<BanTarget | null>(null)
const checkedBan = shallowRef<BanDetail | null>(null)
const appeal = shallowRef<AppealDetail | null>(null)
const queue = shallowRef<AppealDetail[] | null>(null)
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
      ? checkedBan.value?.state === 'ACTIVE' && !target.value?.selfTarget
      : !!appeal.value && appeal.value.state === 'SUBMITTED' && !!checkedBan.value,
)

function clearConfirmation() {
  confirmed.value = false
  key = null
}

function invalidate() {
  generation++
  target.value = null
  checkedBan.value = null
  appeal.value = null
  queue.value = null
  clearConfirmation()
}

function failure(value: unknown) {
  invalidate()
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

function inspectBan() {
  if (!target.value?.items.some(row => row.banId === selectedBan.value) || busy.value) return
  checkedBan.value = null
  clearConfirmation()
  void run(
    () => fetchBan(props.serverRef, selectedBan.value),
    row => {
      if (row.principalId !== target.value?.principalId) throw new Error('Wrong holder')
      checkedBan.value = row
    },
  )
}

function loadQueue() {
  if (busy.value) return
  invalidate()
  void run(
    () => fetchAppealQueue(props.serverRef),
    row => {
      queue.value = row
    },
  )
}

function inspectAppeal() {
  if (!queue.value?.some(row => row.appealId === selectedAppeal.value) || busy.value) return
  appeal.value = null
  checkedBan.value = null
  clearConfirmation()
  void run(
    async () => {
      const row = await fetchAppeal(props.serverRef, selectedAppeal.value, false)
      const ban = await fetchBan(props.serverRef, row.banId)
      if (ban.principalId !== row.principalId) throw new Error('Wrong appellant')
      return { row, ban }
    },
    value => {
      appeal.value = value.row
      checkedBan.value = value.ban
    },
  )
}

function submit() {
  if (busy.value || !ready.value || !valid.value || !confirmed.value) return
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
      return (await reviewAppeal(appeal.value!, checkedBan.value!, decision.value, reason.value)).state
    },
    state => {
      invalidate()
      reason.value = ''
      emit('changed', state)
    },
  )
}

watch(
  action,
  () => {
    invalidate()
    selectedBan.value = ''
    selectedAppeal.value = ''
    reason.value = ''
    expires.value = ''
    error.value = ''
  },
  { flush: 'sync' },
)
watch(
  principal,
  () => {
    invalidate()
    selectedBan.value = ''
  },
  { flush: 'sync' },
)
watch(
  selectedBan,
  () => {
    checkedBan.value = null
    clearConfirmation()
  },
  { flush: 'sync' },
)
watch(
  selectedAppeal,
  () => {
    appeal.value = null
    checkedBan.value = null
    clearConfirmation()
  },
  { flush: 'sync' },
)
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
    <div class="entry-form">
      <label for="ban-action">封禁治理操作</label>
      <select id="ban-action" v-model="action" :disabled="busy">
        <option value="CREATE">创建独立服务器封禁</option>
        <option value="LIFT">手动解除指定封禁</option>
        <option value="REVIEW">审核封禁申诉</option>
      </select>
    </div>
    <template v-if="action !== 'REVIEW'">
      <form class="entry-form" @submit.prevent="inspectTarget">
        <label for="ban-target">封禁目标 LAS LOG 主体引用</label>
        <input id="ban-target" v-model="principal" :disabled="busy" autocomplete="off" />
        <button class="button secondary" :disabled="busy || !principal.trim()">明确检查封禁目标</button>
      </form>
      <div v-if="target" class="entry-confirm">
        <p>已检查封禁目标 {{ target.principalId }} · 服务器版本 {{ target.serverRevision }}</p>
        <p v-if="target.selfTarget">目标为本人，禁止创建或解除本人封禁。</p>
        <form v-if="action === 'LIFT'" class="entry-form" @submit.prevent="inspectBan">
          <label for="ban-selection">目标封禁记录</label>
          <select id="ban-selection" v-model="selectedBan" :disabled="busy">
            <option value="">请选择</option>
            <option
              v-for="row in target.items"
              :key="row.banId"
              :value="row.banId"
            >{{ row.state }} · {{ row.banId }}</option>
          </select>
          <button class="button secondary" :disabled="busy || !selectedBan">明确读取指定封禁详情</button>
        </form>
      </div>
    </template>
    <template v-else>
      <button class="button secondary" :disabled="busy" @click="loadQueue">读取服务器申诉队列</button>
      <p v-if="queue && !queue.length">当前没有可审核的待处理申诉。</p>
      <form v-if="queue?.length" class="entry-form" @submit.prevent="inspectAppeal">
        <label for="ban-appeal-selection">待审核封禁申诉</label>
        <select id="ban-appeal-selection" v-model="selectedAppeal" :disabled="busy">
          <option value="">请选择</option>
          <option
            v-for="row in queue"
            :key="row.appealId"
            :value="row.appealId"
          >{{ row.principalId }} · {{ row.appealId }}</option>
        </select>
        <button class="button secondary" :disabled="busy || !selectedAppeal">明确检查封禁申诉详情</button>
      </form>
    </template>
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
    <form v-if="target || appeal" class="entry-form" @submit.prevent="submit">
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
        <p>留空无限期；创建无需额外密码。生效会系统拒绝同服待审初始／续期申请，产生7天申请冷却；不删除既有权益。</p>
      </template>
      <p v-else-if="action === 'LIFT' || decision === 'ACCEPT'">此解封操作要求当前浏览器登录最近15分钟密码证据。解封只解除限制，不创建或恢复已结束的权益。</p>
      <p v-if="reason && !valid" role="alert">请检查单行理由长度及未来UTC到期时间。</p>
      <label class="checkbox-label">
        <input v-model="confirmed" type="checkbox" :disabled="busy || !ready || !valid" />确认对已检查的目标、封禁／申诉及精确版本提交所选动作。</label>
      <button class="button secondary" :disabled="busy || !ready || !valid || !confirmed">明确提交封禁治理动作</button>
    </form>
    <p v-if="busy" role="status">正在确认封禁治理状态。</p>
    <p v-if="error" role="alert" class="caption">{{ error }}</p>
  </section>
</template>
<style scoped>
.ban-management { overflow-wrap: anywhere; }
.appeal-text { white-space: pre-wrap; }
</style>
