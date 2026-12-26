<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '作品管理 · LAS LOG' })
</script>

<template>
  <ManagementArea title="作品管理" description="默认展示已发布且当前社区可见的作品。草稿、私密及其他状态须主动选择授权范围。" :administrator="false">
    <PlatformGovernanceBoundary v-slot="{ login, recheck }">
      <PlatformGovernanceList :key="login" kind="works" :login="login" @invalidated="recheck" />
    </PlatformGovernanceBoundary>
  </ManagementArea>
</template>
