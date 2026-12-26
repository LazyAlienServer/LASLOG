<script setup lang="ts">
import type { AdminAssignment } from '~/utils/admin-history'
definePageMeta({ middleware: ['session'] })
useHead({ title: '访客授权 · LAS LOG' })
const selected = shallowRef<AdminAssignment | null>(null)
const history = useTemplateRef('history')
</script>

<template>
  <ManagementArea title="访客授权" description="按资源及独立来源管理访客资格；成员关系变化不会自动清除独立访客授权。">
    <div class="stack-cards">
      <WorkspaceCard title="访客授权记录" icon="key">
        <VisitorHistoryPanel ref="history" @selected="selected = $event" />
      </WorkspaceCard>
      <WorkspaceCard title="检查与变更独立授权" icon="key">
        <RecentPasswordPanel return-to="/admin/visitor-access" />
        <VisitorAssignmentPanel administrator :history-selection="selected" @changed="history?.reload()" />
      </WorkspaceCard>
    </div>
  </ManagementArea>
</template>
