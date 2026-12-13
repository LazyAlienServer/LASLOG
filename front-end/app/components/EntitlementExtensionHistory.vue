<script setup lang="ts">
import { fetchExtensions } from '~/utils/extension-cooldown'
import type { EntitlementExtension } from '~/utils/extension-cooldown'

const props = defineProps<{ serverRef: string; entitlementRef: string; own: boolean }>()
const session = useSession()
const rows = shallowRef<EntitlementExtension[] | null>(null)
const busy = ref(false)
const error = ref('')
let generation = 0
let live = true

async function load() {
  if (busy.value) return
  const current = ++generation
  busy.value = true
  rows.value = null
  error.value = ''
  try {
    const result = await fetchExtensions(props.serverRef, props.entitlementRef, props.own)
    if (live && current === generation) rows.value = result
  } catch {
    if (live && current === generation) error.value = '延长历史暂时无法确认，请检查会话与作用域后明确重读。'
  } finally {
    if (live) busy.value = false
  }
}

watch(
  () => [props.serverRef, props.entitlementRef, props.own],
  () => {
    generation++
    rows.value = null
    error.value = ''
  },
  { flush: 'sync' },
)
watch(
  () => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null),
  () => {
    live = false
    generation++
    rows.value = null
  },
  { flush: 'sync' },
)
onBeforeUnmount(() => {
  live = false
  generation++
  rows.value = null
})
</script>

<template>
  <div :aria-busy="busy">
    <button class="button secondary" :disabled="busy" @click="load">明确读取权益延长历史</button>
    <p v-if="rows && !rows.length">这份权益没有直接延长历史。</p>
    <div v-for="row in rows" :key="row.extensionId" class="extension-history">
      <p>延长 {{ row.extensionId }} · 权益版本 {{ row.revision }}</p>
      <p>原到期 {{ row.previousExpiresAt }} → {{ row.expiresAt ?? '无限期' }}</p>
      <p>操作人 {{ row.actorPrincipalId }} · {{ row.extendedAt }}</p>
      <p>延长理由：<RetainedText :text="row.reason" :expired="row.reasonExpired" />
      </p>
    </div>
    <p v-if="busy" role="status">正在读取不可变延长历史。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </div>
</template>

<style scoped>
.extension-history {
  display: grid;
  gap: 8px;
  padding-block: 16px;
  overflow-wrap: anywhere;
}
</style>
