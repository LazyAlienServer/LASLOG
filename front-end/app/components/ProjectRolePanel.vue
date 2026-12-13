<script setup lang="ts">
import type { ProjectGovernance } from '~/utils/projects'
import {
  fetchProjectCapabilities,
  fetchProjectRoles,
  fetchProjectRole,
  fetchProjectAdministratorRole,
  fetchProjectAssignments,
  fetchProjectAssignment,
  saveProjectRole,
  retireProjectRole,
  configureProjectAdministrator,
  changeProjectAssignment,
  fetchRoleOperationByKey,
  fetchProjectRoleTargets,
} from '~/utils/project-roles'
import type {
  ProjectRole,
  ProjectAdministratorRole,
  ProjectAssignment,
  ProjectAssignmentSummary,
  ProjectCapability,
  RoleReceipt,
  RoleAction,
  RoleIntervention,
} from '~/utils/project-roles'
import type { InterventionContext } from '~/utils/project-owners'
import { personName } from '~/utils/known-principals'
import type { KnownPrincipal, KnownPrincipals } from '~/utils/known-principals'

const props = defineProps<{
  checked: ProjectGovernance
  owner: boolean
  disabled?: boolean
  readOnly?: boolean
  intervention?: boolean
}>()
const emit = defineEmits<{ changed: [] }>()

type Action = 'ROLE_SAVE' | 'ROLE_RETIRE' | 'ADMIN_CONFIG' | 'ASSIGN' | 'EXTEND' | 'REVOKE'

interface Command {
  checked: ProjectGovernance
  action: Action
  role: ProjectRole | null
  adminRole: ProjectAdministratorRole | null
  assignment: ProjectAssignment | null
  administrator: boolean
  name: string
  assignable: boolean
  keys: string[]
  principalId: string
  roleId: string | null
  expiresAt: string | null
  intervention?: RoleIntervention
  key: string
}

const metadata = shallowRef<ProjectCapability[] | null>(null)
const roles = shallowRef<{ items: ProjectRole[]; nextCursor: string | null } | null>(null)
const assignments = shallowRef<{ items: ProjectAssignmentSummary[]; nextCursor: string | null } | null>(null)
const members = shallowRef<KnownPrincipals | null>(null)
const role = shallowRef<ProjectRole | null>(null)
const adminRole = shallowRef<ProjectAdministratorRole | null>(null)
const assignment = shallowRef<ProjectAssignment | null>(null)
const query = ref('')
let activeQuery = ''
const selectedPerson = shallowRef<KnownPrincipal | null>(null)
const administrator = ref(false)
const action = ref<Action>('ROLE_SAVE')
const name = ref('')
const assignable = ref(false)
const keys = ref<string[]>([])
const roleId = ref<string | null>(null)
const expiresAt = ref('')
const context = ref<InterventionContext>('OWNER_REQUEST')
const interventionReason = ref('')

const { busy, error, command, receipt, confirmed, retryConfirmed, run, clearCommand, submit, lookup } =
  useProjectCommand<Command, RoleReceipt>({
    changed: () => emit('changed'),
    prepare() {
      if (props.disabled || props.readOnly) return null
      if (action.value === 'ASSIGN' && !selectedPerson.value) return null
      if ((action.value === 'EXTEND' || action.value === 'REVOKE') && !assignment.value) return null
      return {
        checked: props.checked,
        action: action.value,
        role: role.value,
        adminRole: adminRole.value,
        assignment: assignment.value,
        administrator: administrator.value,
        name: name.value,
        assignable: assignable.value,
        keys: [...keys.value],
        principalId: selectedPerson.value?.principalId ?? '',
        roleId: roleId.value,
        expiresAt: expiresAt.value.trim() || null,
        intervention: props.intervention ? { context: context.value, reason: interventionReason.value } : undefined,
        key: crypto.randomUUID(),
      }
    },
    execute: executeRole,
    lookup(original) {
      const wanted = expected(original)
      return fetchRoleOperationByKey(original.key, original.checked.projectId, wanted.action, wanted.target)
    },
    accepted() {
      roles.value = null
      assignments.value = null
      role.value = null
      assignment.value = null
    },
    failure: rejection => rejection
      ? '当前权限、委派、生命周期、版本或到期拒绝操作，请重查并重新确认；不自动重放。'
      : '角色治理结果未确认，可能已提交；保留原命令仅供原键读取或明确原样重试。',
    lookupError: '原角色回执尚未确认，不代表未提交；没有新命令。',
  })

