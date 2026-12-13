<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { governanceReason } from '~/utils/entitlement-governance'
import { endCooldown, fetchCooldown } from '~/utils/extension-cooldown'
import type { CheckedCooldown } from '~/utils/extension-cooldown'

const props = defineProps<{ serverRef: string }>()
const emit = defineEmits<{ changed: [] }>()
const session = useSession()
const principal = ref('')
const reason = ref('')
const confirmed = ref(false)
const checked = shallowRef<CheckedCooldown | null>(null)
const busy = ref(false)
const error = ref('')
let live = true
let generation = 0
const valid = computed(() => {
  try {
    governanceReason(reason.value)
    return true
  } catch {
    return false
  }
})

function invalidate() {
  generation++
  checked.value = null
  confirmed.value = false
}

function failure(value: unknown) {
  invalidate()
  const code = value instanceof ApiFailure ? value.code : null
  error.value =
    code === 'RECENT_AUTHENTICATION_REQUIRED'
      ? '提前结束冷却需要当前浏览器登录最近15分钟密码证据。认证返回后重新检查来源，再明确提交；不会自动执行。'
      : ['STATE_CONFLICT', 'VERSION_CONFLICT'].includes(code ?? '')
        ? '冷却来源、期限或服务器版本已变化。请重新检查，不会自动重试。'
        : '申请冷却暂时无法确认。请检查当前平台管理员权限、会话与服务后重新检查。'
}

async function inspect() {
  if (busy.value || !principal.value.trim()) return
  invalidate()
  const current = generation
  busy.value = true
  error.value = ''
  try {
    const result = await fetchCooldown(props.serverRef, principal.value.trim())
    if (live && current === generation) checked.value = result
  } catch (value) {
    if (live && current === generation) failure(value)
  } finally {
    if (live) busy.value = false
  }
}

async function submit() {
  if (busy.value || !checked.value?.sources.length || !confirmed.value || !valid.value) return
  const current = generation
  busy.value = true
  error.value = ''
  try {
    await endCooldown(checked.value, reason.value)
    if (!live || current !== generation) return
    invalidate()
    reason.value = ''
    emit('changed')
  } catch (value) {
    if (live && current === generation) failure(value)
  } finally {
    if (live) {
      busy.value = false
      confirmed.value = false
    }
  }
}

watch(
  principal,
  () => {
    invalidate()
    error.value = ''
  },
  { flush: 'sync' },
)
watch(
  reason,
  () => {
    confirmed.value = false
  },
  { flush: 'sync' },
)
watch(
  () => props.serverRef,
  () => {
    invalidate()
    principal.value = ''
    reason.value = ''
    error.value = ''
  },
  { flush: 'sync' },
)
watch(
  () => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null),
  () => {
    live = false
    invalidate()
    reason.value = ''
  },
  { flush: 'sync' },
)
onBeforeUnmount(() => {
  live = false
  invalidate()
  reason.value = ''
})
</script>

<template>
  <section class="entry-panel cooldown-panel" aria-labelledby="cooldown-governance-heading" :aria-busy="busy">
    <h3 id="cooldown-governance-heading">平台管理员申请冷却治理</h3>
    <p>只提前结束本次明确检查的同服务器冷却来源，后续新增冷却仍有效；不改原申请或权益终态，不解除封禁或授予白名单。</p>
    <form class="entry-form" @submit.prevent="inspect">
      <label for="cooldown-target">冷却目标 LAS LOG 主体引用</label>
      <input id="cooldown-target" v-model="principal" :disabled="busy" autocomplete="off" required />
      <button class="button secondary" :disabled="busy || !principal.trim()">明确检查申请冷却来源</button>
    </form>
    <div v-if="checked" class="entry-confirm">
      <p>已检查冷却目标：{{ checked.principalId }} · 服务器版本 {{ checked.serverRevision }}</p>
      <p v-if="!checked.sources.length">当前没有有效且未豁免的申请冷却。</p>
      <template v-else>
        <p>当前冷却截止：{{ checked.cooldownUntil }}</p>
        <div v-for="source in checked.sources" :key="`${source.kind}:${source.sourceId}`">
          <p>来源 {{ source.kind }} · {{ source.sourceId }}</p>
          <p>原结束 {{ source.endedAt }} · 冷却截止 {{ source.cooldownUntil }}</p>
        </div>
        <form class="entry-form" @submit.prevent="submit">
          <p>需当前登录最近15分钟密码证据。来源变更或到期后须重新检查；认证返回不会自动提交。</p>
          <label for="cooldown-reason">提前结束冷却理由（必填，最多512字符）</label>
          <input id="cooldown-reason" v-model="reason" :disabled="busy" autocomplete="off" />
          <p v-if="reason && !valid" role="alert">理由须为512字符以内的单行纯文本。</p>
          <label class="checkbox-label">
            <input v-model="confirmed" type="checkbox" :disabled="busy || !valid" />确认只提前结束上述已检查的精确冷却来源。</label>
          <button class="button secondary" :disabled="busy || !valid || !confirmed">明确提前结束已检查冷却</button>
        </form>
      </template>
    </div>
    <p v-if="busy" role="status">正在确认平台权限与精确冷却来源。</p>
    <p v-if="error" role="alert" class="caption">{{ error }}</p>
  </section>
</template>

<style scoped>
.cooldown-panel { overflow-wrap: anywhere; }
</style>
