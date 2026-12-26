<script setup lang="ts">
import { describeWorkError, submitWorkOperation } from '~/utils/works'
import type { Work } from '~/utils/works'
import { fetchWorkCredit, fetchWorkCreditRequest, fetchWorkCreditRequests, fetchWorkCredits, fetchWorkCreditTargets } from '~/utils/works-attribution'
import type { Credit, CreditRequest, CreditType } from '~/utils/works-attribution'
import type { ResourcePickerAdapter, ResourceProjection } from '~/utils/resource-picker'
import { protectedLocalTime } from '~/utils/protected-page'
import { useWorkOperation } from '~/utils/works-operation'
import type { InterventionContext } from '~/utils/project-owners'

const props = defineProps<{ work: Work, manage: boolean, principal: string | null, blocked: boolean, platformConsole?: boolean }>()
const interventionContext = ref<InterventionContext>('VIOLATION')
const interventionReason = ref('')
const interventionId = useId()
function intervention() {
  return props.platformConsole ? { context: interventionContext.value, reason: interventionReason.value.trim() } : {}
}
const writePath = (id: string) => props.platformConsole ? `/api/v1/platform/works/${id}/interventions` : `/api/v1/works/${id}`
const emit = defineEmits<{ working: [value: boolean], changed: [version: string] }>()
const view = ref<'CURRENT' | 'REQUESTS'>('CURRENT')
const credits = shallowRef<(Credit & { name: string })[] | null>(null)
const requests = shallowRef<(CreditRequest & { name: string })[] | null>(null)
const cursor = ref<string | null>(null)
const picker = ref<CreditType>()
const retryInvite = shallowRef<{ principalId: string, name: string, type: CreditType }>()
const types: readonly CreditType[] = ['AUTHOR', 'CONTRIBUTOR']
const sections = computed(() => types.map(type => ({ type, rows: credits.value?.filter(credit => credit.type === type) ?? [] })))
const loading = ref(false)
const readError = ref('')
const labels = { AUTHOR: '作者', CONTRIBUTOR: '贡献者' }
const states: Record<string, string> = { PENDING: '待回应', ACCEPTED: '已同意', REJECTED: '已拒绝', EXPIRED: '已过期', CANCELLED: '已撤销' }
let generation = 0
onBeforeUnmount(() => { generation++; emit('working', false) })
const { busy, blocked: commandBlocked, message, problem, unresolved, run, lookup, dismiss } = useWorkOperation(async (receipt, intent) => {
  if (receipt.workVersion !== null && !['WORK_ATTRIBUTION_REQUESTED', 'WORK_ATTRIBUTION_CANCELLED', 'PLATFORM_WORK_ATTRIBUTION_CANCELLED'].includes(intent.action)) emit('changed', receipt.workVersion)
  if (props.platformConsole) interventionReason.value = ''
  if (intent.action === 'WORK_ATTRIBUTION_REQUESTED') {
    retryInvite.value = undefined
    view.value = 'REQUESTS'
  }
  await load()
})
watch(commandBlocked, value => emit('working', value), { flush: 'sync' })
const lock = computed(() => props.blocked || commandBlocked.value || loading.value)
async function load(next: string | null = null) {
  const stamp = ++generation
  const selectedView = view.value
  if (selectedView !== 'CURRENT' && !props.manage) return
  loading.value = true; credits.value = null; requests.value = null; readError.value = ''; cursor.value = null
  try {
    if (selectedView === 'CURRENT') {
      const result = await fetchWorkCredits(props.work.workId, next)
      if (stamp === generation) { credits.value = result.items; cursor.value = result.nextCursor }
    }
    else {
      const result = await fetchWorkCreditRequests(props.work.workId, next)
      if (stamp === generation) { requests.value = result.items; cursor.value = result.nextCursor }
    }
  }
  catch (error) { if (stamp === generation) readError.value = describeWorkError(error) }
  finally { if (stamp === generation) loading.value = false }
}
watch(() => props.manage, (allowed) => {
  if (allowed) return
  picker.value = undefined
  retryInvite.value = undefined
  if (view.value !== 'CURRENT') { view.value = 'CURRENT'; void load() }
})
watch(() => props.work.workId, () => {
  picker.value = undefined
  retryInvite.value = undefined
  view.value = 'CURRENT'
  void load()
})
onMounted(() => { void load() })

