<script setup lang="ts">
import { personName } from '~/utils/known-principals'
import { ApiFailure } from '~/utils/api'
import { fetchReviewPreview, fetchReviewQueue, reviewApplication } from '~/utils/whitelist-review'
import type { ReviewPreview, ReviewQueueItem } from '~/utils/whitelist-review'
import { normalizeServerText } from '~/utils/servers'
import { laterExpiry } from '~/utils/extension-cooldown'

const props = defineProps<{ serverRef: string }>()
const session = useSession()
const queue = shallowRef<ReviewQueueItem[] | null>(null)
const checked = shallowRef<ReviewPreview | null>(null)
const application = ref('')
const decision = ref<'APPROVE' | 'REJECT'>('APPROVE')
const note = ref('')
const expires = ref('')
const confirmed = ref(false)
const busy = ref(false)
const error = ref('')
const message = ref('')
let live = true
const selfReview = computed(
  () => queue.value?.find(row => row.applicationId === checked.value?.application.applicationId)?.selfReview === true,
)
const valid = computed(() => {
  try {
    const normalized = normalizeServerText(note.value, 512, false, false)
    if (
      note.value.length > 512 ||
      (decision.value === 'REJECT' && (!normalized || expires.value)) ||
      (decision.value === 'APPROVE' && selfReview.value && !normalized)
    )
      return false
    if (
      expires.value &&
      (!/^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(expires.value) ||
        !Number.isFinite(Date.parse(expires.value)) ||
        Date.parse(expires.value) <= Date.now())
    )
      return false
    const original = checked.value?.renewalOriginal
    if (
      decision.value === 'APPROVE' &&
      original &&
      ((original.state === 'ACTIVE' && original.expiresAt === null) ||
        !['ACTIVE', 'EXPIRED'].includes(original.state) ||
        (original.state === 'ACTIVE' &&
          original.expiresAt &&
          Date.now() < Date.parse(original.expiresAt) &&
          expires.value &&
          !laterExpiry(expires.value, original.expiresAt)))
    )
      return false
    return true
  } catch {
    return false
  }
})

function invalidate() {
  queue.value = null
  checked.value = null
  confirmed.value = false
}

function failure(value: unknown) {
  if (!live) return
  invalidate()
  const code = value instanceof ApiFailure ? value.code : null
  error.value =
    code === 'VERSION_CONFLICT' || code === 'STATE_CONFLICT'
      ? '申请、目标资格或权益状态已变化。请重新读取审核队列与预览，检查后明确提交；不会自动重试。'
      : '本次审核暂时无法确认。请检查当前管理作用域、目标资格、自审理由与服务，再明确重新读取。'
}

async function load() {
  if (busy.value || !props.serverRef) return
  invalidate()
  busy.value = true
  error.value = ''
  message.value = ''
  try {
    const rows = await fetchReviewQueue(props.serverRef)
    if (live) queue.value = rows
  } catch (value) {
    failure(value)
  } finally {
    busy.value = false
  }
}

async function inspect() {
  if (busy.value || !queue.value?.some(row => row.applicationId === application.value)) return
  checked.value = null
  confirmed.value = false
  busy.value = true
  error.value = ''
  try {
    const result = await fetchReviewPreview(props.serverRef, application.value)
    if (live) checked.value = result
  } catch (value) {
    failure(value)
  } finally {
    busy.value = false
  }
}

async function submit() {
  if (
    busy.value ||
    !checked.value ||
    checked.value.application.state !== 'SUBMITTED' ||
    !confirmed.value ||
    !valid.value
  )
    return
  busy.value = true
  error.value = ''
  message.value = ''
  try {
    const result = await reviewApplication(
      checked.value,
      decision.value,
      note.value,
      decision.value === 'REJECT' ? '' : expires.value,
    )
    if (!live) return
    checked.value = { ...checked.value, application: result.application }
    queue.value = null
    message.value = result.alreadyProcessed
      ? '申请已由先前操作处理，本次只确认原始终态，没有覆盖或重新授予权益。'
      : result.application.renewalOutcome
        ? '续期批准与权益效果已原子提交；请单独读取当前权益状态，这不是游戏侧执行回执。'
        : result.application.state === 'APPROVED'
          ? '批准与独立成员权益已原子提交；这不是游戏侧准入或执行回执。'
          : '拒绝结果已提交，同服务器重新申请需等待7天。'
  } catch (value) {
    failure(value)
  } finally {
    busy.value = false
    confirmed.value = false
  }
}

watch(
  application,
  () => {
    checked.value = null
    confirmed.value = false
    error.value = ''
    message.value = ''
  },
  { flush: 'sync' },
)
watch(
  [decision, note, expires],
  () => {
    confirmed.value = false
    message.value = ''
  },
  { flush: 'sync' },
)
watch(
  decision,
  value => {
    if (value === 'REJECT') expires.value = ''
  },
  { flush: 'sync' },
)
watch(
  () => props.serverRef,
  () => {
    invalidate()
    application.value = ''
    note.value = ''
    expires.value = ''
  },
  { flush: 'sync' },
)
watch(
  () => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null),
  () => {
    live = false
    invalidate()
    note.value = ''
  },
)
onBeforeUnmount(() => {
  live = false
  invalidate()
  note.value = ''
})
</script>

