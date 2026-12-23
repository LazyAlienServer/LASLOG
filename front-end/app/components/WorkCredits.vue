<script setup lang="ts">
import { describeWorkError, submitWorkOperation } from '~/utils/works'
import type { Work } from '~/utils/works'
import { fetchWorkCredit, fetchWorkCreditRequest, fetchWorkCreditRequests, fetchWorkCredits, fetchWorkCreditTargets } from '~/utils/works-attribution'
import type { Credit, CreditPerson, CreditRequest, CreditType } from '~/utils/works-attribution'
import { protectedLocalTime } from '~/utils/protected-page'
import { useWorkOperation } from '~/utils/works-operation'

const props = defineProps<{ work: Work, manage: boolean, principal: string | null, blocked: boolean }>()
const emit = defineEmits<{ working: [value: boolean], changed: [version: string] }>()
const view = ref<'CURRENT' | 'REQUESTS' | 'TARGETS'>('CURRENT')
const credits = shallowRef<(Credit & { name: string })[] | null>(null)
const requests = shallowRef<CreditRequest[] | null>(null)
const targets = shallowRef<CreditPerson[] | null>(null)
const cursor = ref<string | null>(null)
const selected = ref('')
const type = ref<CreditType>('AUTHOR')
const loading = ref(false)
const readError = ref('')
const labels = { AUTHOR: '作者', CONTRIBUTOR: '贡献者' }
const states: Record<string, string> = { PENDING: '待回应', ACCEPTED: '已同意', REJECTED: '已拒绝', EXPIRED: '已过期', CANCELLED: '已撤销' }
let generation = 0
onBeforeUnmount(() => { generation++; emit('working', false) })
const { busy, blocked: commandBlocked, message, problem, unresolved, run, lookup, dismiss } = useWorkOperation(async (receipt, intent) => {
  if (receipt.workVersion !== null && intent.action !== 'WORK_ATTRIBUTION_REQUESTED' && intent.action !== 'WORK_ATTRIBUTION_CANCELLED') emit('changed', receipt.workVersion)
  if (intent.action === 'WORK_ATTRIBUTION_REQUESTED') view.value = 'REQUESTS'
  await load()
})
watch(commandBlocked, value => emit('working', value), { flush: 'sync' })
const lock = computed(() => props.blocked || commandBlocked.value || loading.value)
async function load(next: string | null = null) {
  const stamp = ++generation
  const selectedView = view.value
  if (selectedView !== 'CURRENT' && !props.manage) return
  loading.value = true; credits.value = null; requests.value = null; targets.value = null; readError.value = ''; selected.value = ''; cursor.value = null
  try {
    if (selectedView === 'CURRENT') {
      const result = await fetchWorkCredits(props.work.workId, next)
      if (stamp === generation) { credits.value = result.items; cursor.value = result.nextCursor }
    }
    else if (selectedView === 'REQUESTS') {
      const result = await fetchWorkCreditRequests(props.work.workId, next)
      if (stamp === generation) { requests.value = result.items; cursor.value = result.nextCursor }
    }
    else {
      const result = await fetchWorkCreditTargets(props.work.workId, next)
      if (stamp === generation) { targets.value = result.items; cursor.value = result.nextCursor }
    }
  }
  catch (error) { if (stamp === generation) readError.value = describeWorkError(error) }
  finally { if (stamp === generation) loading.value = false }
}
watch(() => props.manage, (allowed) => {
  if (!allowed && view.value !== 'CURRENT') { view.value = 'CURRENT'; void load() }
})
function invite() {
  const person = targets.value?.find(target => target.principalId === selected.value)
  const work = props.work
  if (!props.manage || !person || lock.value || !window.confirm(`邀请「${person.displayName}」作为${labels[type.value]}？对方同意后才会署名。`)) return
  const selectedType = type.value
  return run({ action: 'WORK_ATTRIBUTION_REQUESTED', work: work.workId }, operation => submitWorkOperation(`/api/v1/works/${work.workId}/attribution-requests`, 'POST', operation, { version: work.version, principalId: person.principalId, type: selectedType }, work.version))
}
async function cancel(request: CreditRequest) {
  if (lock.value || !props.manage || request.state !== 'PENDING') return
  const stamp = generation
  loading.value = true; readError.value = ''
  try {
    const checked = await fetchWorkCreditRequest(request.workId, request.requestId)
    if (stamp !== generation) return
    loading.value = false
    if (checked.principalId !== request.principalId || checked.type !== request.type || checked.state !== 'PENDING') { readError.value = '此邀请已变化，请重新读取。'; return }
    if (!props.manage || lock.value || !window.confirm('撤销所选待回应署名邀请？')) return
    await run({ action: 'WORK_ATTRIBUTION_CANCELLED', work: checked.workId, target: checked.requestId }, operation => submitWorkOperation(`/api/v1/works/${checked.workId}/attribution-requests/${checked.requestId}`, 'DELETE', operation, { requestVersion: checked.revision }, checked.revision))
  }
  catch (error) { if (stamp === generation) readError.value = describeWorkError(error) }
  finally { if (stamp === generation) loading.value = false }
}
async function remove(credit: Credit) {
  if (lock.value || !props.manage) return
  const stamp = generation
  loading.value = true; readError.value = ''
  try {
    const checked = await fetchWorkCredit(credit.workId, credit.attributionId)
    if (stamp !== generation) return
    loading.value = false
    if (checked.principalId !== credit.principalId || checked.type !== credit.type) { readError.value = '此署名已变化，请重新读取。'; return }
    if (!props.manage || lock.value || !window.confirm('移除此署名？')) return
    await run({ action: checked.principalId === props.principal ? 'WORK_ATTRIBUTION_WITHDRAWN' : 'WORK_ATTRIBUTION_REMOVED', work: checked.workId, target: checked.attributionId }, operation => submitWorkOperation(`/api/v1/works/${checked.workId}/attributions/${checked.attributionId}`, 'DELETE', operation, { attributionVersion: checked.revision }, checked.revision))
  }
  catch (error) { if (stamp === generation) readError.value = describeWorkError(error) }
  finally { if (stamp === generation) loading.value = false }
}
</script>

