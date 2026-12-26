<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { changeServerLifecycle, fetchLifecycleHistory, lifecycleReason } from '~/utils/server-lifecycle'
import type { LifecycleHistory, LifecycleResult } from '~/utils/server-lifecycle'
import type { ServerDetail } from '~/utils/servers'

const props = defineProps<{ checked: ServerDetail; platform: boolean }>()
const emit = defineEmits<{ changed: [result: LifecycleResult]; invalidated: [message: string] }>()
const session = useSession()
const reason = ref('')
const confirmed = ref(false)
const busy = ref(false)
const error = ref('')
const history = shallowRef<LifecycleHistory[] | null>(null)
let live = true
let generation = 0
const action = computed(() => (props.checked.state === 'ACTIVE' ? ('ARCHIVE' as const) : ('RESTORE' as const)))
const valid = computed(() => {
  try {
    lifecycleReason(reason.value)
    return true
  } catch {
    return false
  }
})

const impact = useOperationImpact(() => {
  if (!props.platform || action.value !== 'ARCHIVE') return null
  const { serverId, revision } = props.checked
  return {
    action: 'SERVER_ARCHIVE', scopeId: serverId, targetId: serverId,
    versions: [revision], intent: reason.value,
  }
}, () => { confirmed.value = false })

function failure(value: unknown) {
  confirmed.value = false
  history.value = null
  const code = value instanceof ApiFailure ? value.code : null
  error.value =
    code === 'RECENT_AUTHENTICATION_REQUIRED'
      ? '归档与恢复均需要当前浏览器登录最近15分钟密码证据。认证返回后须重新检查服务器并明确提交，不会自动执行。'
      : '生命周期状态或版本无法确认。请重新读取管理列表与详情，再检查后明确提交；不会自动重试。'
  if (
    [
      'ACCESS_DENIED',
      'RESOURCE_NOT_FOUND',
      'SSO_ACCESS_DENIED',
      'SESSION_EXPIRED',
      'PLATFORM_ACCESS_SUSPENDED',
    ].includes(code ?? '')
  )
    reason.value = ''
  emit('invalidated', error.value)
}

async function load() {
  if (busy.value) return
  const current = generation
  busy.value = true
  error.value = ''
  confirmed.value = false
  try {
    const result = await fetchLifecycleHistory(props.checked.serverId)
    if (live && current === generation) history.value = result
  } catch (value) {
    if (live && current === generation) failure(value)
  } finally {
    if (live) busy.value = false
  }
}

async function submit() {
  if (busy.value || !props.platform || !valid.value || !confirmed.value) return
  if (action.value === 'ARCHIVE' && (!await impact.verify() || !confirmed.value)) return
  const current = generation
  busy.value = true
  error.value = ''
  try {
    const result = await changeServerLifecycle(props.checked, action.value, reason.value)
    if (live && current === generation) {
      confirmed.value = false
      emit('changed', result)
    }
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
  reason,
  () => {
    confirmed.value = false
  },
  { flush: 'sync' },
)
watch(
  () => `${props.checked.serverId}:${props.checked.revision}:${props.platform}`,
  () => {
    generation++
    history.value = null
    confirmed.value = false
    reason.value = ''
  },
  { flush: 'sync' },
)
watch(
  () => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null),
  () => {
    live = false
    generation++
    history.value = null
    confirmed.value = false
    reason.value = ''
  },
)
onBeforeUnmount(() => {
  live = false
  generation++
  confirmed.value = false
  reason.value = ''
})
</script>

<template>
  <section class="entry-panel lifecycle-panel" aria-labelledby="server-lifecycle-heading" :aria-busy="busy">
    <h3 id="server-lifecycle-heading">服务器归档与恢复</h3>
    <p>归档暂停新访问、关闭待审初始／续期申请且不新增冷却；保留权益、封禁和历史，到期照常。恢复不复活旧申请／权益，申请入口保持 PAUSED。</p>
    <p>归档期间继续处理封禁、解封和申诉；解封不解除服务器归档。领域状态与游戏执行分别确认；提交后在范围执行面板检查 pending／回执。</p>
    <button class="button secondary" :disabled="busy" @click="load">明确读取服务器生命周期历史</button>
    <div v-if="history" class="entry-confirm">
      <p v-if="!history.length">尚无归档／恢复历史。</p>
      <div v-for="row in history" :key="row.eventId">
        <p>{{ row.action }} · 版本 {{ row.revision }} · {{ row.occurredAt }}</p>
        <p>实际操作人：{{ row.actorPrincipalId }} · 本次关闭申请 {{ row.closedApplications }}</p>
        <p>生命周期理由：<RetainedText :text="row.reason" :expired="row.reasonExpired" />
        </p>
        <p>邮件渠道不可用（CHANNEL_UNAVAILABLE），没有发送或排队邮件。</p>
      </div>
    </div>
    <form v-if="platform" class="entry-confirm" @submit.prevent="submit">
      <p>当前 {{ checked.state }} · 已检查服务器版本 {{ checked.revision }}。仅平台管理员可操作，归档与恢复均须发起登录近期密码。</p>
      <label for="server-lifecycle-reason">{{ action === 'ARCHIVE' ? '归档' : '恢复' }}服务器理由（必填，最多512字符）</label>
      <input id="server-lifecycle-reason" v-model="reason" :disabled="busy" autocomplete="off" />
      <p v-if="reason && !valid" role="alert">请输入必填单行纯文本理由，最多512字符。</p>
      <OperationImpact
        v-if="action === 'ARCHIVE'"
        inspectable
        :items="impact.reading.value?.items"
        :status="impact.status.value"
        :pending="impact.pending.value"
        :disabled="busy || !valid"
        @inspect="impact.inspect"
      />
      <label class="checkbox-label">
        <input v-model="confirmed" type="checkbox" :disabled="busy || !valid || (action === 'ARCHIVE' && (!impact.ready.value || impact.pending.value))" />确认按已检查服务器版本{{ action === 'ARCHIVE' ? '归档并关闭所有待审申请' : '恢复但保持申请入口暂停' }}，保留独立历史与到期。</label>
      <button
        class="button secondary"
        :disabled="busy || !valid || !confirmed || impact.pending.value"
      >{{ action === 'ARCHIVE' ? '明确归档服务器' : '明确恢复服务器' }}</button>
    </form>
    <p v-else>你可读取本服生命周期历史；归档与恢复仅平台管理员可执行。</p>
    <p v-if="busy" role="status">正在确认生命周期状态，请等待。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>

<style scoped>
.lifecycle-panel {
  min-width: 0;
  overflow-wrap: anywhere;
}
</style>
