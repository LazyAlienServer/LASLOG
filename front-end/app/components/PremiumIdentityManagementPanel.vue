<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchCurrentBrowserSessionRef, securityLocalTime } from '~/utils/browser-sessions'
import { fetchProof } from '~/utils/csrf'
import { fetchPremiumIdentity, fetchPremiumReleaseByKey, fetchPremiumReleaseStatus, releasePremiumIdentity } from '~/utils/premium-identity-release'
import type { PremiumIdentity, PremiumReleaseCommand, PremiumReleaseReceipt, PremiumReleaseStatus } from '~/utils/premium-identity-release'
import type { MinecraftIdentity } from '~/utils/minecraft-identities'
import { fetchRecentPassword } from '~/utils/recent-password'

const { selected } = defineProps<{ selected: MinecraftIdentity }>()
const emit = defineEmits<{ close: []; invalidateSibling: []; lock: [locked: boolean] }>()
const session = useSession()
const heading = useTemplateRef<HTMLHeadingElement>('heading')
const review = useTemplateRef<HTMLParagraphElement>('review')
const target = shallowRef<{ detail: PremiumIdentity; sessionRef: string } | null>(null)
const unresolved = shallowRef<{ command: PremiumReleaseCommand; sessionRef: string; retry: 'lookup' | 'ready' | 'spent' } | null>(null)
const receipt = shallowRef<{ fact: PremiumReleaseReceipt | PremiumReleaseStatus; sessionRef: string } | null>(null)
const outcome = shallowRef<PremiumReleaseStatus | null>(null)
const confirmed = ref(false)
const busy = ref(false)
const error = ref('')
const closed = ref(false)
let active = true

function clearSensitive() {
  target.value = null
  unresolved.value = null
  receipt.value = null
  outcome.value = null
  confirmed.value = false
}

function failClosed(message: string) {
  clearSensitive()
  closed.value = true
  error.value = message
  emit('invalidateSibling')
}

function denied(failure: unknown) {
  if (failure instanceof ApiFailure && (failure.status === 401 || (failure.status === 403 && failure.code !== 'RECENT_AUTHENTICATION_REQUIRED'))) {
    failClosed('当前登录或权限无法继续。已清除本次检查和回执；不能据此判断之前的解绑是否提交。请重新读取本人绑定清单。')
    return true
  }
  return false
}

async function run(action: (isCurrent: () => boolean) => Promise<void>) {
  const state = session.state.value
  if (!active || busy.value || closed.value || state.status !== 'authenticated') return
  const isCurrent = () => active && session.state.value === state
  busy.value = true
  error.value = ''
  confirmed.value = false
  try { await action(isCurrent) }
  finally { if (isCurrent()) busy.value = false }
}

async function sameLogin(expected: string, isCurrent: () => boolean) {
  try {
    const current = await fetchCurrentBrowserSessionRef()
    if (!isCurrent()) return false
    if (current === expected) return true
    failClosed('当前浏览器登录已变化。已清除原检查和回执；请重新读取本人绑定清单。不能据此判断之前的解绑是否提交。')
  } catch {
    if (isCurrent()) failClosed('无法核对是否仍是原浏览器登录。已清除原检查和回执；不能据此判断之前的解绑是否提交。')
  }
  return false
}

function inspect() {
  return run(async (isCurrent) => {
    clearSensitive()
    try {
      const sessionRef = await fetchCurrentBrowserSessionRef()
      if (!isCurrent()) return
      const detail = await fetchPremiumIdentity(selected)
      if (!isCurrent() || !await sameLogin(sessionRef, isCurrent) || !isCurrent()) return
      target.value = { detail, sessionRef }
      await nextTick()
      if (isCurrent()) review.value?.focus()
    } catch (failure) {
      if (!isCurrent() || denied(failure)) return
      failClosed('无法确认所选正版绑定仍有效；请重新读取本人绑定清单。不会显示后来绑定者。')
    }
  })
}

