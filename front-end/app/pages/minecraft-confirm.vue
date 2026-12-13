<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import {
  confirmMinecraft,
  inspectMinecraft,
  takeMinecraftFragment,
  validMinecraftToken,
} from '~/utils/minecraft-confirmation'
import type { MinecraftChallenge } from '~/utils/minecraft-confirmation'

useHead({
  title: '确认游戏连接 · LAS LOG',
  meta: [
    { name: 'referrer', content: 'no-referrer' },
    { name: 'robots', content: 'noindex, nofollow' },
  ],
})
const session = useSession()
const state = session.state
const token = ref('')
const challenge = shallowRef<MinecraftChallenge | null>(null)
const acknowledged = ref(false)
const busy = ref(false)
const error = ref('')
const success = ref(false)
const now = ref(Date.now())
let live = true
let generation = 0
let linkGeneration = 0
let timer: ReturnType<typeof setInterval> | null = null
const expired = computed(() => !!challenge.value && Date.parse(challenge.value.expiresAt) <= now.value)

function report(failure: unknown) {
  const code = failure instanceof ApiFailure ? failure.code : null
  error.value =
    code === 'IDENTITY_UNAVAILABLE'
      ? '此游戏身份不能由当前账号确认。请使用当前绑定者的账号。'
      : code === 'ONBOARDING_REQUIRED'
        ? '请先使用独立的平台邀请完成入站，再重新打开游戏中的确认链接。此链接不是入站邀请。'
        : ['CHALLENGE_EXPIRED', 'CHALLENGE_UNAVAILABLE', 'CHALLENGE_USED', 'CONNECTION_ENDED'].includes(code ?? '')
          ? '链接已过期、已失效或游戏连接已结束。请返回游戏获取当前连接的新链接。'
          : '本次结果尚未确认。请检查会话与服务状态，再明确检查链接；不会自动重试或重复确认。'
}

async function inspect() {
  if (busy.value || state.value.status !== 'authenticated' || !validMinecraftToken(token.value)) return
  const current = ++generation
  busy.value = true
  error.value = ''
  success.value = false
  challenge.value = null
  acknowledged.value = false
  try {
    const value = await inspectMinecraft(token.value)
    if (live && current === generation) challenge.value = value
  } catch (failure) {
    if (live && current === generation) report(failure)
  } finally {
    if (live && current === generation) busy.value = false
  }
}

async function confirm() {
  if (busy.value || !acknowledged.value || !challenge.value || expired.value || state.value.status !== 'authenticated')
    return
  const current = ++generation
  const expected = challenge.value.challengeId
  busy.value = true
  error.value = ''
  try {
    const value = await confirmMinecraft(token.value)
    if (!live || current !== generation) return
    if (value.challengeId !== expected) throw new Error('Confirmation reference mismatch')
    success.value = true
    token.value = ''
    challenge.value = null
    acknowledged.value = false
  } catch (failure) {
    if (live && current === generation) {
      challenge.value = null
      acknowledged.value = false
      report(failure)
    }
  } finally {
    if (live && current === generation) busy.value = false
  }
}

watch(token, () => {
  generation++
  busy.value = false
  challenge.value = null
  acknowledged.value = false
})
watch(
  () => (state.value.status === 'authenticated' ? state.value.user.sub : null),
  () => {
    generation++
    busy.value = false
    token.value = ''
    challenge.value = null
    acknowledged.value = false
    success.value = false
  },
)

function receiveLink() {
  linkGeneration++
  generation++
  busy.value = false
  error.value = ''
  success.value = false
  challenge.value = null
  acknowledged.value = false
  token.value = takeMinecraftFragment(window.location, window.history)
}

onMounted(async () => {
  const fromLink = takeMinecraftFragment(window.location, window.history)
  const initialLink = linkGeneration
  window.addEventListener('hashchange', receiveLink)
  await session.check()
  if (!live) return
  if (linkGeneration === initialLink) token.value = fromLink
  timer = setInterval(() => {
    now.value = Date.now()
  }, 1000)
})
onBeforeUnmount(() => {
  live = false
  generation++
  window.removeEventListener('hashchange', receiveLink)
  if (timer) clearInterval(timer)
  token.value = ''
  challenge.value = null
})
</script>

