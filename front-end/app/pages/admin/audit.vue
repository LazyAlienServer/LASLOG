<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '审计与保留 · LAS LOG' })
</script>

<template>
  <ManagementArea title="审计与保留" description="检查已实现领域的保留治理，按明确范围生成普通审计 CSV。">
    <WorkspaceCard title="保留状态与审计导出" icon="file">
      <RecentPasswordPanel return-to="/admin/audit" />
      <RetentionAuditPanel />
    </WorkspaceCard>
  </ManagementArea>
</template>
