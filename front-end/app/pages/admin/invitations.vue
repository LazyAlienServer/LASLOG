<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '邀请管理 · LAS LOG' })
</script>

<template>
  <ManagementArea title="邀请管理" description="签发基础、成员或限定资源范围的邀请，秘密仅在首次响应交付。">
    <WorkspaceCard title="平台入站邀请" icon="ticket">
      <RecentPasswordPanel return-to="/admin/invitations" />
      <InvitationAdministration />
      <ScopedInvitationAdministration />
    </WorkspaceCard>
  </ManagementArea>
</template>
