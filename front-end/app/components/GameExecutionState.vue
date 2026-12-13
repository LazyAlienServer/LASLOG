<script setup lang="ts">
import { fetchGameExecution } from '~/utils/game-execution'
import type { ExecutionReference, ExecutionStatus } from '~/utils/game-execution'

const props = defineProps<{ checked: ExecutionReference }>()
const session = useSession()
const result = shallowRef<ExecutionStatus | null>(null)
const busy = ref(false)
const error = ref('')
const state = computed(() => (error.value ? undefined : (result.value?.state ?? props.checked.initialState)))
let generation = 0
let live = true

async function inspect() {
  if (busy.value) return
  const current = generation
  const checked = { ...props.checked }
  busy.value = true
  error.value = ''
  result.value = null
  try {
    const value = await fetchGameExecution(checked)
    if (live && current === generation) result.value = value
  } catch {
    if (live && current === generation)
      error.value = '游戏执行状态暂时无法确认。请检查当前会话、权限与服务后明确重读；不会重新提交原操作。'
  } finally {
    if (live && current === generation) busy.value = false
  }
}

watch(
  () =>
    `${props.checked.kind}:${props.checked.reference}:${props.checked.scope ?? ''}:${props.checked.initialState ?? ''}`,
  () => {
    generation++
    result.value = null
    error.value = ''
    busy.value = false
  },
  { flush: 'sync' },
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
    <p>游戏执行检查范围：{{ checked.kind }} · {{ checked.reference }}</p>
    <p>这是该对象范围内仍保留指令的累计状态，包含级联及此前尚未完成的收紧；不是单次操作回执或入服许可。</p>
    <p v-if="state === 'ENFORCEMENT_PENDING'" role="status">游戏执行待确认：限制事实已单独提交，尚未确认全部屏障或物理关闭；不能认定玩家已被阻止或踢出。<span v-if="result">待执行 {{ result.pendingCommands }}。</span>
    </p>
    <p v-else-if="state === 'APPLIED'" role="status">此范围已记录的游戏执行指令均有回执；重新授予仍须新的当前准入。</p>
    <p v-else-if="state === 'NOT_REQUIRED'" role="status">此范围未记录游戏执行指令；可能没有受影响的已准入连接或仍有独立支持，不是踢出证明。</p>
    <p v-else>游戏执行状态未知，请明确读取。</p>
    <button
      class="button secondary"
      :disabled="busy"
      @click="inspect"
    >{{ busy ? '正在读取范围游戏执行状态' : '读取此范围的游戏执行状态' }}</button>
    <p v-if="error" role="alert">{{ error }}</p>
  </div>
</template>

<style scoped>
.execution-state {
  min-width: 0;
  overflow-wrap: anywhere;
}
</style>
