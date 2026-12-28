<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import type { ConnectionScope } from '~/utils/minecraft-connections'
import { investigateMinecraftSource, readScopedSource } from '~/utils/minecraft-network-source'
import type { MinecraftSource } from '~/utils/minecraft-network-source'
import { protectedLocalTime } from '~/utils/protected-page'

const props = defineProps<{ scope: ConnectionScope, connection: string }>()
const full = computed(() => props.scope.kind === 'gateway')
const reason = ref('')
const confirmed = ref(false)
const evidence = shallowRef<MinecraftSource | null>(null)
const busy = ref(false)
const error = ref('')
let generation = 0
let expiry: number | undefined

function clear() {
  generation++
  clearTimeout(expiry)
  evidence.value = null
  reason.value = ''
  confirmed.value = false
  busy.value = false
  error.value = ''
}

async function read() {
  if (busy.value || document.visibilityState !== 'visible' || (full.value && (!reason.value.trim() || !confirmed.value))) return
  const current = ++generation
  clearTimeout(expiry)
  evidence.value = null
  error.value = ''
  busy.value = true
  try {
    const result = full.value
      ? await investigateMinecraftSource(props.connection, reason.value.trim())
      : await readScopedSource(props.scope, props.connection)
    if (current !== generation) return
    evidence.value = result
    expiry = window.setTimeout(() => { evidence.value = null }, Math.max(0, Math.min(2_147_483_647, Date.parse(result.expiresAt) - Date.now())))
  } catch (failure) {
    if (current === generation) error.value = failure instanceof ApiFailure && failure.code === 'RECENT_AUTHENTICATION_REQUIRED'
      ? '调查前须在同次登录中完成近期密码认证。返回后重新填写原因并确认；不会自动重试。'
      : '未能读取这条连接的来源。权限、部署能力、记录保留期或证据本身可能不可用；不据此判断是否准入或在线。'
  } finally {
    if (current === generation) {
      busy.value = false
      reason.value = ''
      confirmed.value = false
    }
  }
}

function visibilityChanged() {
  if (document.visibilityState !== 'visible') clear()
}

watch(reason, () => { confirmed.value = false })
onMounted(() => {
  document.addEventListener('visibilitychange', visibilityChanged)
  window.addEventListener('pagehide', clear)
})
onBeforeUnmount(() => {
  clear()
  document.removeEventListener('visibilitychange', visibilityChanged)
  window.removeEventListener('pagehide', clear)
})
</script>

<template>
  <section class="entry-panel" :aria-busy="busy">
    <h5>{{ full ? '调查完整网络来源' : '脱敏网络来源' }}</h5>
    <p v-if="full">仅限这条连接。披露前需要调查权限、同次登录的近期密码、原因和审计；完整来源自原始尝试起保留 30 天。</p>
    <p v-else>只查询这条连接在所选服务器范围内的脱敏网段，不显示完整地址；未启用上报时没有证据。</p>
    <form v-if="full" class="entry-form" @submit.prevent="read">
      <label>本次调查原因 <input v-model="reason" autocomplete="off" maxlength="512" :disabled="busy" /></label>
      <label class="checkbox-label"><input v-model="confirmed" type="checkbox" :disabled="busy || !reason.trim()" />确认调查这条连接并记录审计</label>
      <button class="button secondary" :disabled="busy || !confirmed">提交来源调查</button>
    </form>
    <button v-else class="button secondary" type="button" :disabled="busy" @click="read">读取脱敏网络来源</button>
    <p v-if="error" role="status">{{ error }}</p>
    <div v-if="evidence" class="notice">
      <p class="mono-value">{{ evidence.address }} · {{ evidence.provenance === 'DIRECT' ? '直连' : '获准的代理转发' }}</p>
      <p>原尝试：{{ protectedLocalTime(evidence.ageAnchor) }} · 保留至 {{ protectedLocalTime(evidence.expiresAt) }}；此证据不证明身份或当前位置。</p>
      <button class="button secondary" type="button" @click="clear">清除本次来源显示</button>
    </div>
  </section>
</template>
