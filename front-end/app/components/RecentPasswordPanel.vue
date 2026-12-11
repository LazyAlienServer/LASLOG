<script setup lang="ts">
import { fetchProof } from '~/utils/csrf'
import { fetchRecentPassword, submitReauthentication } from '~/utils/recent-password'
import type { RecentPassword } from '~/utils/recent-password'
const props = withDefaults(defineProps<{ returnTo?: string }>(), { returnTo: '/workspace' })
const evidence = shallowRef<RecentPassword | null>(null)
const checking = ref(false)
const starting = ref(false)
const unavailable = ref(false)
const now = ref(Date.now())
let generation = 0
let timer: ReturnType<typeof setInterval> | undefined
const session = useSession()
const recent = computed(() => evidence.value?.recent === true
  && now.value >= Date.parse(evidence.value.authTime) && now.value < Date.parse(evidence.value.expiresAt))
async function check() {
  if (checking.value || starting.value) return
  const current = ++generation
  evidence.value = null
  checking.value = true
  unavailable.value = false
  try {
    const result = await fetchRecentPassword()
    now.value = Date.now()
    if (current === generation) evidence.value = result
  }
  catch { if (current === generation) unavailable.value = true }
  finally { if (current === generation) checking.value = false }
}
async function begin() {
  if (checking.value || starting.value) return
  const current = ++generation
  starting.value = true
  unavailable.value = false
  evidence.value = null
  try {
    const proof = await fetchProof()
    if (current !== generation) return
    submitReauthentication(proof, props.returnTo)
    session.reset()
  }
  catch { if (current === generation) { unavailable.value = true; starting.value = false } }
}
const visible = () => { if (document.visibilityState === 'visible') void check() }
watch(() => session.state.value.status === 'authenticated' ? session.state.value.user.sub : null, () => {
  generation++
  evidence.value = null
  unavailable.value = false
  checking.value = false
  starting.value = false
}, { flush: 'sync' })
onMounted(() => {
  void check()
  document.addEventListener('visibilitychange', visible)
  window.addEventListener('pageshow', check)
  timer = setInterval(() => { now.value = Date.now() }, 1000)
})
onBeforeUnmount(() => {
  generation++
  document.removeEventListener('visibilitychange', visible)
  window.removeEventListener('pageshow', check)
  clearInterval(timer)
})
</script>

<template>
  <section class="password-panel" aria-labelledby="password-heading" :aria-busy="checking || starting">
    <h3 id="password-heading">近期密码认证</h3>
    <div aria-live="polite">
      <p v-if="checking">正在确认此浏览器的密码认证状态。</p>
      <p v-else-if="unavailable">暂时无法确认密码认证状态。请重新检查后再操作。</p>
      <p v-else-if="recent">此浏览器已完成近期密码认证。有效窗口从 SSO 密码认证时刻起算十五分钟。</p>
      <p v-else>此浏览器尚无有效的近期密码认证。需要时可前往 SSO 重新输入密码。</p>
    </div>
    <p class="caption">密码只在 SSO 输入。认证成功后请返回并自行重新提交操作，当前权限和资源状态仍需重新检查。</p>
    <div class="actions">
      <button class="button secondary" :disabled="checking || starting" @click="begin">{{ starting ? '正在前往 SSO…' : '前往 SSO 验证密码' }}</button>
      <button class="button secondary" :disabled="checking || starting" @click="check">重新检查密码状态</button>
    </div>
  </section>
</template>