<template>
  <WorkspaceCard title="作品署名" icon="user">
    <p>署名须由当事人同意，不会授予作品所有权或编辑权限。</p>
    <div class="actions">
      <button class="button secondary" :disabled="lock" @click="view = 'CURRENT'; load()">读取当前署名</button>
      <button v-if="manage" class="button secondary" :disabled="lock" @click="view = 'REQUESTS'; load()">署名邀请记录</button>
      <button v-if="manage" class="button secondary" :disabled="lock" @click="view = 'TARGETS'; load()">邀请署名</button>
    </div>
    <p v-if="loading || busy" role="status">正在处理署名…</p>
    <p v-if="message" role="status">{{ message }}</p>
    <p v-if="readError || problem" role="alert">{{ readError || problem }}</p>
    <div v-if="unresolved" class="actions"><button class="button secondary" :disabled="busy" @click="lookup">查询原操作</button><button class="button secondary" :disabled="busy" @click="dismiss">结束查证</button></div>
    <p v-if="credits?.length === 0">暂无当前署名。</p>
    <ul v-if="credits?.length" class="work-credit-list">
      <li v-for="credit in credits" :key="credit.attributionId">{{ credit.name }} · {{ labels[credit.type] }} <button v-if="manage" class="button secondary" :disabled="lock" @click="remove(credit)">移除署名</button></li>
    </ul>
    <p v-if="requests?.length === 0">暂无署名邀请。</p>
    <ul v-if="requests?.length" class="work-credit-list">
      <li v-for="request in requests" :key="request.requestId">{{ labels[request.type] }} · {{ states[request.state] }} · 截止 {{ protectedLocalTime(request.expiresAt) }} <button v-if="manage && request.state === 'PENDING'" class="button secondary" :disabled="lock" @click="cancel(request)">撤销此邀请</button></li>
    </ul>
    <p v-if="targets?.length === 0">当前页没有可邀请的成员资料。</p>
    <form v-if="targets?.length && manage" class="work-credit-form" @submit.prevent="invite">
      <label>已有资料的用户 <select v-model="selected" :disabled="lock"><option value="">选择用户</option><option v-for="person in targets" :key="person.principalId" :value="person.principalId">{{ person.displayName }}</option></select></label>
      <label>署名类型 <select v-model="type" :disabled="lock"><option value="AUTHOR">作者</option><option value="CONTRIBUTOR">贡献者</option></select></label>
      <div class="actions"><button class="button primary" :disabled="lock || !selected">发送邀请</button></div>
    </form>
    <button v-if="cursor" class="button secondary" :disabled="lock" @click="load(cursor)">下一页</button>
  </WorkspaceCard>
</template>

<style scoped>
.work-credit-list, .work-credit-form {
  display: grid;
  gap: .65rem;
  overflow-wrap: anywhere;
}
.work-credit-list { padding-inline-start: 1.4rem; }

.work-credit-form select {
  min-height: 2.75rem;
  max-width: 100%;
}
</style>
