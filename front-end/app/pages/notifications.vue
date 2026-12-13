<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '通知中心 · LAS LOG' })
</script>

<template>
  <div class="area-page">
    <PageHeading eyebrow="INBOX / 留意与你有关的事" title="通知中心" description="站内通知与白名单提醒。查看列表不会替你执行对应业务动作。" />
    <SessionBoundary return-to="/notifications">
      <EntryAccess>
        <WorkspaceCard title="我的站内信箱" icon="bell">
          <NotificationPanel :administrator="false" />
        </WorkspaceCard>
      </EntryAccess>
    </SessionBoundary>
  </div>
</template>
