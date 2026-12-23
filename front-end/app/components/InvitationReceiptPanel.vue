<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { confirmInvitationRuleChanges, fetchInvitationReceipt, validInvitationReference } from '~/utils/entry'
import type { InvitationReceipt } from '~/utils/entry'
import { memberConsents } from '~/utils/member-invitation-servers'

const props = defineProps<{ latestReference: string, inspectOnOpen?: boolean }>()
const reference = ref(props.latestReference)
const receipt = shallowRef<InvitationReceipt | null>(null)
const agreements = ref<Record<string, boolean>>({})
const confirmed = ref(false)
const busy = ref(false)
const error = ref('')
const message = ref('')
const session = useSession()
let live = true
const changedOffers = computed(() => receipt.value?.consentChanges ?? [])
const deadlinePassed = computed(
  () => !!receipt.value?.activateBefore && Date.parse(receipt.value.activateBefore) <= Date.now(),
)
const canConfirm = computed(
  () =>
    !deadlinePassed.value &&
    changedOffers.value.length > 0 &&
    changedOffers.value.every(server => agreements.value[server.serverId]),
)
const states = { NONE: '没有附带权益', PENDING: '附带权益待激活', APPLIED: '附带权益已激活', CLOSED: '附带权益已关闭' }
const reasons = {
  NOT_READY: '系统正在等待本人资料就绪。完成初始化后，服务会尝试激活整组权益；此处只读取回执。',
  CONSENT_STALE: '部分服务器的规则或版本已变化。不会自动接受新版；只需重新确认下列变化项。',
  RETRY: '目前未确认激活；服务在符合条件时重新检查。请稍后明确读取回执。',
  EVIDENCE_CONFLICT: '系统无法核对附带权益的授权证据，未确认激活。请联系管理者。',
  APPLIED: '本次邀请的整组附带权益已激活。回执只记录原始结果，不代表当前权益仍有效或现在可入服。',
  REVOKED: '签发方已撤销未激活的附带权益。',
  SCOPE_REVOKED: '所属资源已撤销待激活资格。',
  RECIPIENT_TERMINAL: '接受者账号已终止。',
  MEMBERSHIP_ENDED: '附带权益所需的成员关系已结束。',
  DEADLINE: '到达激活截止时间，整组未激活。',
  RESTORE_UNVERIFIED: '恢复后无法核实原授权证据，附带权益已关闭。',
}

function reset() {
  receipt.value = null
  agreements.value = {}
  confirmed.value = false
  error.value = ''
  message.value = ''
}

function report(failure: unknown) {
  if (!live) return
  const code = failure instanceof ApiFailure ? failure.code : null
  error.value =
    code === 'RESOURCE_NOT_FOUND'
      ? '没有找到当前账号的这份兑换回执。请核对账号和邀请引用；不要输入邀请凭据。'
      : [
            'PRECONDITION_FAILED',
            'VERSION_CONFLICT',
            'STATE_CONFLICT',
            'CURRENT_RULES_ACCEPTANCE_REQUIRED',
            'INVITATION_EXPIRED',
          ].includes(code ?? '')
        ? '回执或服务器规则已变化，请重新读取本人回执并确认当前变化项，不会自动重试。'
        : '暂时无法确认本人回执。请检查当前会话并重新读取；不会重新兑换或自动提交同意。'
}

async function readReceipt() {
  const id = reference.value.trim()
  if (!live || busy.value || !validInvitationReference(id)) return
  reset()
  busy.value = true
  try {
    const result = await fetchInvitationReceipt(id)
    if (live) receipt.value = result
  } catch (failure) {
    report(failure)
  } finally {
    busy.value = false
  }
}

async function confirmRules() {
  const checked = receipt.value
  if (
    !live ||
    busy.value ||
    !checked ||
    checked.reason !== 'CONSENT_STALE' ||
    !confirmed.value ||
    !canConfirm.value ||
    (checked.activateBefore !== null && Date.parse(checked.activateBefore) <= Date.now())
  )
    return
  busy.value = true
  reset()
  try {
    const result = await confirmInvitationRuleChanges(checked, memberConsents(checked.consentChanges))
    if (!live) return
    receipt.value = result
    message.value = '已提交规则变化确认。这不是激活回执，请再读取本人回执确认实际结果。'
  } catch (failure) {
    report(failure)
  } finally {
    busy.value = false
  }
}

