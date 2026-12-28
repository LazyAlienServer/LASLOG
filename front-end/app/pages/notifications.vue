<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '通知中心 · LAS LOG' })
</script>

<template>
  <div class="area-page">
    <PageHeading eyebrow="INBOX / 留意与你有关的事" title="通知中心" description="待办根据当前业务状态更新。标为已读不等于完成待办。" />
    <SessionBoundary return-to="/notifications">
      <EntryAccess v-slot="{ entry }">
        <div class="notification-layout">
          <PersonalActions v-if="entry.principalId" :key="entry.principalId" :entry="entry" />
          <WorkspaceCard title="我的站内信箱" icon="bell">
            <NotificationPanel />
          </WorkspaceCard>
        </div>
      </EntryAccess>
    </SessionBoundary>
  </div>
</template>

<style scoped>
.notification-layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 20px;
}
</style>
