<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '服务器封禁与申诉 · LAS LOG' })
const route = useRoute()
const view = computed(() => route.query.tab === 'appeals' ? 'appeals' : 'bans')
</script>

<template>
  <ManagementArea title="服务器封禁与申诉" description="分别核对封禁和申诉。封禁不会删除权益，解封也不会授予白名单。" :administrator="false">
    <EntryAccess initialized>
      <RecentPasswordPanel return-to="/manage/server-moderation" />
      <nav class="resource-tabs" aria-label="服务器治理记录类型">
        <NuxtLink :class="{ 'is-active': view === 'bans' }" :aria-current="view === 'bans' ? 'page' : undefined" :to="{ query: { tab: 'bans', serverId: route.query.serverId, principalId: route.query.principalId } }">封禁</NuxtLink>
        <NuxtLink :class="{ 'is-active': view === 'appeals' }" :aria-current="view === 'appeals' ? 'page' : undefined" :to="{ query: { tab: 'appeals', serverId: route.query.serverId, principalId: route.query.principalId } }">申诉</NuxtLink>
      </nav>
      <ServerQueuePanel :key="view" :view="view" :title="view === 'bans' ? '封禁记录' : '申诉队列'" />
    </EntryAccess>
  </ManagementArea>
</template>
