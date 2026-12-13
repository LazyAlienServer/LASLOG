<script setup lang="ts">
import { fetchEntitlementExecution } from '~/utils/entitlement-governance'
import type { GameExecutionState, GameExecutionStatus } from '~/utils/entitlement-governance'

const props = defineProps<{
  serverRef: string
  entitlementRef: string
  own: boolean
  initialState?: GameExecutionState
}>()
const session = useSession()
const result = shallowRef<GameExecutionStatus | null>(null)
const state = computed(() => (error.value ? undefined : (result.value?.state ?? props.initialState)))
const busy = ref(false)
const error = ref('')
let generation = 0
let live = true

async function inspect() {
  if (busy.value) return
  const current = generation
  busy.value = true
  error.value = ''
  try {
    const value = await fetchEntitlementExecution(props.serverRef, props.entitlementRef, props.own)
    if (live && current === generation) result.value = value
  } catch {
    if (live && current === generation) {
      result.value = null
      error.value = '游戏执行状态暂时无法确认。权益事实已单独提交；请检查会话与服务后明确重新读取。'
    }
  } finally {
    if (live && current === generation) busy.value = false
  }
}

watch(
  () => [props.serverRef, props.entitlementRef, props.own],
  () => {
    generation++
    result.value = null
    error.value = ''
    busy.value = false
  },
)
watch(
  () => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null),
  () => {
    live = false
    generation++
    result.value = null
    error.value = ''
  },
  { flush: 'sync' },
)
onBeforeUnmount(() => {
  live = false
  generation++
})
</script>

<template>
  <div class="execution-state" :aria-busy="busy">
    <p v-if="state === 'ENFORCEMENT_PENDING'" role="status">游戏执行待确认：权益事实已提交，网关屏障或物理断开尚未全部收到回执。不能据此认定已经阻止入服或踢出玩家。<span v-if="result">待执行指令 {{ result.pendingCommands }}。</span>
    </p>
    <p v-else-if="state === 'APPLIED'" role="status">本次权益结束的游戏执行回执已确认。此结果不授予任何新准入。</p>
    <p v-else-if="state === 'NOT_REQUIRED'" role="status">本次来源结束未产生额外游戏执行指令；仍有其他有效来源或没有受影响的已准入连接。此状态不是踢出证明。</p>
    <p v-else>游戏执行状态尚未读取；权益终态本身不是物理执行回执。</p>
    <button
      class="button secondary"
      :disabled="busy"
      @click="inspect"
    >{{ busy ? '正在读取游戏执行状态' : '读取本次权益结束的游戏执行状态' }}</button>
    <p v-if="error" role="alert">{{ error }}</p>
  </div>
</template>

<style scoped>
.execution-state {
  min-width: 0;
  overflow-wrap: anywhere;
}
</style>
