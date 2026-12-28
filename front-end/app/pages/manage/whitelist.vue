<script setup lang="ts">
import { serverQueueId } from '~/utils/server-queues'
definePageMeta({ middleware: ['session'] })
useHead({ title: '白名单申请审核 · LAS LOG' })
const route = useRoute()
const target = computed(() => {
  const { serverId, applicationId } = route.query
  return typeof serverId === 'string' && serverQueueId(serverId) && typeof applicationId === 'string' && serverQueueId(applicationId)
    ? { serverId, applicationId } : null
})
</script>

<template>
  <ManagementArea title="白名单申请审核" description="在受管服务器间筛选首次与续期申请，逐条确认后提交。" :administrator="false">
    <EntryAccess v-slot="{ entry, rechecking }" initialized :refresh-on-resume="!!target">
      <WorkspaceCard v-if="target" title="查看原申请" icon="shield">
        <p v-if="rechecking" role="status">正在确认当前审核访问范围…</p>
        <WhitelistReviewPanel v-else :key="`${target.serverId}:${target.applicationId}:${entry.principalId}`" :server-ref="target.serverId" :viewer-principal="entry.principalId" :focus="{ id: target.applicationId }" />
        <NuxtLink class="button secondary" :to="{ path: '/manage/whitelist', query: { serverId: target.serverId } }">返回本服务器申请队列</NuxtLink>
      </WorkspaceCard>
      <p v-else-if="Object.hasOwn(route.query, 'applicationId')" role="alert">白名单申请链接无效。</p>
      <ServerQueuePanel v-else view="applications" title="申请队列" />
    </EntryAccess>
  </ManagementArea>
</template>
