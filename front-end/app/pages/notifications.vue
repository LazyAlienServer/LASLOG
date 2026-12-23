<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '通知中心 · LAS LOG' })
</script>

<template>
  <div class="area-page">
    <PageHeading eyebrow="INBOX / 留意与你有关的事" title="通知中心" description="待办根据当前业务状态更新。标为已读不等于完成待办。" />
    <SessionBoundary return-to="/notifications">
      <EntryAccess v-slot="{ entry }">
        <PersonalActions v-if="entry.principalId" :key="entry.principalId" :principal="entry.principalId" />
        <WorkspaceCard title="我的站内信箱" icon="bell">
          <NotificationPanel />
        </WorkspaceCard>
      </EntryAccess>
    </SessionBoundary>
  </div>
</template>
