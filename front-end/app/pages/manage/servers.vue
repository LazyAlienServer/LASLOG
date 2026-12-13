<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '服务器管理 · LAS LOG' })
</script>

<template>
  <ManagementArea title="服务器管理" description="先选择你能管理的服务器，再处理配置、审核、权益与生命周期。" :administrator="false">
    <WorkspaceCard title="受管服务器" icon="server">
      <RecentPasswordPanel return-to="/manage/servers" />
      <ServerManagementPanel />
    </WorkspaceCard>
  </ManagementArea>
</template>
