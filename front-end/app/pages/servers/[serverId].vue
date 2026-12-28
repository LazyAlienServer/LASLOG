<script setup lang="ts">
definePageMeta({ middleware: ['session'], keepSessionView: true })
const viewKey = useKeptSessionViewKey()
useHead({ title: '服务器参与空间 · LAS LOG' })
const route = useRoute()
const id = computed(() => typeof route.params.serverId === 'string' && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(route.params.serverId) ? route.params.serverId.toLowerCase() : null)
</script>

<template>
  <div class="area-page">
    <SessionBoundary>
      <EntryAccess v-if="id" v-slot="{ entry, rechecking }" :key="viewKey" initialized refresh-on-resume>
        <ServerSpace v-if="entry.principalId" :key="`${id}:${entry.principalId}:${entry.relationship}`" :server-id="id" :entry="entry" :rechecking="rechecking" />
      </EntryAccess>
      <div v-else class="state-message">
        <h1>服务器引用无效</h1>
        <p>请从服务器列表重新选择。</p>
        <NuxtLink class="button secondary" to="/servers">返回服务器列表</NuxtLink>
      </div>
    </SessionBoundary>
  </div>
</template>
