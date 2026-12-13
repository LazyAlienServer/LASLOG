<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { normalizeProfileText, readMemberContact } from '~/utils/profile'

const props = defineProps<{ target: string; disabled: boolean }>()
const reason = ref('')
const confirmed = ref(false)
const result = shallowRef<{ qq: string | null } | null>(null)
const busy = ref(false)
const error = ref('')
const valid = computed(() => {
  try {
    return !!normalizeProfileText(reason.value, 512, false)
  } catch {
    return false
  }
})
let generation = 0

function clear() {
  generation++
  reason.value = ''
  confirmed.value = false
  result.value = null
  busy.value = false
  error.value = ''
}

async function reveal() {
  if (busy.value || props.disabled || !valid.value || !confirmed.value) return
  const current = ++generation
  result.value = null
  error.value = ''
  busy.value = true
  try {
    const qq = await readMemberContact(props.target, reason.value)
    if (current === generation) result.value = { qq }
  } catch (failure) {
    if (current !== generation) return
    const code = failure instanceof ApiFailure ? failure.code : null
    error.value =
      code === 'RECENT_AUTHENTICATION_REQUIRED'
        ? '请在本浏览器完成上方的「近期密码认证」，再重新检查成员并明确查阅。不会自动提交。'
        : code === 'VALIDATION_FAILED'
          ? '请填写简短的单行联络理由（最多 512 个字符），不要填写任何号码或其他个人信息。'
          : '无法查阅此成员的联系方式。请重新检查当前权限与成员状态。'
  } finally {
    if (current === generation) {
      reason.value = ''
      confirmed.value = false
      busy.value = false
    }
  }
}

const session = useSession()
watch(() => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null), clear, {
  flush: 'sync',
})
watch(() => [props.target, props.disabled], clear, { flush: 'sync' })
watch(
  reason,
  () => {
    confirmed.value = false
  },
  { flush: 'sync' },
)

function hideOnLeave() {
  if (document.visibilityState !== 'visible') clear()
}

onMounted(() => document.addEventListener('visibilitychange', hideOnLeave))
onBeforeUnmount(() => {
  clear()
  document.removeEventListener('visibilitychange', hideOnLeave)
})
</script>

<template>
  <section class="entry-confirm" aria-labelledby="member-contact-heading" :aria-busy="busy">
    <h4 id="member-contact-heading">私人联系方式查阅</h4>
    <p>仅限授权联络员处理当前成员联络。每次查阅都核验当前权限和本次登录的近期密码认证，并记录查阅。QQ 由本人填写，未验证归属。</p>
    <template v-if="result">
      <p role="status">成员 QQ：{{ result.qq ?? '未填写' }}</p>
      <button class="button secondary" type="button" @click="clear">关闭联系方式</button>
    </template>
    <form v-else class="entry-form" @submit.prevent="reveal">
      <label for="member-contact-reason">联络理由</label>
      <input
        id="member-contact-reason"
        v-model="reason"
        autocomplete="off"
        :disabled="busy || disabled"
        aria-describedby="member-contact-help"
      />
      <p id="member-contact-help" class="caption">简短单行理由，最多 512 个字符。不要输入号码或其他个人信息。</p>
      <label class="checkbox-label">
        <input v-model="confirmed" type="checkbox" :disabled="busy || disabled || !valid" />确认仅为上述成员联络查阅此人的 QQ。</label>
      <button class="button secondary" :disabled="busy || disabled || !valid || !confirmed">明确查阅 QQ</button>
    </form>
    <p v-if="busy" role="status">正在检查当前权限并查阅…</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
