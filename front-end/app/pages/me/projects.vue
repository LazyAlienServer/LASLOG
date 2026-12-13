<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '我的项目邀请 · LAS LOG' })
</script>

<template>
  <PersonalArea title="我的项目邀请" description="明确检查本人收到的定向邀请，接受只建立成员关系，不自动取得项目角色。">
    <EntryAccess>
      <WorkspaceCard title="本人定向邀请" icon="ticket">
        <ProjectInvitationPanel />
      </WorkspaceCard>
    </EntryAccess>
  </PersonalArea>
</template>
