<script setup lang="ts">
import { personName } from '~/utils/known-principals'
import type { KnownPrincipal, KnownPrincipals } from '~/utils/known-principals'
import type { ProjectGovernance } from '~/utils/projects'
import type { InterventionContext } from '~/utils/project-owners'
import { changeProjectAssignment, fetchProjectAdministratorTargets, fetchProjectAssignment, fetchProjectAssignments, fetchRoleOperationByKey } from '~/utils/project-roles'
import type { ProjectAssignment, ProjectAssignmentSummary, RoleAction, RoleIntervention, RoleReceipt } from '~/utils/project-roles'

const props = defineProps<{ checked: ProjectGovernance; disabled?: boolean; readOnly?: boolean; intervention?: boolean }>()
const emit = defineEmits<{ changed: [] }>()

interface Command {
  checked: ProjectGovernance
  action: RoleAction
  assignment: ProjectAssignment | null
  principalId: string
  expiresAt: string | null
  intervention?: RoleIntervention
  key: string
}

const appointed = 'PROJECT_ADMINISTRATOR_APPOINTED'
const extended = 'PROJECT_ADMINISTRATOR_EXTENDED'
const revoked = 'PROJECT_ADMINISTRATOR_REVOKED'
const labels = { [appointed]: '任命', [extended]: '变更期限', [revoked]: '撤销' }
const assignments = shallowRef<{ items: ProjectAssignmentSummary[]; nextCursor: string | null } | null>(null)
const candidates = shallowRef<KnownPrincipals | null>(null)
const inspection = shallowRef<ProjectAssignment | null>(null)
const action = ref<RoleAction>(appointed)
const selected = shallowRef<KnownPrincipal | null>(null)
const query = ref('')
let activeQuery = ''
const expiresAt = ref('')
const context = ref<InterventionContext>('OWNER_REQUEST')
const reason = ref('')

const { busy, error, command, receipt, confirmed, retryConfirmed, run, clearCommand, submit, lookup } =
  useProjectCommand<Command, RoleReceipt>({
    changed: () => emit('changed'),
    prepare() {
      if (props.disabled || props.readOnly || !selected.value || (action.value !== appointed && !inspection.value)) return null
      return { checked: props.checked, action: action.value, assignment: inspection.value, principalId: selected.value.principalId, expiresAt: action.value === revoked ? null : expiresAt.value.trim() || null, intervention: props.intervention ? { context: context.value, reason: reason.value } : undefined, key: crypto.randomUUID() }
    },
    execute: original => changeProjectAssignment(original.checked, original.action, original.assignment, original.principalId, original.expiresAt, original.key, original.intervention),
    lookup: original => fetchRoleOperationByKey(original.key, original.checked.projectId, original.action, original.assignment?.assignmentId),
    accepted: clearDirectory,
    failure: rejection => rejection ? '当前权限、生命周期、版本或期限拒绝操作。请重新检查；不会自动重试。' : '任命操作结果未确认。可以读取原回执或明确重试完全相同的原命令。',
    lookupError: '原回执尚未确认，不代表未提交。',
  })
const locked = computed(() => busy.value || props.disabled || !!command.value)

function clearSelected() {
  selected.value = null
  inspection.value = null
  action.value = appointed
  expiresAt.value = ''
  confirmed.value = false
}
function clearDirectory() {
  assignments.value = null
  candidates.value = null
  clearSelected()
}
function clear() {
  clearCommand()
  clearDirectory()
  query.value = ''
  activeQuery = ''
}
function failed() {
  clearDirectory()
  error.value = '当前任命名单或目标不可读。请重新检查项目；读取失败不代表没有记录。'
}
function list(next = false) {
  if (locked.value) return
  const cursor = next ? assignments.value?.nextCursor : null
  if (next && !cursor) return
  return run(() => fetchProjectAssignments(props.checked.projectId, cursor), result => { assignments.value = result }, failed)
}
function search(next = false) {
  if (locked.value || props.readOnly) return
  const cursor = next ? candidates.value?.nextCursor : null
  if (next && !cursor) return
  if (!next) activeQuery = query.value.trim()
  const searchTerm = activeQuery
  return run(() => fetchProjectAdministratorTargets(props.checked.projectId, cursor, searchTerm), result => {
    if (query.value.trim() === searchTerm) candidates.value = result
  }, failed)
}
function select(row: KnownPrincipal) {
  clearSelected()
  selected.value = row
}
function inspect(row: ProjectAssignmentSummary) {
  if (locked.value) return
  clearSelected()
  return run(() => fetchProjectAssignment(props.checked.projectId, row.assignmentId), result => {
    if (row.principalId !== result.principalId) throw new Error('Unexpected appointment principal')
    inspection.value = result
    selected.value = row
    expiresAt.value = result.expiresAt ?? ''
    action.value = extended
  }, failed)
}
watch([action, expiresAt, context, reason], () => { confirmed.value = false }, { flush: 'sync' })
watch(query, () => {
  candidates.value = null
  if (action.value === appointed) clearSelected()
}, { flush: 'sync' })
watch(() => props.checked, clear, { flush: 'sync' })
onBeforeUnmount(clear)
</script>