const locked = computed(() => busy.value || !!props.disabled || !!command.value)

function clearDirectory() {
  metadata.value = null
  roles.value = null
  assignments.value = null
  members.value = null
  role.value = null
  adminRole.value = null
  assignment.value = null
  selectedPerson.value = null
}

function clear() {
  clearCommand()
  clearDirectory()
  name.value = ''
  keys.value = []
  roleId.value = null
  expiresAt.value = ''
  query.value = ''
  activeQuery = ''
}

function newRole() {
  role.value = null
  name.value = ''
  keys.value = []
  action.value = 'ROLE_SAVE'
  confirmed.value = false
}

function selectTarget(row: KnownPrincipal) {
  selectedPerson.value = row
  assignment.value = null
  action.value = 'ASSIGN'
  confirmed.value = false
}

function read(kind: 'METADATA' | 'ROLES' | 'ADMIN' | 'ASSIGNMENTS' | 'MEMBERS', next = false) {
  if (locked.value) return
  const cursor = next
    ? kind === 'ROLES'
      ? roles.value?.nextCursor
      : kind === 'ASSIGNMENTS'
        ? assignments.value?.nextCursor
        : members.value?.nextCursor
    : null
  if (next && !cursor) return
  const id = props.checked.projectId
  confirmed.value = false
  function failed() {
    clearDirectory()
    error.value = '当前角色、成员或委派范围不可读，请重查项目。未知与服务错误不是空集合。'
  }
  switch (kind) {
    case 'METADATA':
      return run(() => fetchProjectCapabilities(id), result => { metadata.value = result }, failed)
    case 'ROLES':
      return run(() => fetchProjectRoles(id, cursor), result => { roles.value = result }, failed)
    case 'ADMIN':
      return run(() => fetchProjectAdministratorRole(id), result => {
        adminRole.value = result
        keys.value = [...result.capabilities]
        action.value = 'ADMIN_CONFIG'
      }, failed)
    case 'ASSIGNMENTS':
      return run(() => fetchProjectAssignments(id, administrator.value, cursor), result => { assignments.value = result }, failed)
    case 'MEMBERS':
      if (!next) activeQuery = query.value.trim()
      members.value = null
      if (action.value === 'ASSIGN') selectedPerson.value = null
      return run(() => fetchProjectRoleTargets(id, cursor, activeQuery), result => { members.value = result }, failed)
  }
}

function inspectRole(row: ProjectRole) {
  if (locked.value) return
  role.value = null
  confirmed.value = false
  return run(
    () => fetchProjectRole(props.checked.projectId, row.roleId),
    result => {
      role.value = result
      name.value = result.name
      assignable.value = result.administratorAssignable
      keys.value = [...result.capabilities]
      roleId.value = result.roleId
      action.value = props.owner || props.intervention ? 'ROLE_SAVE' : 'ASSIGN'
    },
    () => { error.value = '角色当前详情或强版本未确认，不能编辑或分配旧角色。' },
  )
}

function inspectAssignment(row: ProjectAssignmentSummary) {
  if (locked.value) return
  assignment.value = null
  confirmed.value = false
  return run(
    () => fetchProjectAssignment(props.checked.projectId, administrator.value, row.assignmentId),
    result => {
      if (result.principalId !== row.principalId) throw new Error('Wrong holder')
      assignment.value = result
      selectedPerson.value = row
      roleId.value = result.roleId
      expiresAt.value = result.expiresAt ?? ''
      action.value = 'EXTEND'
    },
    () => { error.value = '分配当前详情或强版本未确认，不能延长或撤销旧检查。' },
  )
}

