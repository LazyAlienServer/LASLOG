<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '平台管理员 · LAS LOG' })
</script>

<template>
  <ManagementArea title="平台管理员" description="检查当前管理员和目标资格，保留最后可用管理员保护。">
    <template #default="scope">
      <WorkspaceCard title="管理员任免" icon="shield">
        <RecentPasswordPanel return-to="/admin/administrators" />
        <AdministratorGovernance @changed="scope.refresh()" />
      </WorkspaceCard>
    </template>
  </ManagementArea>
</template>
