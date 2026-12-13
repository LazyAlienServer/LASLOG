<script setup lang="ts">
import type { ExecutionKind, ExecutionReference } from '~/utils/game-execution'

const kind = ref<ExecutionKind>('PRINCIPAL')
const reference = ref('')
const checked = shallowRef<ExecutionReference | null>(null)
const error = ref('')

function inspect() {
  if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(reference.value.trim())) {
    error.value = '请输入完整的 LAS LOG 主体或网关引用。'
    return
  }
  checked.value = { kind: kind.value, reference: reference.value.trim() }
  error.value = ''
}

watch(
  [kind, reference],
  () => {
    checked.value = null
    error.value = ''
  },
  { flush: 'sync' },
)
</script>

<template>
  <section class="entry-panel" aria-labelledby="game-execution-inspection-heading">
    <h3 id="game-execution-inspection-heading">游戏执行范围检查</h3>
    <p>平台管理员可检查已知主体的全部游戏收紧，包括 SSO／身份链接失效和级联权益结束；网关检查也覆盖已移除 scope。此入口只读。</p>
    <form class="entry-form" @submit.prevent="inspect">
      <label for="game-execution-kind">执行检查对象</label>
      <select id="game-execution-kind" v-model="kind">
        <option value="PRINCIPAL">LAS LOG 主体</option>
        <option value="GATEWAY">网关</option>
      </select>
      <label for="game-execution-reference">已知对象引用</label>
      <input id="game-execution-reference" v-model="reference" autocomplete="off" />
      <button class="button secondary" :disabled="!reference.trim()">选择执行检查对象</button>
    </form>
    <p v-if="error" role="alert">{{ error }}</p>
    <GameExecutionState v-if="checked" :key="`${checked.kind}:${checked.reference}`" :checked="checked" />
  </section>
</template>
