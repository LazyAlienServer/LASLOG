<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { checkPlatformGovernance } from '~/utils/platform-governance'
import type { GovernanceReturn } from '~/utils/platform-governance'

defineSlots<{ default(props: { login: string; principal: string; recheck: () => Promise<void> }): unknown }>()
const session = useSession()
const returnState = useState<GovernanceReturn | null>('platform-governance-return', () => null)
const access = shallowRef<Awaited<ReturnType<typeof checkPlatformGovernance>>>()
const status = ref<'checking' | 'denied' | 'unavailable' | 'ready'>('checking')
let generation = 0
const owner = () => session.state.value.status === 'authenticated' && !session.resuming.value ? session.state.value.user.sub : null
async function recheck() {
  const ticket = ++generation
  const principal = owner()
  access.value = undefined
  status.value = 'checking'
  if (!principal) return
  try {
    const result = await checkPlatformGovernance()
    if (generation === ticket && owner() === principal) {
      if (returnState.value?.login !== result.ref) returnState.value = null
      access.value = result
      status.value = 'ready'
    }
  } catch (error) {
    if (generation === ticket) {
      returnState.value = null
      status.value = error instanceof ApiFailure && error.status === 403 ? 'denied' : 'unavailable'
    }
  }
}
watch(owner, recheck, { flush: 'sync' })
onMounted(recheck)
onBeforeUnmount(() => { generation++ })
</script>

<template>
  <slot v-if="access" :login="access.ref" :principal="access.principal" :recheck="recheck" />
  <p v-else-if="status === 'checking'" role="status">正在核验本次登录和平台权限…</p>
  <p v-else-if="status === 'denied'" role="alert">此页面仅供当前有权的平台管理员使用。</p>
  <div v-else role="alert">
    <p>无法核验本次登录和平台权限，已清除治理信息。</p>
    <button class="button secondary" type="button" @click="recheck">重新检查</button>
  </div>
</template>
