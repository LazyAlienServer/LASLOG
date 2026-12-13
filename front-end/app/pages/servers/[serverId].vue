<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '服务器参与空间 · LAS LOG' })
const route = useRoute()
const id = computed(() => typeof route.params.serverId === 'string' && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(route.params.serverId) ? route.params.serverId : null)
</script>

<template>
  <div class="area-page">
    <PageHeading eyebrow="SERVER / 参与者空间" title="规则与我的访问" description="当前规则、申请记录和独立权益保持各自的事实与版本。">
      <template #actions>
        <NuxtLink class="button secondary" to="/servers">返回服务器列表</NuxtLink>
      </template>
    </PageHeading>
    <SessionBoundary return-to="/servers">
      <WorkspaceCard v-if="id" title="服务器规则与本人资格" icon="server">
        <ServerRulesPanel :key="id" :initial-server="id" />
      </WorkspaceCard>
      <div v-else class="state-message">
        <h2>服务器引用无效</h2>
        <p>请从服务器列表重新选择。没有发送无效引用请求。</p>
      </div>
    </SessionBoundary>
  </div>
</template>
