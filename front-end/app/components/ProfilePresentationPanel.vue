<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchProfilePresentation } from '~/utils/profile'
import type { ProfilePresentation } from '~/utils/profile'
const props = defineProps<{ target: string, allowText: boolean }>()
const profile = shallowRef<ProfilePresentation | null>(null)
const busy = ref(false)
const error = ref('')
let generation = 0
async function load() {
  const current = ++generation
  profile.value = null; busy.value = true; error.value = ''
  try {
    const result = await fetchProfilePresentation(props.target, props.allowText)
    if (current === generation) profile.value = result
  }
  catch (failure) {
    if (current !== generation) return
    error.value = failure instanceof ApiFailure && failure.status !== null && failure.status >= 500
      ? '资料服务暂时不可用，请稍后重试。' : '无法查看这份资料。请检查链接和当前入站状态。'
  }
  finally { if (current === generation) busy.value = false }
}
function reset() { generation++; profile.value = null; busy.value = false; error.value = '' }
function accessLost() {
  reset()
  error.value = '资料或查看权限已变化，请重新检查资料。'
}
const session = useSession()
watch(() => session.state.value.status === 'authenticated' ? session.state.value.user.sub : null, reset, { flush: 'sync' })
onMounted(load)
onBeforeUnmount(reset)
</script>

<template>
  <div class="entry-panel" :aria-busy="busy">
    <p v-if="busy" role="status">正在检查展示范围…</p>
    <template v-else-if="profile">
      <ProfileAvatar :target="target" :saved="profile.hasAvatar" @access-lost="accessLost" />
      <template v-if="profile.displayName !== undefined">
        <h3 class="profile-text">{{ profile.displayName ?? '未设置显示名' }}</h3>
        <p class="profile-text">{{ profile.bio ?? '未设置简介' }}</p>
      </template>
      <p v-else>平台访客只可查看他人头像。</p>
    </template>
    <p v-else-if="error" role="alert">{{ error }}</p>
    <button class="button secondary" :disabled="busy" @click="load">重新检查资料</button>
  </div>
</template>

<style scoped>
.profile-text {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
</style>