watch(reference, reset, { flush: 'sync' })
watch(
  () => props.latestReference,
  id => {
    reset()
    reference.value = id
  },
  { flush: 'sync' },
)
watch(
  agreements,
  () => {
    confirmed.value = false
  },
  { deep: true, flush: 'sync' },
)
watch(() => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null), end, {
  flush: 'sync',
})
onMounted(() => { if (props.inspectOnOpen) void readReceipt() })
onBeforeUnmount(end)

function end() {
  live = false
  reference.value = ''
  reset()
}
</script>

<template>
  <section class="entry-panel" aria-labelledby="invitation-receipt-heading" :aria-busy="busy">
    <h3 id="invitation-receipt-heading">本人邀请兑换回执</h3>
    <p id="invitation-receipt-help" class="caption">可保存不含凭据的邀请引用（UUID），回来时重新读取。读取回执不会兑换、授予或延期。</p>
    <form class="entry-form" @submit.prevent="readReceipt">
      <label for="invitation-receipt-reference">邀请兑换回执引用</label>
      <input
        id="invitation-receipt-reference"
        v-model="reference"
        autocomplete="off"
        spellcheck="false"
        maxlength="36"
        :disabled="busy || inspectOnOpen"
        aria-describedby="invitation-receipt-help"
      />
      <button
        class="button secondary"
        :disabled="busy || !validInvitationReference(reference.trim())"
      >读取本人邀请兑换回执</button>
    </form>
    <div v-if="receipt" class="entry-confirm receipt-details">
      <p role="status">{{ states[receipt.state] }}</p>
      <p>原兑换时间 {{ receipt.redeemedAt }} · 当时关系：{{ receipt.relationship === 'MEMBER' ? '平台成员' : '平台访客' }}</p>
      <p v-if="receipt.reason">{{ reasons[receipt.reason] }}</p>
      <p v-if="receipt.state === 'APPLIED' && receipt.reason === null">回执只记录原始结果，不代表当前权益仍有效或现在可入服。</p>
      <p v-if="receipt.revision !== null">回执版本 {{ receipt.revision }} · 激活截止 {{ receipt.activateBefore ?? '无固定期限' }}<span v-if="receipt.completedAt"> · 完成于 {{ receipt.completedAt }}</span>
      </p>
      <p v-if="receipt.state === 'PENDING' && deadlinePassed">已到达所示截止时间，不能提交规则确认。请重新读取服务端状态。</p>
      <p v-if="receipt.entitlementIds.length">独立权益引用：{{ receipt.entitlementIds.join('、') }}。</p>
      <NuxtLink v-if="receipt.reason === 'NOT_READY'" class="text-link" to="/me/profile">查看本人资料就绪状态</NuxtLink>
      <p v-if="receipt.reason === 'CONSENT_STALE' && !changedOffers.length && !deadlinePassed">目前没有可确认的变化项，请稍后重新读取回执。</p>
      <form v-if="changedOffers.length && !deadlinePassed" class="entry-form" @submit.prevent="confirmRules">
        <fieldset v-for="server in changedOffers" :key="server.serverId" class="entry-confirm">
          <legend>{{ server.name }}</legend>
          <p>当前服务器版本 {{ server.serverRevision }} · 当前规则版本 {{ server.rulesVersion }} · 权益截止 {{ server.expiresAt ?? '无限期' }}</p>
          <p class="receipt-rules">{{ server.rules }}</p>
          <label class="checkbox-label">
            <input v-model="agreements[server.serverId]" type="checkbox" :disabled="busy" />我已阅读并接受 {{ server.name }} 当前规则版本 {{ server.rulesVersion }}</label>
        </fieldset>
        <label class="checkbox-label">
          <input v-model="confirmed" type="checkbox" :disabled="busy || !canConfirm" />确认提交上述服务器规则变化</label>
        <button class="button primary" :disabled="busy || !canConfirm || !confirmed">提交规则变化确认</button>
      </form>
    </div>
    <p v-if="busy" role="status">正在核对本人兑换回执。</p>
    <p v-if="error" role="alert" class="caption">{{ error }}</p>
    <p v-if="message" role="status" class="caption">{{ message }}</p>
  </section>
</template>

<style scoped>
.receipt-details {
  overflow-wrap: anywhere;
}

.receipt-rules {
  white-space: pre-wrap;
}

fieldset {
  min-inline-size: 0;
}
</style>
