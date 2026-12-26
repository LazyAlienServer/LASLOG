<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '白名单申请审核 · LAS LOG' })
</script>

<template>
  <ManagementArea title="白名单申请审核" description="在受管服务器间筛选首次与续期申请，逐条确认后提交。" :administrator="false">
    <EntryAccess initialized>
      <ServerQueuePanel view="applications" title="申请队列" />
    </EntryAccess>
  </ManagementArea>
</template>