<template>
  <section class="entry-panel" aria-label="项目管理员任命" :aria-busy="busy">
    <h3>项目管理员任命</h3>
    <p>在任且仍有资格的项目管理员可以与负责人一样处理日常管理，并只读日常审计。任免与其他核心治理仍由负责人执行；平台干预需要独立理由。</p>
    <p v-if="readOnly">当前只读，不能修改任命或恢复到期权限。</p>
    <button class="button secondary" :disabled="locked" @click="list()">读取管理员任命第一页</button>
    <div v-if="assignments" class="entry-confirm">
      <p v-if="!assignments.items.length">当前查询没有任命记录。</p>
      <div v-for="row in assignments.items" :key="row.assignmentId">
        <p>{{ personName(row) }} · 任命 {{ row.createdAt }} · 到期 {{ row.expiresAt ?? '无期限' }} · 撤销 {{ row.endedAt ?? '未记录' }}</p>
        <button class="button secondary" :disabled="locked" @click="inspect(row)">检查 {{ personName(row) }} 的任命</button>
      </div>
      <button v-if="assignments.nextCursor" class="button secondary" :disabled="locked" @click="list(true)">读取下一页管理员任命</button>
    </div>
    <form v-if="!readOnly" class="entry-form" @submit.prevent="search()">
      <label :for="intervention ? 'intervention-admin-query' : 'project-admin-query'">按 @handle 或昵称查找管理员候选人</label>
      <input :id="intervention ? 'intervention-admin-query' : 'project-admin-query'" v-model="query" maxlength="64" autocomplete="off" :disabled="locked" />
      <button class="button secondary" :disabled="locked">搜索管理员候选人</button>
    </form>
    <div v-if="candidates" class="entry-confirm">
      <p v-if="!candidates.items.length">没有匹配的当前项目成员。</p>
      <button v-for="person in candidates.items" :key="person.principalId" class="button secondary" :disabled="locked" @click="select(person)">选择任命 {{ personName(person) }}</button>
      <button v-if="candidates.nextCursor" class="button secondary" :disabled="locked" @click="search(true)">读取下一页管理员候选人</button>
    </div>
    <p v-if="inspection && selected" class="entry-confirm">{{ personName(selected) }} · 任命版本 {{ inspection.revision }} · 到期 {{ inspection.expiresAt ?? '无期限' }} · 撤销 {{ inspection.endedAt ?? '未记录' }}</p>
    <form v-if="!readOnly && !command && selected && !inspection?.endedAt" class="entry-confirm" @submit.prevent="submit()">
      <p>当前操作：{{ labels[action] }} · 目标 {{ personName(selected) }}</p>
      <label v-if="inspection">操作 <select v-model="action" :disabled="locked"><option :value="extended">变更期限</option><option :value="revoked">撤销</option></select></label>
      <label v-if="action !== revoked">到期 UTC（如 2027-12-01T00:00:00Z；留空无期限） <input v-model="expiresAt" :disabled="locked" autocomplete="off" /></label>
      <ProjectInterventionFields v-if="intervention" v-model:context="context" v-model:reason="reason" id-prefix="project-admin-intervention" :disabled="locked" />
      <label class="checkbox-label"><input v-model="confirmed" type="checkbox" :disabled="locked" />确认对所选成员和已检查版本执行此操作。</label>
      <button class="button secondary" :disabled="locked || !confirmed">明确提交管理员任命操作</button>
    </form>
    <div v-if="command" class="entry-confirm">
      <p>仅在内存中保留原命令：{{ labels[command.action] }}。</p>
      <button class="button secondary" :disabled="busy" @click="lookup">按原操作键只读检查任命回执</button>
      <label class="checkbox-label"><input v-model="retryConfirmed" type="checkbox" :disabled="busy" />确认原样重试，保留目标、期限、版本、理由与操作键。</label>
      <button class="button secondary" :disabled="busy || !retryConfirmed" @click="submit(true)">明确重试原任命命令</button>
      <button class="button secondary" :disabled="busy" @click="clear">放弃内存命令（不撤回已提交结果）</button>
    </div>
    <p v-if="receipt" role="status">任命回执 {{ receipt.action }} · {{ receipt.operationId }}。不是当前任命状态；已记录通知意图，不代表送达。</p>
    <p v-if="busy" role="status">正在核验或提交管理员任命。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