const pickerAdapter = computed<ResourcePickerAdapter>(() => {
  const { workId, owner } = props.work
  const type = picker.value
  function candidate(person: { principalId: string, displayName: string | null, handle: string, projectMember: boolean }): ResourceProjection {
    const handle = `@${person.handle}`
    const membership = owner.type === 'PROJECT' ? (person.projectMember ? '项目成员 · ' : '项目外用户 · ') : ''
    return {
      kind: 'user',
      id: person.principalId,
      title: person.displayName ?? handle,
      ...(person.displayName ? { summary: handle } : {}),
      state: `${membership}${type ? `候选${labels[type]}` : ''}`,
    }
  }
  return {
    kinds: ['user'],
    async search(_kind, q, _project, cursor, signal) {
      const result = await fetchWorkCreditTargets(workId, { q, cursor: cursor ?? null }, signal)
      return { items: result.items.map(candidate), next: result.nextCursor ?? undefined }
    },
    async qualify(target, signal) {
      if (target.kind !== 'user') return undefined
      const { items: [person] } = await fetchWorkCreditTargets(workId, { principalId: target.id }, signal)
      return person ? candidate(person) : undefined
    },
  }
})
function invite(person: ResourceProjection) {
  const type = picker.value
  if (type && person.kind === 'user') {
    const name = person.summary ? `${person.title} (${person.summary})` : person.title
    return sendInvite({ principalId: person.id, name, type })
  }
}
function sendInvite(target = retryInvite.value) {
  const work = props.work
  if (props.platformConsole || !props.manage || !target || lock.value
    || !window.confirm(`邀请「${target.name}」作为${labels[target.type]}？对方同意后才会署名。`)) return
  retryInvite.value = target
  picker.value = undefined
  return run({ action: 'WORK_ATTRIBUTION_REQUESTED', work: work.workId }, operation => submitWorkOperation(`/api/v1/works/${work.workId}/attribution-requests`, 'POST', operation, { version: work.version, principalId: target.principalId, type: target.type }, work.version))
}
function requestAuthorEdit(credit: Credit & { name: string }) {
  const work = props.work
  if (props.platformConsole || !props.manage || lock.value || work.owner.type !== 'PROJECT' || credit.type !== 'AUTHOR') return
  if (!window.confirm(`向「${credit.name}」请求确认这件作品的协作编辑权限？不会更改原署名。`)) return
  return run({ action: 'WORK_ATTRIBUTION_REQUESTED', work: work.workId }, operation => submitWorkOperation(`/api/v1/works/${work.workId}/attribution-requests`, 'POST', operation, { version: work.version, principalId: credit.principalId, type: 'AUTHOR', authorEditFor: credit.attributionId }, work.version))
}
async function cancel(request: CreditRequest) {
  const evidence = intervention()
  if (lock.value || !props.manage || request.state !== 'PENDING' || props.platformConsole && !evidence.reason) return
  const stamp = generation
  loading.value = true; readError.value = ''
  try {
    const checked = await fetchWorkCreditRequest(request.workId, request.requestId)
    if (stamp !== generation) return
    loading.value = false
    if (checked.principalId !== request.principalId || checked.type !== request.type || checked.state !== 'PENDING') { readError.value = '此邀请已变化，请重新读取。'; return }
    if (!props.manage || lock.value || !window.confirm('撤销所选待回应署名邀请？')) return
    await run({ action: props.platformConsole ? 'PLATFORM_WORK_ATTRIBUTION_CANCELLED' : 'WORK_ATTRIBUTION_CANCELLED', work: checked.workId, target: checked.requestId }, operation => submitWorkOperation(`${writePath(checked.workId)}/attribution-requests/${checked.requestId}`, 'DELETE', operation, { requestVersion: checked.revision, ...evidence }, checked.revision))
  }
  catch (error) { if (stamp === generation) readError.value = describeWorkError(error) }
  finally { if (stamp === generation) loading.value = false }
}
async function remove(credit: Credit) {
  const evidence = intervention()
  const self = !props.platformConsole && credit.principalId === props.principal
  if (lock.value || (!props.manage && !self) || (props.platformConsole && !evidence.reason)) return
  const stamp = generation
  loading.value = true; readError.value = ''
  try {
    const checked = await fetchWorkCredit(credit.workId, credit.attributionId)
    if (stamp !== generation) return
    loading.value = false
    if (checked.principalId !== credit.principalId || checked.type !== credit.type) { readError.value = '此署名已变化，请重新读取。'; return }
    if ((!props.manage && checked.principalId !== props.principal) || lock.value
      || !window.confirm(self ? '退出本人署名？原有归属和独立权限不受影响。' : '移除此署名？其对应的作者协作权限会同时失效。')) return
    const action = props.platformConsole ? 'PLATFORM_WORK_ATTRIBUTION_REMOVED' : checked.principalId === props.principal ? 'WORK_ATTRIBUTION_WITHDRAWN' : 'WORK_ATTRIBUTION_REMOVED'
    await run({ action, work: checked.workId, target: checked.attributionId }, operation => submitWorkOperation(`${writePath(checked.workId)}/attributions/${checked.attributionId}`, 'DELETE', operation, { attributionVersion: checked.revision, ...evidence }, checked.revision))
  }
  catch (error) { if (stamp === generation) readError.value = describeWorkError(error) }
  finally { if (stamp === generation) loading.value = false }
}
</script>