<template>
  <section class="entry-panel review-panel" aria-labelledby="whitelist-review-heading" :aria-busy="busy">
    <h3 id="whitelist-review-heading">成员白名单申请审核</h3>
    <p>只审核当前服务器的待处理成员申请。暂停新申请不停止审核。批准默认无限期，可选绝对到期时间；拒绝产生7天重新申请冷却。</p>
    <p>自审批准必须填写理由。审核不替申请人接受新版规则；既有申请保留提交时的规则版本。</p>
    <button class="button secondary" :disabled="busy || !serverRef" @click="load">读取服务器审核队列</button>
    <p v-if="queue && !queue.length">本服务器当前没有待审核申请。</p>
    <form v-if="queue?.length" class="entry-form" @submit.prevent="inspect">
      <label for="review-application">待审核申请</label>
      <select id="review-application" v-model="application" :disabled="busy">
        <option value="">请选择</option>
        <option
          v-for="row in queue"
          :key="row.applicationId"
          :value="row.applicationId"
        >{{ personName(row.person) }} · {{ row.applicationId }}</option>
      </select>
      <button class="button secondary" :disabled="busy || !application">明确检查申请审核预览</button>
    </form>
    <div v-if="checked" class="entry-confirm">
      <p>申请 {{ checked.application.applicationId }} · {{ checked.application.state }} · 已检查版本 {{ checked.application.revision }}</p>
      <p>申请人主体引用：{{ checked.applicantPrincipalId }}</p>
      <p v-if="checked.application.renewal">这是续期申请，原权益 {{ checked.application.renewal.entitlementId }} · 提交时到期 {{ checked.application.renewal.submittedExpiresAt }}。</p>
      <p v-if="checked.renewalOriginal">已检查原权益版本 {{ checked.renewalOriginal.revision }} · 存储状态 {{ checked.renewalOriginal.state }} · 当前到期 {{ checked.renewalOriginal.expiresAt ?? '无限期' }}。原权益仍有效时批准延长原记录；自然到期后批准创建新记录，不复活旧权益。直接延长或到期物化可能使版本变化，须重查。</p>
      <p v-if="checked.application.renewalOutcome">续期原始结果：{{ checked.application.renewalOutcome.mode === 'EXTENDED' ? '延长原权益' : '到期后创建新权益' }} · {{ checked.application.renewalOutcome.entitlementId }} · 结果版本 {{ checked.application.renewalOutcome.revision }} · 当时期限 {{ checked.application.renewalOutcome.expiresAt ?? '无限期' }}</p>
      <p v-if="selfReview && checked.application.state === 'SUBMITTED'">这是本人的申请，自审批准必须填写理由并记录完整审计。</p>
      <p class="review-text">申请说明：<RetainedText
          :text="checked.application.statement"
          :expired="checked.application.expiredTextFields?.includes('statement')"
        />
      </p>
      <details>
        <summary>提交时接受的规则版本 {{ checked.application.rulesVersion }}</summary>
        <p class="review-text">{{ checked.acceptedRules }}</p>
      </details>
      <p v-if="checked.application.review" class="review-text">原始审核意见：<RetainedText
          :text="checked.application.review.note"
          :expired="checked.application.expiredTextFields?.includes('review.note')"
          absent="无附加意见"
        /> · {{ checked.application.review.actorKind === 'SYSTEM' ? `SYSTEM · 封禁 ${checked.application.review.banId}` : checked.application.review.reviewerPrincipalId }} · {{ checked.application.review.reviewedAt }}</p>
      <form v-if="checked.application.state === 'SUBMITTED'" class="entry-form" @submit.prevent="submit">
        <label for="review-decision">审核决定</label>
        <select id="review-decision" v-model="decision" :disabled="busy">
          <option value="APPROVE">{{ checked.application.renewal ? '批准续期并提交对应权益效果' : '批准并创建独立成员权益' }}</option>
          <option value="REJECT">拒绝（7天冷却）</option>
        </select>
        <label for="review-note">审核意见／理由（最多512字符）</label>
        <textarea id="review-note" v-model="note" rows="3" :disabled="busy" aria-describedby="review-note-help" />
        <p id="review-note-help">拒绝及自审批准必填；其他批准可留空。请使用单行纯文本。</p>
        <template v-if="decision === 'APPROVE'">
          <label for="review-expiry">批准权益的到期时间（可选，UTC Z）</label>
          <input id="review-expiry" v-model="expires" :disabled="busy" autocomplete="off" />
          <p>留空为无绝对期限，例如 2027-01-01T00:00:00Z。有效原权益的续期期限必须更晚；自然到期则新建权益。成员降级会结束成员权益。</p>
        </template>
        <p v-if="!valid" role="alert">请检查理由、纯文本长度和未来 UTC 到期时间。</p>
        <label class="checkbox-label">
          <input v-model="confirmed" type="checkbox" :disabled="busy || !valid" />确认按当前预览的申请与版本提交此审核决定。</label>
        <button class="button primary" :disabled="busy || !confirmed || !valid">明确提交审核决定</button>
      </form>
    </div>
    <p v-if="busy" role="status">正在确认审核权限与当前状态。</p>
    <p v-if="error" role="alert" class="caption">{{ error }}</p>
    <p v-if="message" role="status" class="caption">{{ message }}</p>
  </section>
</template>

<style scoped>
.review-panel { overflow-wrap: anywhere; }
.review-text { white-space: pre-wrap; }
.review-panel summary { min-height: 44px; }
</style>