function expected(original: Command): { action: RoleAction; target?: string } {
  if (original.action === 'ROLE_SAVE')
    return { action: original.role ? 'PROJECT_ROLE_UPDATED' : 'PROJECT_ROLE_CREATED', target: original.role?.roleId }
  if (original.action === 'ROLE_RETIRE') return { action: 'PROJECT_ROLE_RETIRED', target: original.role?.roleId }
  if (original.action === 'ADMIN_CONFIG')
    return { action: 'PROJECT_ADMINISTRATOR_CONFIGURED', target: original.checked.projectId }
  return {
    action: original.administrator
      ? original.action === 'ASSIGN'
        ? 'PROJECT_ADMINISTRATOR_APPOINTED'
        : original.action === 'EXTEND'
          ? 'PROJECT_ADMINISTRATOR_EXTENDED'
          : 'PROJECT_ADMINISTRATOR_REVOKED'
      : original.action === 'ASSIGN'
        ? 'PROJECT_ROLE_ASSIGNED'
        : original.action === 'EXTEND'
          ? 'PROJECT_ROLE_ASSIGNMENT_EXTENDED'
          : 'PROJECT_ROLE_ASSIGNMENT_REVOKED',
    target: original.assignment?.assignmentId,
  }
}

function executeRole(original: Command) {
  if (original.action === 'ROLE_SAVE')
    return saveProjectRole(
      original.checked,
      original.role,
      original.name,
      original.assignable,
      original.keys,
      original.key,
      original.intervention,
    )
  if (original.action === 'ROLE_RETIRE' && original.role)
    return retireProjectRole(original.checked, original.role, original.key, original.intervention)
  if (original.action === 'ADMIN_CONFIG' && original.adminRole)
    return configureProjectAdministrator(
      original.checked,
      original.adminRole,
      original.keys,
      original.key,
      original.intervention,
    )
  if (['ASSIGN', 'EXTEND', 'REVOKE'].includes(original.action))
    return changeProjectAssignment(
      original.checked,
      original.administrator,
      original.action === 'ASSIGN' ? null : original.assignment,
      original.principalId,
      original.roleId,
      original.expiresAt,
      original.key,
      original.action === 'REVOKE',
      original.intervention,
    )
  throw new Error('Missing stable role inspection')
}

watch(
  [action, name, assignable, keys, selectedPerson, roleId, expiresAt],
  () => {
    confirmed.value = false
  },
  { deep: true },
)
watch([context, interventionReason], () => {
  confirmed.value = false
})
watch(administrator, () => {
  assignments.value = null
  assignment.value = null
  selectedPerson.value = null
  roleId.value = null
  confirmed.value = false
})
watch(
  query,
  () => {
    members.value = null
    if (action.value === 'ASSIGN') {
      selectedPerson.value = null
      confirmed.value = false
    }
  },
  { flush: 'sync' },
)
watch(() => props.checked, clear, { flush: 'sync' })
onBeforeUnmount(clear)
</script>

