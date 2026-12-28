<script setup lang="ts">
import { fetchServerAccess } from '~/utils/server-rules'

const props = defineProps<{ visitor: boolean }>()
const servers = shallowRef<Awaited<ReturnType<typeof fetchServerAccess>> | null>(null)
const busy = ref(false)
const error = ref('')
const date = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' })
let live = true

async function load() {
  if (busy.value) return
  busy.value = true
  servers.value = null
  error.value = ''
  try {
    const result = await fetchServerAccess()
    if (live) servers.value = result
  } catch {
    if (live) error.value = '暂时无法确认你的服务器资格，请刷新重试。'
  } finally {
    busy.value = false
  }
}

onMounted(load)
onBeforeUnmount(() => { live = false })
</script>

<template>
  <WorkspaceCard title="可参与服务器" icon="server">
    <template #action>
      <button class="button secondary" :disabled="busy" @click="load">{{ busy ? '正在读取…' : '刷新服务器列表' }}</button>
    </template>
    <p v-if="error" role="alert" class="notice warning">{{ error }}</p>
    <template v-else-if="servers">
      <p v-if="props.visitor && !servers.qualificationOwnerAvailable" role="alert" class="notice warning">暂时无法核实访客资格，稍后请刷新。</p>
      <p v-else-if="!servers.items.length" class="state-message">目前没有你可以预览的服务器。</p>
      <div v-else class="server-card-grid">
        <NuxtLink v-for="server in servers.items" :key="server.serverId" :to="'/servers/' + server.serverId" class="server-tile">
          <ServerAccessBadge :status="server.status" :deadline="server.deadline" :observed-at="servers.observedAt" />
          <h3>{{ server.name }}</h3>
          <p v-if="server.status === 'BANNED'">{{ server.deadline ? '封禁至 ' + date.format(new Date(server.deadline)) : '永久封禁' }} · 查看申诉</p>
          <p v-else-if="server.status === 'COOLDOWN' && server.deadline">冷却至 {{ date.format(new Date(server.deadline)) }}</p>
          <p v-else-if="server.sourceCount">{{ server.sourceCount }} 份有效权益 · {{ server.supportedUntil ? '有效至 ' + date.format(new Date(server.supportedUntil)) : '永久' }}</p>
          <p v-else-if="server.status === 'RENEWING'">原权益已失效，续期仍待审核</p>
          <p v-else-if="server.status === 'PENDING'">查看或撤回申请</p>
          <p v-else>{{ server.intake === 'OPEN' ? '开放申请' : '暂不受理新申请' }}</p>
          <span class="server-tile-footer">{{ !server.rulesPublished ? '尚未发布规则' : server.rulesAccepted ? '已接受当前规则' : '查看当前规则' }}<AppIcon name="arrow" :size="18" /></span>
        </NuxtLink>
      </div>
    </template>
  </WorkspaceCard>
</template>
