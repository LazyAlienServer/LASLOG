<script setup lang="ts">
import { fetchEntitlementExecution } from '~/utils/entitlement-governance'
import type { GameExecutionState, GameExecutionStatus } from '~/utils/entitlement-governance'

const props = defineProps<{
  serverRef: string
  entitlementRef: string
  own: boolean
  initialState?: GameExecutionState
}>()
const { result, state, checking, busy, error, allowed, inspect } = useExecutionCheck<GameExecutionStatus, GameExecutionState>({
  target: () => `${props.serverRef}:${props.entitlementRef}:${props.own}`,
  initial: () => props.initialState,
  status: value => value.state,
  pending: state => state === 'ENFORCEMENT_PENDING',
  read: signal => fetchEntitlementExecution(props.serverRef, props.entitlementRef, props.own, signal),
})
</script>

<template>
  <div v-if="allowed" class="execution-state" :aria-busy="busy">
    <p v-if="state === 'ENFORCEMENT_PENDING'" role="status">游戏执行待确认：权益事实已提交，网关屏障或物理断开尚未全部收到回执。不能据此认定已经阻止入服或踢出玩家。<span v-if="result">待执行指令 {{ result.pendingCommands }}。</span>
    </p>
    <p v-else-if="state === 'APPLIED'" role="status">本次权益结束的游戏执行回执已确认。此结果不授予任何新准入。</p>
    <p v-else-if="state === 'NOT_REQUIRED'" role="status">本次来源结束未产生额外游戏执行指令；仍有其他有效来源或没有受影响的已准入连接。此状态不是踢出证明。</p>
    <p v-else>游戏执行状态尚未读取；权益终态本身不是物理执行回执。</p>
    <p v-if="checking" class="caption">待执行时每 3 秒检查一次，最多 30 秒；不会重新提交操作。</p>
    <button
      class="button secondary"
      :disabled="busy"
      @click="inspect"
    >{{ busy ? '正在读取游戏执行状态' : '读取本次权益结束的游戏执行状态' }}</button>
    <p v-if="error" role="status">游戏执行状态暂时无法确认。权益事实已单独提交，请检查会话与服务后明确重新读取。</p>
  </div>
</template>

<style scoped>
.execution-state {
  min-width: 0;
  overflow-wrap: anywhere;
}
</style>