<template>
  <section class="entry-panel" aria-labelledby="project-role-heading" :aria-busy="busy">
    <p v-if="readOnly">当前只读，可检查已有角色／分配；不会提交角色治理或复活到期分配。</p>
    <h3 id="project-role-heading">分类角色与受控委派</h3>
    <p>只有一个负责人配置的管理员角色，可分配给多个当前成员。普通角色不能包含负责人或管理员治理；当前没有已安装的普通内容能力，不能以未来内容key授予权限。</p>
    <ProjectInterventionFields
      v-if="intervention"
      v-model:context="context"
      v-model:reason="interventionReason"
      id-prefix="project-role-intervention"
      :disabled="locked"
    />
    <ProjectRoleDirectory
      v-model:query="query"
      v-model:administrator="administrator"
      :disabled="locked"
      :read-only="readOnly"
      :can-manage="owner || !!intervention"
      :metadata="metadata"
      :roles="roles"
      :assignments="assignments"
      :members="members"
      @read="read"
      @inspect-role="inspectRole"
      @inspect-assignment="inspectAssignment"
      @select-target="selectTarget"
      @new-role="newRole"
    />
    <div v-if="assignment" class="entry-confirm">
      <p>已检查分配版本 {{ assignment.revision }}。仅延长仍有效的分配；到期后必须新ID，不复活旧分配。</p>
      <button
        class="button secondary"
        :disabled="locked"
        @click="action = 'EXTEND'"
      >选择延长已检查分配</button>
      <button
        class="button secondary"
        :disabled="locked"
        @click="action = 'REVOKE'"
      >选择撤销已检查分配</button>
    </div>
    <button
      v-if="(owner || intervention) && role && !role.retired"
      class="button secondary"
      :disabled="locked"
      @click="action = 'ROLE_RETIRE'"
    >选择停用已检查普通角色及依赖分配</button>
    <div v-if="!readOnly">
      <form v-if="!command" class="entry-confirm" @submit.prevent="submit()">
        <p>当前操作 {{ action }} · 所选角色 {{ roleId ?? '尚未选择' }} · 目标 {{ selectedPerson ? personName(selectedPerson) : '尚未选择' }}</p>
        <template v-if="action === 'ROLE_SAVE' && (owner || intervention)">
          <label for="project-role-name">内部普通角色名称（单行1–64码点，不是项目公开资料）</label>
          <input id="project-role-name" v-model="name" :disabled="busy || disabled" autocomplete="off" />
          <label class="checkbox-label">
            <input v-model="assignable" type="checkbox" :disabled="busy || disabled" />允许受委派管理员分配此普通角色</label>
          <p>当前ordinary分类未安装任何内容能力，本角色能力集合为空；不以字符串输入绕过分类。</p>
        </template>
        <template v-if="action === 'ADMIN_CONFIG' && (owner || intervention) && adminRole">
          <p>唯一管理员配置版本 {{ adminRole.revision }}，只选择已安装可委派管理能力。</p>
          <label
            v-for="item in metadata?.filter(row => row.classification === 'DELEGABLE_ADMIN' && row.implemented && row.assignable) ?? []"
            :key="item.key"
            class="checkbox-label"
          >
            <input v-model="keys" type="checkbox" :value="item.key" :disabled="busy || disabled" />{{ item.key }}</label>
        </template>
        <template v-if="action === 'ASSIGN' || action === 'EXTEND'">
          <p>普通角色使用上方已检查roleId；管理员使用唯一管理员角色。受委派管理员不能给自己或管理员同级授权。</p>
          <label for="project-assignment-expiry">明确到期UTC（例如2026-12-01T00:00:00Z；留空无期限）</label>
          <input id="project-assignment-expiry" v-model="expiresAt" :disabled="busy || disabled" autocomplete="off" />
        </template>
        <label class="checkbox-label">
          <input
            v-model="confirmed"
            type="checkbox"
            :disabled="busy || disabled || (action === 'ASSIGN' && !selectedPerson)"
          />确认对已检查的精确项目、角色／分配与版本执行所选动作，不新增管理层级或跨项目权限。</label>
        <button
          class="button secondary"
          :disabled="busy || disabled || !confirmed || (action === 'ASSIGN' && !selectedPerson)"
        >明确提交所选项目角色操作</button>
      </form>
    </div>
    <div v-if="command" class="entry-confirm">
      <p>保留原角色命令 {{ command.action }}，只在内存。</p>
      <button class="button secondary" :disabled="busy" @click="lookup">按原操作键只读检查角色回执</button>
      <label class="checkbox-label">
        <input v-model="retryConfirmed" type="checkbox" :disabled="busy" />确认只重试相同原角色、目标、能力、截止、版本与操作键。</label>
      <button class="button secondary" :disabled="busy || !retryConfirmed" @click="submit(true)">明确重试原项目角色命令</button>
      <button class="button secondary" :disabled="busy" @click="clear">放弃内存角色命令（不撤回已提交结果）</button>
    </div>
    <p
      v-if="receipt"
      role="status"
    >原角色回执 {{ receipt.action }} · {{ receipt.operationId }} · {{ receipt.targetId }}。不是当前分配／权限，通知意图不是投递。</p>
    <p v-if="busy" role="status">正在明确检查或提交角色治理。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
