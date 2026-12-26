<script setup lang="ts">
import type { ExecutionReference } from '~/utils/game-execution'
import { adminReference } from '~/utils/admin-history'
definePageMeta({ middleware: ['session'] })
useHead({ title: '成员访问治理 · LAS LOG' })
const execution = shallowRef<ExecutionReference | null>(null)
const route = useRoute()
const member = computed(() => adminReference(route.query.principalId) ? route.query.principalId : '')
</script>

<template>
  <ManagementArea title="成员访问治理" description="对已知 LAS LOG 主体检查变更影响，再明确暂停、恢复或移除成员关系。">
    <template #default="scope">
      <WorkspaceCard v-if="scope.entry?.initialization.state === 'READY'" title="平台治理人员查询" icon="users">
        <PeopleDirectoryPanel :key="`${scope.entry.principalId ?? ''}:${member}`" governance :initial-reference="member" />
        <NuxtLink v-if="member" class="text-link" :to="{ path: '/admin/visitor-access', query: { principalId: member } }">查看此人的访客授权</NuxtLink>
      </WorkspaceCard>
      <WorkspaceCard title="访问与成员关系" icon="users">
        <RecentPasswordPanel return-to="/admin/members" />
        <p class="notice">治理查询不搜索 SSO 账号。访问变更仍须按不可变主体引用单独检查，不以显示名替代。</p>
        <PlatformAccessGovernance :key="member" :initial-target="member" @execution="execution = $event" @changed="scope.refresh()" />
        <GameExecutionState v-if="execution" :key="execution.reference" :checked="execution" />
      </WorkspaceCard>
    </template>
  </ManagementArea>
</template>
