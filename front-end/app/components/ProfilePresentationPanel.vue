<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchProfilePresentation } from '~/utils/people'
import type { ProfilePresentation } from '~/utils/people'
import { personName } from '~/utils/known-principals'

const props = defineProps<{ target: string }>()
const profile = shallowRef<ProfilePresentation | null>(null)
const busy = ref(false)
const error = ref('')
let generation = 0

async function load() {
  const current = ++generation
  profile.value = null
  busy.value = true
  error.value = ''
  try {
    const result = await fetchProfilePresentation(props.target)
    if (current === generation) profile.value = result
  } catch (failure) {
    if (current !== generation) return
    const status = failure instanceof ApiFailure ? failure.status : null
    error.value =
      status === 404
        ? '此资料不可查看，或链接已失效。'
        : status === 403
          ? '当前账号没有查看社区资料的权限。'
          : status === 401
            ? '请重新登录后查看资料。'
            : '资料服务暂时不可用，请稍后重试。'
  } finally {
    if (current === generation) busy.value = false
  }
}

function reset() {
  generation++
  profile.value = null
  busy.value = false
  error.value = ''
}

function accessLost() {
  reset()
  error.value = '资料或查看权限已变化，请重新检查资料。'
}

const session = useSession()
watch(() => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null), reset, {
  flush: 'sync',
})
onMounted(load)
onBeforeUnmount(reset)
</script>

<template>
  <div class="entry-panel" :aria-busy="busy">
    <p v-if="busy" role="status">正在检查展示范围…</p>
    <template v-else-if="profile">
      <ProfileAvatar :target="profile.principalId" :saved="profile.hasAvatar" @access-lost="accessLost" />
      <h3 class="profile-text">{{ personName(profile) }}</h3>
      <p>
        <template v-if="profile.displayName">@{{ profile.handle }} · </template>{{ profile.relationship === 'MEMBER' ? '成员' : '访客' }}<template v-if="profile.administrator"> · 平台管理员</template>
      </p>
      <p class="profile-text">{{ profile.bio ?? '未设置简介' }}</p>
      <p v-if="profile.qq">QQ：{{ profile.qq }}</p>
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
