<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '审计与保留 · LAS LOG' })
</script>

<template>
  <ManagementArea v-slot="{ entry }" title="审计与保留" description="在线查阅普通审计摘要；需要导出时仍须单独确认并提供近期密码。">
    <div class="stack-cards">
      <AuditTrailPanel v-if="entry?.principalId" :key="entry.principalId" :principal-id="entry.principalId" />
      <WorkspaceCard title="保留状态与审计导出" icon="file">
        <RecentPasswordPanel return-to="/admin/audit" />
        <RetentionAuditPanel />
      </WorkspaceCard>
    </div>
  </ManagementArea>
</template>