function submit() {
  if (!confirmed.value) return
  const candidate = unresolved.value ?? target.value
  if (!candidate || ('retry' in candidate && candidate.retry !== 'ready')) return
  const { sessionRef } = candidate
  const replay = 'command' in candidate
  return run(async (isCurrent) => {
    let dispatched = false
    try {
      const proof = await fetchProof()
      if (!isCurrent()) return
      const evidence = await fetchRecentPassword()
      if (!isCurrent() || !await sameLogin(sessionRef, isCurrent) || !isCurrent()) return
      const now = Date.now()
      if (!evidence.recent || now < Date.parse(evidence.authTime) || now >= Date.parse(evidence.expiresAt)) {
        error.value = '需要此浏览器登录最近十五分钟内的 SSO 近期密码认证。请使用上方的安全验证，返回后自行确认；不会自动提交。'
        return
      }
      const command = 'command' in candidate ? candidate.command : { checked: candidate.detail, key: crypto.randomUUID() }
      target.value = null
      unresolved.value = { command, sessionRef, retry: replay ? 'spent' : 'lookup' }
      dispatched = true
      // No await between the exact-login fence and dispatch; the server rechecks both gates.
      const fact = await releasePremiumIdentity(command, proof)
      if (!isCurrent() || !await sameLogin(sessionRef, isCurrent) || !isCurrent()) return
      unresolved.value = null
      receipt.value = { fact, sessionRef }
      emit('invalidateSibling')
    } catch (failure) {
      if (!isCurrent() || denied(failure)) return
      if (!dispatched) {
        error.value = '无法确认此浏览器登录、安全凭据或近期密码认证。未发送解绑请求；请明确重新检查。'
        return
      }
      emit('invalidateSibling')
      if (failure instanceof ApiFailure && failure.code === 'RECENT_AUTHENTICATION_REQUIRED') {
        if (!replay) { unresolved.value = null; closed.value = true }
        error.value = replay
          ? '本次重试缺少原登录的近期密码认证；不能判断原请求是否已提交。仍可查询原回执。'
          : '近期密码认证已无效。请在上方完成安全验证，再重新读取本人绑定清单并确认。未自动提交。'
      } else if (failure instanceof ApiFailure && failure.kind === 'http' && failure.status !== null && failure.status < 500 && failure.code) {
        if (!replay) { unresolved.value = null; closed.value = true }
        error.value = replay
          ? '本次重试被拒绝；不能据此判断原请求未提交。仍可查询原回执。'
          : failure.code === 'VERSION_CONFLICT' || failure.code === 'STATE_CONFLICT'
            ? '所选绑定的管理版本或状态已变化。请重新读取本人绑定清单；不会用旧确认解绑新的绑定。'
            : '解绑请求已被拒绝。请重新读取本人绑定清单；不会自动重试。'
      } else {
        error.value = replay
          ? '原解绑结果仍未知，仍可查询原回执；不会再重试。'
          : '解绑结果未知，可能已提交。请先按原操作键查询回执；不会自动重试。'
      }
    }
  })
}

function lookup() {
  const previous = unresolved.value ?? receipt.value
  if (!previous) return
  const { sessionRef } = previous
  const byKey = 'command' in previous
  return run(async (isCurrent) => {
    if (byKey && previous.retry === 'ready') unresolved.value = { ...previous, retry: 'lookup' }
    outcome.value = null
    try {
      if (!await sameLogin(sessionRef, isCurrent) || !isCurrent()) return
      const fact = byKey ? await fetchPremiumReleaseByKey(previous.command) : await fetchPremiumReleaseStatus(previous.fact)
      if (!isCurrent() || !await sameLogin(sessionRef, isCurrent) || !isCurrent()) return
      unresolved.value = null
      receipt.value = { fact, sessionRef }
      outcome.value = fact
    } catch (failure) {
      if (!isCurrent() || denied(failure)) return
      if (byKey && failure instanceof ApiFailure && failure.status === 404 && failure.code === 'RESOURCE_NOT_FOUND') {
        if (!await sameLogin(sessionRef, isCurrent) || !isCurrent()) return
        if (previous.retry !== 'spent') unresolved.value = { ...previous, retry: 'ready' }
        error.value = '暂未找到原回执；可能尚不可读取或已经过期，不能据此判断原操作未提交。'
      } else {
        error.value = '暂时无法确认本次解绑的回执或执行状态。未知不代表尚未提交或已经关闭连接。'
      }
    }
  })
}

watch(() => busy.value || unresolved.value !== null, locked => emit('lock', locked), { flush: 'sync' })
watch(session.state, () => {
  clearSensitive()
  closed.value = true
  busy.value = false
  error.value = '当前登录状态已变化。已清除原检查和回执。'
}, { flush: 'sync' })
onMounted(() => heading.value?.focus())
onBeforeUnmount(() => { active = false })
</script>

