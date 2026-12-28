<script setup lang="ts">
import type { ExecutionReference } from '~/utils/game-execution'

definePageMeta({ middleware: ['session'] })
useHead({ title: '成员管理详情 · LAS LOG' })
const route = useRoute()
const session = useSession()
const selector = computed(() => typeof route.params.selector === 'string' ? route.params.selector : '')
const receipt = shallowRef<{ principal: string; execution: ExecutionReference } | null>(null)
const execution = computed(() => {
  const state = session.state.value
  return state.status === 'authenticated' && receipt.value?.principal === state.user.sub ? receipt.value.execution : null
})
watch(selector, () => { receipt.value = null }, { flush: 'sync' })
watch(session.state, state => {
  if (state.status === 'checking') return
  if (state.status !== 'authenticated' || receipt.value?.principal !== state.user.sub) receipt.value = null
}, { flush: 'sync' })
function remember(execution: ExecutionReference) {
  const state = session.state.value
  if (state.status === 'authenticated') receipt.value = { principal: state.user.sub, execution }
}
</script>

<template>
  <ManagementArea v-slot="{ entry, refresh }" title="成员管理详情" description="只查看当前权限允许的记录。各业务服务单独核验当前资格与处置权限。">
    <ManagedMemberDetail
      v-if="entry?.principalId" :key="`${entry.principalId}:${selector}`" :viewer="entry.principalId"
      :selector="selector" :execution="execution" @execution="remember" @changed="refresh()"
    />
  </ManagementArea>
</template>