<template>
  <WorkspaceCard title="作品署名" icon="user">
    <p>署名须由当事人同意，不会授予作品所有权。项目作者需明确确认协作权限，并保持同一有效项目成员关系才能编辑该作品。</p>
    <div class="actions">
      <button class="button secondary" :disabled="lock" @click="view = 'CURRENT'; load()">读取当前署名</button>
      <button v-if="manage" class="button secondary" :disabled="lock" @click="view = 'REQUESTS'; load()">署名邀请记录</button>
      <button v-if="manage && !platformConsole" class="button secondary" :disabled="lock" @click="picker = 'AUTHOR'">添加作者</button>
      <button v-if="manage && !platformConsole" class="button secondary" :disabled="lock" @click="picker = 'CONTRIBUTOR'">添加贡献者</button>
    </div>
    <p v-if="loading || busy" role="status">正在处理署名…</p>
    <p v-if="message" role="status">{{ message }}</p>
    <p v-if="readError || problem" role="alert">{{ readError || problem }}</p>
    <div v-if="unresolved" class="actions"><button class="button secondary" :disabled="busy" @click="lookup">查询原操作</button><button class="button secondary" :disabled="busy" @click="dismiss">结束查证</button></div>
    <button v-else-if="manage && !platformConsole && retryInvite && problem" class="button secondary" :disabled="lock" @click="sendInvite()">重试邀请 {{ retryInvite.name }}</button>
    <ProjectInterventionFields
      v-if="platformConsole && manage && (credits?.length || requests?.length)"
      v-model:context="interventionContext" v-model:reason="interventionReason" :id-prefix="interventionId" :disabled="lock" />
    <p v-if="credits?.length === 0">暂无当前署名。</p>
    <template v-for="section in sections" :key="section.type">
      <section v-if="section.rows.length" :aria-label="labels[section.type]">
        <h4>{{ labels[section.type] }}</h4>
        <ul class="work-credit-list">
          <li v-for="credit in section.rows" :key="credit.attributionId">
            {{ credit.name }}
            <button v-if="manage && !platformConsole && work.owner.type === 'PROJECT' && credit.type === 'AUTHOR' && credit.principalId !== principal" class="button secondary" :disabled="lock" @click="requestAuthorEdit(credit)">请求确认协作权限</button>
            <button v-if="manage || !platformConsole && credit.principalId === principal" class="button secondary" :disabled="lock || platformConsole && !interventionReason.trim()" @click="remove(credit)">{{ !platformConsole && credit.principalId === principal ? '退出署名' : '移除署名' }}</button>
          </li>
        </ul>
      </section>
    </template>
    <p v-if="requests?.length === 0">暂无署名邀请。</p>
    <ul v-if="requests?.length" class="work-credit-list">
      <li v-for="request in requests" :key="request.requestId">{{ request.name }} · {{ labels[request.type] }} · {{ states[request.state] }} · 截止 {{ protectedLocalTime(request.expiresAt) }} <button v-if="manage && request.state === 'PENDING'" class="button secondary" :disabled="lock || platformConsole && !interventionReason.trim()" @click="cancel(request)">撤销此邀请</button></li>
    </ul>
    <button v-if="cursor" class="button secondary" :disabled="lock" @click="load(cursor)">下一页</button>
    <LazyResourcePicker v-if="manage && picker" :key="picker" :adapter="pickerAdapter" select-only auto-search @close="picker = undefined" @select="invite" />
  </WorkspaceCard>
</template>

<style scoped>
.work-credit-list {
  display: grid;
  gap: .65rem;
  overflow-wrap: anywhere;
  padding-inline-start: 1.4rem;
}
</style>
