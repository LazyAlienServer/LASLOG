<script setup lang="ts">
import { createGateway } from '~/utils/gateways'

const name = ref('')
const reason = ref('')
const confirmed = ref(false)
const busy = ref(false)
const secret = ref<string | null>(null)
const reference = ref('')
const error = ref('')
let key: string | null = null
let live = true

async function create() {
  if (busy.value || !confirmed.value || !name.value.trim() || !reason.value.trim()) return
  busy.value = true
  secret.value = null
  error.value = ''
  key ??= crypto.randomUUID()
  try {
    const result = await createGateway(name.value.trim(), reason.value.trim(), key)
    if (!live) return
    secret.value = result.credential
    reference.value = result.gatewayId
  } catch {
    if (live) error.value = '登记尚未确认。请检查近期密码与权限；不会自动重试。同一未确认请求可明确重试，秘密不会重放。'
  } finally {
    busy.value = false
    confirmed.value = false
  }
}

watch([name, reason], () => {
  confirmed.value = false
  secret.value = null
  reference.value = ''
  key = null
})
onBeforeUnmount(() => {
  live = false
  secret.value = null
  reason.value = ''
  key = null
})
</script>

<template>
  <section class="entry-panel">
    <h3>登记 Velocity 网关</h3>
    <p>先登记空网关并取得一次性服务凭据。插件启动后自动上报端点，再在下方绑定业务服务器，无需手填 UUID 映射。</p>
    <form class="entry-form" @submit.prevent="create">
      <label for="gateway-name">网关名称</label>
      <input id="gateway-name" v-model="name" maxlength="64" :disabled="busy" autocomplete="off" />
      <label for="gateway-reason">网关登记原因</label>
      <input id="gateway-reason" v-model="reason" maxlength="512" :disabled="busy" autocomplete="off" />
      <label class="checkbox-label">
        <input v-model="confirmed" type="checkbox" :disabled="busy || !name.trim() || !reason.trim()" />确认登记网关并领取仅交付一次的服务凭据。</label>
      <button class="button primary" :disabled="busy || !confirmed">明确登记网关</button>
    </form>
    <p v-if="error" role="alert">{{ error }}</p>
    <div v-if="reference" class="notice">
      <p>网关引用：{{ reference }}</p>
      <template v-if="secret">
        <p>服务凭据只显示一次，请保存到代理启动进程的环境变量；不写进插件配置。</p>
        <code class="mono-value">{{ secret }}</code>
        <button class="button secondary" @click="secret = null">清除已显示凭据</button>
      </template>
      <p v-else>本次没有可显示的凭据。重复请求不会恢复历史秘密。</p>
    </div>
  </section>
</template>
