<script setup lang="ts">
import { fetchServerGatewayBindings } from '~/utils/gateways'
import type { ServerGatewayBindings } from '~/utils/gateways'

const props = defineProps<{ serverId: string }>()
const bindings = shallowRef<ServerGatewayBindings | null>(null)
const { busy, error, run } = usePanelRequest()

function load() {
  bindings.value = null
  void run(() => fetchServerGatewayBindings(props.serverId), value => { bindings.value = value }, () => {
    error.value = '暂时无法确认此服务器的网关绑定。请检查当前权限和服务后重读。'
  })
}
</script>

<template>
  <section class="entry-confirm" :aria-busy="busy">
    <h3>网关绑定</h3>
    <p>仅显示绑定到此服务器的端点。上报状态不代表可连接。绑定和解绑仍在网关管理中进行。</p>
    <div class="actions">
      <button class="button secondary" type="button" :disabled="busy" @click="load">读取此服务器的网关绑定</button>
      <NuxtLink :to="{ path: '/admin/gateways', query: { server: serverId } }" class="button secondary">前往此服务器的网关清单</NuxtLink>
    </div>
    <p v-if="busy" role="status">正在读取网关绑定…</p>
    <p v-if="error" role="status">{{ error }}</p>
    <template v-if="bindings">
      <p v-if="!bindings.items.length" role="status">此服务器当前没有端点绑定。</p>
      <ul v-else class="binding-list">
        <li v-for="row in bindings.items" :key="`${row.gatewayId}:${row.endpointName}`">
          <NuxtLink :to="{ path: '/admin/gateways', query: { gateway: row.gatewayId, endpoint: row.endpointName } }" class="text-link">
            {{ row.gatewayName }} · {{ row.endpointName }} <AppIcon name="arrow" :size="16" />
          </NuxtLink>
          <p>已绑定 · {{ row.present ? '上报存在' : '未上报存在' }} · 端点版本 {{ row.revision }}</p>
        </li>
      </ul>
      <p v-if="bindings.hasMore">仅显示前 100 个绑定；如需继续检查，请打开网关清单。</p>
    </template>
  </section>
</template>

<style scoped>
.binding-list {
  display: grid;
  gap: 8px;
  padding-inline-start: 20px;
  overflow-wrap: anywhere;
}

.binding-list .text-link { min-height: 44px; }
.binding-list p { margin: 0; }
</style>
