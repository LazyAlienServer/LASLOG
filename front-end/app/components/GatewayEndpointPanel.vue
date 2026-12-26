<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchGatewayEndpoints, bindGatewayEndpoint } from '~/utils/gateways'
import type { GatewayEndpoint } from '~/utils/gateways'
import { fetchManagedServers } from '~/utils/servers'
import type { ManagedServers } from '~/utils/servers'
import type { ExecutionReference } from '~/utils/game-execution'

const emit = defineEmits<{ execution: [value: ExecutionReference], inventory: [value: GatewayEndpoint[] | null] }>()
const props = defineProps<{ gatewayId: string, preferredEndpoint?: string }>()
const rows = shallowRef<GatewayEndpoint[] | null>(null)
const servers = shallowRef<ManagedServers | null>(null)
const selected = ref('')
const target = ref('')
const reason = ref('')
const confirmed = ref(false)
const busy = ref(false)
const error = ref('')
const message = ref('')
const checked = computed(() => rows.value?.find(row => row.serverName === selected.value))
let generation = 0

async function load() {
  const current = ++generation
  rows.value = null
  servers.value = null
  emit('inventory', null)
  selected.value = ''
  confirmed.value = false
  busy.value = true
  error.value = ''
  try {
    const [endpoints, managed] = await Promise.all([fetchGatewayEndpoints(props.gatewayId), fetchManagedServers()])
    if (current !== generation) return
    rows.value = endpoints
    servers.value = managed
    emit('inventory', endpoints)
    if (props.preferredEndpoint && endpoints.some(row => row.serverName === props.preferredEndpoint)) selected.value = props.preferredEndpoint
  } catch {
    if (current === generation) error.value = '端点或业务服务器列表暂不可用，请明确重读。'
  } finally {
    if (current === generation) busy.value = false
  }
}

async function bind() {
  if (!checked.value || !confirmed.value || busy.value || !reason.value.trim()) return
  const endpoint = checked.value
  const current = ++generation
  busy.value = true
  error.value = ''
  message.value = ''
  emit('inventory', null)
  try {
    const result = await bindGatewayEndpoint(props.gatewayId, endpoint, target.value || null, reason.value.trim())
    if (current !== generation) return
    rows.value = null
    servers.value = null
    emit('execution', { kind: 'GATEWAY', reference: props.gatewayId, initialState: result.executionState })
    message.value = '端点绑定已提交，请重新读取。旧准入将失效；相关游戏执行须另行检查回执，提交不表示玩家已断开。'
  } catch (failure) {
    if (current !== generation) return
    rows.value = null
    servers.value = null
    error.value =
      failure instanceof ApiFailure && failure.code === 'RECENT_AUTHENTICATION_REQUIRED'
        ? '需要本浏览器近期密码认证，完成后重新读取并明确提交。'
        : '端点、权限或版本已变化／暂不可用，请重新读取；未自动重试。'
  } finally {
    if (current === generation) {
      busy.value = false
      confirmed.value = false
    }
  }
}

watch([selected, target, reason], () => {
  confirmed.value = false
})
watch(selected, () => {
  target.value = checked.value?.serverId ?? ''
  reason.value = ''
})
onBeforeUnmount(() => {
  generation++
  rows.value = null
  servers.value = null
  reason.value = ''
})
</script>

<template>
  <section class="entry-panel">
    <h3>自动发现的连接端点</h3>
    <p>插件上报 Velocity 的 server name 与连接地址。发现不授白名单；一个端点绑定一个业务服务器，一个业务服务器可绑定多个端点。</p>
    <button class="button secondary" :disabled="busy" @click="load">读取端点与可绑定服务器</button>
    <p v-if="rows?.length === 0">尚未发现端点。请启动配置好网关凭据的插件。</p>
    <form v-if="rows?.length" class="entry-form" @submit.prevent="bind">
      <label for="gateway-endpoint">连接端点</label>
      <select id="gateway-endpoint" v-model="selected" :disabled="busy">
        <option value="">请选择</option>
        <option
          v-for="row in rows"
          :key="row.endpointId"
          :value="row.serverName"
        >{{ row.serverName }} · {{ row.present ? '已上报' : '已移除' }}</option>
      </select>
      <template v-if="checked">
        <p class="mono-value">{{ checked.address }}:{{ checked.port }} · 已检查版本 {{ checked.revision }}</p>
        <p>当前业务服务器：{{ checked.serverId ?? '未绑定' }}</p>
        <label for="gateway-business-server">绑定业务服务器</label>
        <select id="gateway-business-server" v-model="target" :disabled="busy">
          <option value="">解除绑定</option>
          <option
            v-for="server in servers?.items"
            :key="server.serverId"
            :value="server.serverId"
          >{{ server.name }} · {{ server.serverId }}</option>
        </select>
        <label for="gateway-binding-reason">端点绑定原因</label>
        <input id="gateway-binding-reason" v-model="reason" maxlength="512" :disabled="busy" autocomplete="off" />
        <label class="checkbox-label">
          <input
            v-model="confirmed"
            type="checkbox"
            :disabled="busy || !reason.trim() || (!checked.present && !!target)"
          />确认将已检查的端点绑定到所选业务服务器，或解除绑定；旧准入不能继续用于新绑定。</label>
        <button class="button primary" :disabled="busy || !confirmed || !reason.trim()">明确提交端点绑定</button>
      </template>
    </form>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="message" role="status">{{ message }}</p>
  </section>
</template>
