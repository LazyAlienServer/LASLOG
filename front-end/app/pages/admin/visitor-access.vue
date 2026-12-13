<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '访客授权 · LAS LOG' })
</script>

<template>
  <ManagementArea title="访客授权" description="按资源及独立来源管理访客资格；成员关系变化不会自动清除独立访客授权。">
    <WorkspaceCard title="资源范围授权" icon="key">
      <RecentPasswordPanel return-to="/admin/visitor-access" />
      <VisitorAssignmentPanel administrator />
    </WorkspaceCard>
  </ManagementArea>
</template>
