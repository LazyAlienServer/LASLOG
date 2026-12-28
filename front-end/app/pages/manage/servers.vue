<script setup lang="ts">
import { serverQueueId } from '~/utils/server-queues'
definePageMeta({ middleware: ['session'] })
useHead({ title: '服务器管理 · LAS LOG' })
const route = useRoute()
const server = computed(() => serverQueueId(route.query.serverId) ? route.query.serverId.toLowerCase() : '')
const assignment = computed(() => serverQueueId(route.query.assignment) ? route.query.assignment.toLowerCase() : '')
</script>

<template>
  <ManagementArea title="服务器管理" description="先选择你能管理的服务器，再处理配置、审核、权益与生命周期。" :administrator="false">
    <ServerQueuePanel v-if="!server" view="summary" title="受管服务器概览" />
    <WorkspaceCard title="服务器操作" icon="server">
      <NuxtLink v-if="server" to="/manage/servers" class="text-link">返回服务器概览</NuxtLink>
      <RecentPasswordPanel return-to="/manage/servers" />
      <ServerManagementPanel :key="`${server}:${assignment}`" :initial-server="server" :initial-assignment="assignment" />
    </WorkspaceCard>
  </ManagementArea>
</template>
