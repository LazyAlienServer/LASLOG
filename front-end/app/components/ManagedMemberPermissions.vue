<script setup lang="ts">
import type { GovernancePerson } from '~/utils/people'
import { assignmentStates } from '~/utils/admin-history'
import { fetchMemberGrants, fetchMemberServerAppointments } from '~/utils/managed-members'
import { personName } from '~/utils/known-principals'
import { protectedLocalTime } from '~/utils/protected-page'
import { visitorLabel } from '~/utils/visitor-assignments'

defineProps<{ viewer: string; person: GovernancePerson & { platformAppointment: boolean } }>()
const section = ref<'grants' | 'appointments' | 'explain'>('grants')
const sections = { grants: '访客授权', appointments: '服务器任命', explain: '权限诊断' } as const
</script>

<template>
  <section class="entry-panel" aria-label="权限与授权">
    <p>平台管理员任命：<strong>{{ person.platformAppointment ? '有当前任命' : '无当前任命' }}</strong>。任命本身不是对某次业务操作的授权。<NuxtLink to="/admin/administrators" class="text-link" no-prefetch>查看平台管理员</NuxtLink></p>
    <div class="permission-choices">
      <button v-for="(label, key) in sections" :key="key" class="button secondary" type="button" :aria-pressed="section === key" @click="section = key">{{ label }}</button>
    </div>
    <template v-if="section === 'grants'">
      <p>这些独立记录不能证明资源准入。续期或撤销继续使用访客授权的业务流程。</p>
      <ManagedMemberWindow :load="cursor => fetchMemberGrants(person.principalId, cursor)" empty="没有可读取的访客授权记录。">
        <template #default="{ rows }">
          <ul class="entry-form">
            <li v-for="row in rows" :key="row.assignmentId">
              {{ visitorLabel(row.capability) }} · {{ assignmentStates[row.state] }} · {{ row.expiresAt ? protectedLocalTime(row.expiresAt) : '无固定期限' }}
              <NuxtLink class="text-link" :to="{ path: '/admin/visitor-access', query: { principalId: person.principalId, scopeType: row.scopeType, scopeId: row.scopeId } }" no-prefetch>核对此资源的授权</NuxtLink>
            </li>
          </ul>
        </template>
      </ManagedMemberWindow>
      <NuxtLink class="text-link" :to="{ path: '/admin/visitor-access', query: { principalId: person.principalId } }" no-prefetch>管理该人员的访客授权</NuxtLink>
    </template>
    <ManagedMemberWindow v-else-if="section === 'appointments'" :load="() => fetchMemberServerAppointments(person.principalId)" empty="当前可见范围内没有服务器任命。" preview>
      <template #default="{ rows }">
        <ul class="entry-form">
          <li v-for="row in rows" :key="row.serverId">{{ row.serverName }} · 有当前任命<template v-if="row.expiresAt"> · {{ protectedLocalTime(row.expiresAt) }}</template></li>
        </ul>
      </template>
    </ManagedMemberWindow>
    <AuthorizationPanel v-else :own-principal-id="viewer" :target="person.principalId" :target-name="personName(person)" />
  </section>
</template>

<style scoped>
.permission-choices {
  display: flex;
  flex-wrap: wrap;
  gap: .5rem;
}

.permission-choices button[aria-pressed="true"] {
  border-color: var(--color-primary);
  font-weight: 600;
}
</style>
