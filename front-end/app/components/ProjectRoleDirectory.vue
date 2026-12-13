<script setup lang="ts">
import { personName } from '~/utils/known-principals'
import type { KnownPrincipal, KnownPrincipals } from '~/utils/known-principals'
import type { ProjectRole, ProjectAssignmentSummary, ProjectCapability } from '~/utils/project-roles'

defineProps<{
  disabled: boolean
  readOnly?: boolean
  canManage: boolean
  metadata: ProjectCapability[] | null
  roles: { items: ProjectRole[]; nextCursor: string | null } | null
  assignments: { items: ProjectAssignmentSummary[]; nextCursor: string | null } | null
  members: KnownPrincipals | null
}>()
const query = defineModel<string>('query', { required: true })
const administrator = defineModel<boolean>('administrator', { required: true })
const emit = defineEmits<{
  read: [kind: 'METADATA' | 'ROLES' | 'ADMIN' | 'ASSIGNMENTS' | 'MEMBERS', next?: boolean]
  inspectRole: [row: ProjectRole]
  inspectAssignment: [row: ProjectAssignmentSummary]
  selectTarget: [row: KnownPrincipal]
  newRole: []
}>()
</script>

<template>
  <div class="actions">
    <button
      class="button secondary"
      :disabled="disabled"
      @click="emit('read', 'METADATA')"
    >读取项目能力分类</button>
    <button
      class="button secondary"
      :disabled="disabled"
      @click="emit('read', 'ROLES')"
    >读取普通角色第一页</button>
    <button
      v-if="canManage"
      class="button secondary"
      :disabled="disabled"
      @click="emit('read', 'ADMIN')"
    >检查唯一项目管理员角色</button>
    <button
      class="button secondary"
      :disabled="disabled"
      @click="emit('read', 'ASSIGNMENTS')"
    >读取角色分配第一页</button>
  </div>
  <form v-if="!readOnly" class="entry-form" @submit.prevent="emit('read', 'MEMBERS')">
    <label for="project-role-query">按 @handle 或昵称查找项目角色目标</label>
    <input
      id="project-role-query"
      v-model="query"
      maxlength="64"
      autocomplete="off"
      :disabled="disabled"
    />
    <button class="button secondary" :disabled="disabled">搜索项目角色目标</button>
  </form>
  <div v-if="metadata" class="entry-confirm">
    <p
      v-for="row in metadata"
      :key="row.key"
    >{{ row.key }} · {{ row.classification }} · {{ row.implemented ? '已实现' : '未安装' }} · {{ row.assignable ? '可配置' : '不可授予' }}</p>
  </div>
  <div v-if="roles" class="entry-confirm">
    <div v-for="row in roles.items" :key="row.roleId">
      <p>{{ row.name }} · {{ row.roleId }} · {{ row.retired ? '已停用' : '未停用' }} · 管理员可分配 {{ row.administratorAssignable ? '是' : '否' }}</p>
      <button
        class="button secondary"
        :disabled="disabled"
        @click="emit('inspectRole', row)"
      >检查普通角色 {{ row.roleId }}</button>
    </div>
    <button
      v-if="roles.nextCursor"
      class="button secondary"
      :disabled="disabled"
      @click="emit('read', 'ROLES', true)"
    >读取下一页普通角色</button>
  </div>
  <button
    v-if="canManage"
    class="button secondary"
    :disabled="disabled"
    @click="emit('newRole')"
  >选择新建普通角色</button>
  <label v-if="canManage" class="checkbox-label">
    <input v-model="administrator" type="checkbox" :disabled="disabled" />检查／任免项目管理员分配（关闭则为普通角色）</label>
  <div v-if="assignments" class="entry-confirm">
    <div v-for="row in assignments.items" :key="row.assignmentId">
      <p>分配 {{ row.assignmentId }} · 主体 {{ personName(row) }} · 角色 {{ row.roleId ?? '唯一管理员角色' }} · 原截止 {{ row.expiresAt ?? '无期限' }} · 结束 {{ row.endedAt ?? '未记录结束' }}</p>
      <button
        class="button secondary"
        :disabled="disabled"
        @click="emit('inspectAssignment', row)"
      >检查角色分配 {{ row.assignmentId }}</button>
    </div>
    <button
      v-if="assignments.nextCursor"
      class="button secondary"
      :disabled="disabled"
      @click="emit('read', 'ASSIGNMENTS', true)"
    >读取下一页角色分配</button>
  </div>
  <div v-if="members" class="entry-confirm">
    <p v-if="!members.items.length" role="status">当前项目没有匹配的可分配人员。</p>
    <div v-for="row in members.items" :key="row.principalId">
      <p v-if="row.displayName && row.handle">@{{ row.handle }}</p>
      <button
        class="button secondary"
        :disabled="disabled"
        @click="emit('selectTarget', row)"
      >选择角色目标 {{ personName(row) }}</button>
    </div>
    <button
      v-if="members.nextCursor"
      class="button secondary"
      :disabled="disabled"
      @click="emit('read', 'MEMBERS', true)"
    >读取下一页角色目标成员</button>
  </div>
</template>
