<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '作品管理 · LAS LOG' })
const { departing, accessRevision } = useGovernanceListDeparture()
</script>

<template>
  <ManagementArea title="作品管理" description="默认展示已发布且当前社区可见的作品。草稿、私密及其他状态须主动选择授权范围。" :administrator="false">
    <PlatformGovernanceBoundary :key="accessRevision" v-slot="{ login, recheck }">
      <PlatformGovernanceList v-if="!departing" :key="login" kind="works" :login="login" @invalidated="recheck" />
    </PlatformGovernanceBoundary>
  </ManagementArea>
</template>
