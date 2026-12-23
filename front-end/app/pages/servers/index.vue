<script setup lang="ts">
import { fetchAvailableServers } from '~/utils/server-rules'
import type { AvailableServers } from '~/utils/server-rules'

definePageMeta({ middleware: ['session'] })
useHead({ title: '服务器 · LAS LOG' })
const { canManage } = useOverview()
const servers = shallowRef<AvailableServers | null>(null)
const busy = ref(false)
const error = ref('')
let generation = 0

async function load() {
  const current = ++generation
  servers.value = null
  busy.value = true
  error.value = ''
  try {
    const result = await fetchAvailableServers()
    if (current === generation) servers.value = result
  } catch {
    if (current === generation) error.value = '服务器列表暂不可用。请检查当前成员关系或访客资格后重新读取。'
  } finally {
    if (current === generation) busy.value = false
  }
}

onBeforeUnmount(() => {
  generation++
})
</script>

<template>
  <div class="area-page">
    <PageHeading eyebrow="SERVER SPACE / 连接共同的世界" title="服务器" description="从当前可参与的服务器开始，查看规则、申请、权益与申诉。">
      <template #actions>
        <NuxtLink v-if="canManage('SERVER')" to="/manage/servers" class="button secondary">
          <AppIcon name="settings" :size="18" />服务器管理</NuxtLink>
      </template>
    </PageHeading>
    <SessionBoundary return-to="/servers">
      <EntryAccess>
        <WorkspaceCard title="可参与服务器" icon="server">
          <template #action>
            <button class="button secondary" :disabled="busy" @click="load">{{ busy ? '正在读取…' : '读取服务器列表' }}</button>
          </template>
          <p v-if="servers === null && !error">列表按当前成员关系、独立访客资格和服务器状态返回，不代表已获白名单。</p>
          <p v-if="servers?.items.length === 0" class="state-message">当前没有可预览的服务器。请检查平台关系或独立服务器资格。</p>
          <div v-if="servers?.items.length" class="server-card-grid">
            <NuxtLink
              v-for="server in servers.items"
              :key="server.serverId"
              :to="`/servers/${server.serverId}`"
              class="server-tile"
            >
              <span class="server-tile-symbol">
                <AppIcon name="cube" :size="36" />
              </span>
              <span class="status-tag">参与者空间</span>
              <h3>{{ server.name }}</h3>
              <p>规则 · 申请与续期 · 白名单权益</p>
              <span class="server-tile-footer">查看当前规则与本人状态<AppIcon name="arrow" :size="18" />
              </span>
            </NuxtLink>
          </div>
          <p v-if="error" role="alert" class="notice warning">{{ error }}</p>
        </WorkspaceCard>
        <p class="page-footnote">已有历史但不在当前列表中？<NuxtLink to="/server-rules">使用原服务器引用检查本人历史</NuxtLink>
        </p>
      </EntryAccess>
    </SessionBoundary>
  </div>
</template>