<template>
  <div class="minecraft-confirm-page">
    <div class="page-intro">
      <p class="eyebrow">Minecraft 连接</p>
      <h1>确认这条游戏连接</h1>
      <p>核对游戏中的名字与模式，再由当前 LAS LOG 账号明确确认。打开链接不会自动绑定。</p>
    </div>
    <SessionPanel v-if="state.status !== 'authenticated'" return-to="/workspace" />
    <section v-else class="workspace-card" aria-labelledby="minecraft-confirm-heading" :aria-busy="busy">
      <h2 id="minecraft-confirm-heading">当前确认账号：{{ state.user.username }}</h2>
      <p class="caption">请保持游戏连接在线。确认链接不是入站邀请，也不代表已获白名单。</p>
      <p v-if="success" role="status">身份绑定或当前所有者确认已完成。请返回游戏；能否进入目标服务器仍需独立准入检查。</p>
      <form v-else @submit.prevent="inspect">
        <label for="minecraft-token">当前游戏连接的确认凭据</label>
        <input
          id="minecraft-token"
          v-model="token"
          type="password"
          autocomplete="off"
          spellcheck="false"
          :disabled="busy"
          aria-describedby="minecraft-token-help"
        />
        <p id="minecraft-token-help" class="caption">凭据只保留在当前页面内存中。若先去登录或入站，请完成后重新打开游戏中的链接。</p>
        <button
          class="button secondary"
          type="submit"
          :disabled="busy || !validMinecraftToken(token)"
        >{{ busy ? '正在处理…' : '检查连接信息' }}</button>
      </form>
      <div v-if="challenge" class="connection-details">
        <h3>请核对</h3>
        <dl>
          <dt>游戏名字</dt>
          <dd>{{ challenge.exactName }}</dd>
          <dt>认证模式</dt>
          <dd>{{ challenge.mode === 'OFFLINE' ? '离线模式（每条新连接均需当前绑定者确认）' : '正版模式（网关已完成原生验证）' }}</dd>
          <dt>身份状态</dt>
          <dd>{{ challenge.bindingStatus === 'UNBOUND' ? '尚未绑定，将绑定到当前账号' : '当前账号已是此身份的绑定者' }}</dd>
          <dt>链接到期</dt>
          <dd>{{ challenge.expiresAt }}</dd>
        </dl>
        <p v-if="challenge.routeEffect === 'ESTABLISH_MISSING_ROUTE'">本次无客户端 UUID 的兼容登录确认成功后，将建立尚不存在的名字路由。已有路由不能被覆盖。</p>
        <p v-if="expired" role="status">此链接已到期，请返回游戏获取新链接。</p>
        <label class="confirmation-check">
          <input v-model="acknowledged" type="checkbox" :disabled="busy || expired" />我确认这是我正在使用的游戏连接，并同意将上述身份绑定到当前账号或确认当前所有权。</label>
        <button
          class="button"
          type="button"
          :disabled="busy || expired || !acknowledged"
          @click="confirm"
        >明确确认这条连接</button>
      </div>
      <p v-if="error" role="alert">{{ error }}</p>
      <NuxtLink class="text-link" to="/workspace">返回工作台／完成平台入站</NuxtLink>
    </section>
  </div>
</template>

<style scoped>
.minecraft-confirm-page {
  max-width: 52rem;
  margin-inline: auto;
}

form, .connection-details {
  display: grid;
  gap: 1rem;
}

input[type='password'] {
  width: 100%;
  min-height: 2.75rem;
  box-sizing: border-box;
}

.confirmation-check {
  display: flex;
  align-items: flex-start;
  gap: 0.75rem;
  line-height: 1.6;
}

.confirmation-check input {
  min-width: 1.5rem;
  min-height: 1.5rem;
}

dd {
  margin-inline-start: 0;
  overflow-wrap: anywhere;
}

dt {
  font-weight: 600;
  margin-top: 0.75rem;
}
</style>