<template>
  <section class="entry-panel" aria-labelledby="premium-release-heading" :aria-busy="busy">
    <h4 id="premium-release-heading" ref="heading" tabindex="-1">本人正版绑定解绑</h4>
    <template v-if="!closed && !receipt && !unresolved">
      <p>
        {{ selected.gameName ?? '正版身份（未记录游戏名称）' }}
        <template v-if="selected.defaultDisplay"> · 读取清单时为默认展示；解绑后该绑定不再用作默认展示。</template>
      </p>
      <p class="mono-value">Minecraft UUID：{{ selected.identityUuid }}</p>
      <button v-if="!target" class="button secondary" :disabled="busy" @click="inspect">读取本人正版绑定管理详情</button>
      <form v-if="target" class="entry-confirm" @submit.prevent="submit">
        <p ref="review" tabindex="-1">已核对绑定 · 绑定时间：<time :datetime="target.detail.linkedAt">{{ securityLocalTime(target.detail.linkedAt) }}</time></p>
        <div class="notice warning">
          <strong>解绑会使旧绑定的准入失效，并可能结束该绑定下的游戏连接。</strong>
          <p>不会转移 Mojang 账号或凭据，不会删除或迁移游戏存档。再次绑定需要新的正版验证与授权。</p>
        </div>
        <label class="checkbox-label">
          <input v-model="confirmed" type="checkbox" :disabled="busy" />确认仅解除这条已检查的本人正版绑定。
        </label>
        <button class="button secondary" :disabled="busy || !confirmed">明确解绑本人正版账号</button>
      </form>
    </template>
    <div v-if="unresolved" class="entry-confirm">
      <p>只在此页面保留原操作键，切换登录或离开此页会清除。清除不会撤回可能已提交的解绑。</p>
      <button class="button secondary" :disabled="busy" @click="lookup">按原操作键查询解绑回执</button>
      <form v-if="unresolved.retry === 'ready'" class="retry-form" @submit.prevent="submit">
        <p>重试仍需原浏览器登录的近期 SSO 密码认证。使用完全相同的绑定引用、版本和键：若已提交只取原回执，否则仍可能提交解绑，不会作用于新的绑定。</p>
        <label class="checkbox-label">
          <input v-model="confirmed" type="checkbox" :disabled="busy" />确认只重试一次同一条原解绑命令。
        </label>
        <button class="button secondary" :disabled="busy || !confirmed">明确重试一次原解绑命令</button>
      </form>
      <p v-if="unresolved.retry === 'spent'">已使用本页唯一一次重试；仍可查询原回执。</p>
    </div>
    <div v-if="receipt" class="notice">
      <p role="status">{{ 'repeated' in receipt.fact && !receipt.fact.repeated ? '解绑已记录。' : '已取得原回执：解绑已记录。' }} 这不是当前绑定清单。</p>
      <p class="mono-value">操作引用：{{ receipt.fact.operationRef }} · UTC {{ receipt.fact.releasedAt }}</p>
      <p v-if="!outcome">{{ 'executionState' in receipt.fact && receipt.fact.executionState === 'ENFORCEMENT_PENDING' ? '执行尚在等待；' : '' }}尚未确认连接已实际关闭。</p>
      <div v-else role="status">
        <p v-if="outcome.execution.state === 'ENFORCEMENT_PENDING'">本次操作仍有待处理指令（{{ outcome.execution.pendingCommands }}）。</p>
        <p v-if="outcome.physical.state === 'PHYSICAL_CLOSED'">本次涉及的连接均有实际关闭证据。</p>
        <p v-else-if="outcome.physical.state === 'NOT_REQUIRED'">本次没有需要关闭的连接。</p>
        <p v-else>本次尚无实际关闭证据能确认涉及的连接全部关闭。</p>
      </div>
      <button class="button secondary" :disabled="busy" @click="lookup">读取本次正版解绑执行状态</button>
    </div>
    <p v-if="busy" role="status">正在核对当前登录并读取或提交本次解绑。</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <button class="button secondary close-release" :disabled="busy" @click="emit('close')">
      {{ unresolved ? '关闭并清除原操作键（不撤回解绑）' : '关闭正版解绑' }}
    </button>
  </section>
</template>

<style scoped>
.retry-form {
  display: grid;
  gap: 12px;
}
.close-release { margin-block-start: 12px; }
</style>
