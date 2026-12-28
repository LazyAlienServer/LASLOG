<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchProjectInvitationTargets, fetchProjectOperationByKey, issueProjectInvitation, qualifyProjectInvitationTargets } from '~/utils/project-invitations'
import type { ProjectReceipt, MembershipIntervention } from '~/utils/project-invitations'
import type { ProjectGovernance } from '~/utils/projects'
import { personName } from '~/utils/known-principals'
import type { KnownPrincipal } from '~/utils/known-principals'
import type { InterventionContext } from '~/utils/project-owners'
import type { MultipleResourcePickerAdapter, ResourceProjection } from '~/utils/resource-picker'

const props = defineProps<{ checked: ProjectGovernance; disabled?: boolean; intervention?: boolean }>()
const emit = defineEmits<{ changed: [], refresh: [] }>()
interface Recipient { target: ResourceProjection, receipt?: ProjectReceipt, refused?: boolean }
interface Command { checked: ProjectGovernance, target: ResourceProjection, intervention?: MembershipIntervention, key: string }
const recipients = shallowRef<readonly Recipient[]>([])
const picker = ref(false)
const selected = shallowRef<ResourceProjection | null>(null)
const command = shallowRef<Command | null>(null)
const confirmed = ref(false)
const retryConfirmed = ref(false)
const busy = ref(false)
const error = ref('')
let generation = 0
const context = ref<InterventionContext>('OWNER_REQUEST')
const reason = ref('')
const excluded = computed(() => recipients.value.map(({ target }) => ({ kind: target.kind, id: target.id })))

function projection(person: KnownPrincipal): ResourceProjection {
  return {
    kind: 'user', id: person.principalId, title: personName(person),
    summary: person.displayName && person.handle ? `@${person.handle}` : undefined,
    state: person.kind === 'VISITOR' ? '平台访客（接受时须为成员）' : '平台成员',
  }
}

const adapter = computed<MultipleResourcePickerAdapter>(() => {
  const project = props.checked.projectId
  return {
    kinds: ['user'],
    async search(_kind, q, _scope, next, signal) {
      const result = await fetchProjectInvitationTargets(project, next ?? null, q, signal)
      return { items: result.items.map(projection), next: result.nextCursor ?? undefined }
    },
    async qualify(target, signal) {
      const [person] = await qualifyProjectInvitationTargets(project, [target.id], signal)
      return person ? projection(person) : undefined
    },
    async qualifyMany(targets, signal) {
      return (await qualifyProjectInvitationTargets(project, targets.map(target => target.id), signal)).map(projection)
    },
  }
})

function add(targets: readonly ResourceProjection[]) {
  if (props.disabled || busy.value || command.value) return
  recipients.value = [...recipients.value, ...targets.map(target => ({ target }))]
  picker.value = false
  error.value = ''
}

function remove(id: string) {
  if (busy.value || command.value) return
  recipients.value = recipients.value.filter(row => row.target.id !== id)
  if (selected.value?.id === id) selected.value = null
}

function prepare(target: ResourceProjection) {
  if (props.disabled || busy.value || command.value) return
  selected.value = target
  confirmed.value = false
  error.value = ''
}

function clear() {
  generation++
  picker.value = false
  recipients.value = []
  selected.value = null
  command.value = null
  confirmed.value = false
  retryConfirmed.value = false
  reason.value = ''
  error.value = ''
  busy.value = false
}

function outcome(target: ResourceProjection, receipt?: ProjectReceipt) {
  recipients.value = recipients.value.map(row => row.target.id === target.id
    ? { target, ...(receipt ? { receipt } : { refused: true }) } : row)
}

async function submit(retry = false) {
  if (busy.value || (!retry && props.disabled)) return
  const original = retry ? command.value : selected.value && confirmed.value && !command.value
    ? { checked: props.checked, target: selected.value, key: crypto.randomUUID(),
        intervention: props.intervention ? { checked: props.checked, context: context.value, reason: reason.value } : undefined }
    : null
  if (!original || (retry && !retryConfirmed.value)) return
  const current = ++generation
  command.value = original
  selected.value = null
  confirmed.value = false
  retryConfirmed.value = false
  busy.value = true
  error.value = ''
  emit('changed')
  try {
    const result = await issueProjectInvitation(original.checked, original.target.id, original.key, original.intervention)
    if (current === generation) {
      outcome(original.target, result)
      command.value = null
    }
  } catch (value) {
    if (current !== generation) return
    if (value instanceof ApiFailure && value.kind === 'http' && value.status !== null && value.status < 500) {
      command.value = null
      if (value.status === 401 || value.status === 403) recipients.value = []
      else outcome(original.target)
      error.value = '当前权限、目标或版本拒绝本次邀请；请重查项目并重新确认，不自动重发。'
    } else error.value = '签发结果尚未确认，可能已提交。只能只读检查原操作键或明确重试原命令。'
  } finally {
    if (current === generation) busy.value = false
  }
}

