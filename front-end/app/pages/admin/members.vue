<script setup lang="ts">
import type { ExecutionReference } from '~/utils/game-execution'
definePageMeta({ middleware: ['session'] })
useHead({ title: '成员访问治理 · LAS LOG' })
const execution = shallowRef<ExecutionReference | null>(null)
</script>

<template>
  <ManagementArea title="成员访问治理" description="对已知 LAS LOG 主体检查变更影响，再明确暂停、恢复或移除成员关系。"><template #default="scope"><WorkspaceCard title="访问与成员关系" icon="users"><RecentPasswordPanel return-to="/admin/members" /><p class="notice">当前接口按已知主体引用检查，不提供跨 SSO 用户搜索。请核对不可变主体，勿以显示名替代。</p><PlatformAccessGovernance @execution="execution = $event" @changed="scope.refresh()" /><GameExecutionState v-if="execution" :key="execution.reference" :checked="execution" /></WorkspaceCard></template></ManagementArea>
</template>