async function lookup() {
  if (!command.value || busy.value) return
  const original = command.value
  const current = ++generation
  busy.value = true
  error.value = ''
  try {
    const result = await fetchProjectOperationByKey(original.key)
    if (result.projectId !== original.checked.projectId || result.action !== (original.intervention ? 'PROJECT_MEMBER_INVITATION_ISSUED' : 'INVITATION_ISSUED')) throw new Error('Wrong original issue receipt')
    if (current === generation) {
      outcome(original.target, result)
      command.value = null
    }
  } catch (value) {
    if (current !== generation) return
    if (value instanceof ApiFailure && [401, 403].includes(value.status ?? 0)) {
      command.value = null
      recipients.value = []
      retryConfirmed.value = false
    }
    error.value = '未取得原签发回执，不代表未签发；没有新建或重放邀请。'
  } finally {
    if (current === generation) busy.value = false
  }
}

watch([() => props.checked.projectId, () => props.intervention], clear, { flush: 'sync' })
watch(() => props.checked, () => {
  picker.value = false
  selected.value = null
  confirmed.value = false
}, { flush: 'sync' })
watch(() => props.disabled, (disabled) => {
  if (!disabled) return
  picker.value = false
  selected.value = null
  confirmed.value = false
}, { flush: 'sync' })
watch([context, reason], () => { confirmed.value = false })
onBeforeUnmount(clear)
</script>

<template>
  <section class="entry-panel" aria-labelledby="project-invitation-issue-heading" :aria-busy="busy">
    <h3 id="project-invitation-issue-heading">签发7天定向成员邀请</h3>
    <p>可跨多次搜索选择人员，每次确认最多20人。选择不会签发邀请，每位受邀者须分别确认后发送；只有接受时的当前平台成员才能加入。</p>
    <ProjectInterventionFields v-if="intervention" v-model:context="context" v-model:reason="reason" id-prefix="project-invitation-issue" :disabled="busy || disabled || !!command" />
    <button type="button" class="button secondary" :disabled="busy || disabled || !!command" @click="picker = true">选择项目邀请对象</button>
    <button v-if="disabled && !command && recipients.some(row => !row.receipt)" type="button" class="button secondary" :disabled="busy" @click="emit('refresh')">刷新项目治理后继续</button>
    <ResourcePicker v-if="picker" :adapter="adapter" :excluded="excluded" multiple select-only @close="picker = false" @select-many="add" />
    <ul v-if="recipients.length" aria-label="待处理及已签发的项目邀请">
      <li v-for="row in recipients" :key="row.target.id" class="entry-confirm">
        <p>{{ row.target.title }}<template v-if="row.target.summary"> · {{ row.target.summary }}</template> · {{ row.target.state }}</p>
        <p v-if="row.receipt" role="status">签发原回执 {{ row.receipt.operationId }} · 邀请引用 {{ row.receipt.targetId }}。只记录通知意图，不是已投递。</p>
        <template v-else>
          <p v-if="row.refused">本次未签发，可重查权限后单独尝试。</p>
          <button type="button" class="button secondary" :disabled="busy || disabled || !!command" @click="prepare(row.target)">准备邀请 {{ row.target.title }}</button>
          <button type="button" class="button secondary" :disabled="busy || !!command" :aria-label="`移出选择：${row.target.title}`" @click="remove(row.target.id)">移出选择</button>
        </template>
      </li>
    </ul>
    <form v-if="selected && !command" class="entry-confirm" @submit.prevent="submit()">
      <p>已核对目标 {{ selected.title }} · 治理版本 {{ checked.managementVersion }}</p>
      <label class="checkbox-label">
        <input v-model="confirmed" type="checkbox" :disabled="busy || disabled" />确认只向 {{ selected.title }} 签发7天定向邀请，不授予成员关系或角色。
      </label>
      <button class="button secondary" :disabled="busy || disabled || !confirmed">明确签发项目成员邀请</button>
    </form>
    <div v-if="command" class="entry-confirm">
      <p>原签发目标 {{ command.target.title }}，原治理版本 {{ command.checked.managementVersion }}；命令仅在内存。</p>
      <button class="button secondary" :disabled="busy" @click="lookup">按原操作键只读检查签发回执</button>
      <label class="checkbox-label"><input v-model="retryConfirmed" type="checkbox" :disabled="busy" />确认仅重试相同原目标、版本及操作键，不新建命令。</label>
      <button class="button secondary" :disabled="busy || !retryConfirmed" @click="submit(true)">明确重试原邀请签发</button>
      <button class="button secondary" :disabled="busy" @click="clear">放弃内存签发命令（不撤回已提交结果）</button>
    </div>
    <p v-if="busy" role="status">正在检查或签发，请等待。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
