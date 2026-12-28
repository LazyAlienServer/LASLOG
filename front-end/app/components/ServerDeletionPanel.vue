<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import {
  changeServerDeletion,
  deletionActionLabel,
  deletionActions,
  fetchDeletionHistory,
  fetchServerDeletion,
} from '~/utils/server-deletion'
import type { DeletionAction, DeletionHistory, ServerDeletion } from '~/utils/server-deletion'
import { lifecycleReason } from '~/utils/server-lifecycle'

const server = ref('')
const checked = shallowRef<ServerDeletion | null>(null)
const action = ref<DeletionAction>('REQUEST')
const reason = ref('')
const confirmed = ref(false)
const busy = ref(false)
const error = ref('')
const message = ref('')
const session = useSession()
let live = true
let generation = 0
const history = shallowRef<DeletionHistory[] | null>(null)
const actions = computed(() => (checked.value ? deletionActions(checked.value) : []))
const valid = computed(() => {
  try {
    lifecycleReason(reason.value)
    return true
  } catch {
    return false
  }
})

const impact = useOperationImpact(() => {
  const row = checked.value
  if (!row?.serverRevision || action.value !== 'REQUEST' || !actions.value.includes('REQUEST')) return null
  return {
    action: 'SERVER_DELETE', scopeId: row.serverId, targetId: row.serverId,
    versions: [row.serverRevision, row.revision, row.requestId ?? ''], intent: reason.value,
  }
}, () => { confirmed.value = false })

function apply(value: ServerDeletion) {
  checked.value = value
  history.value = null
  confirmed.value = false
  action.value = deletionActions(value)[0] ?? 'REQUEST'
}

function failure(value: unknown) {
  checked.value = null
  history.value = null
  confirmed.value = false
  message.value = ''
  const code = value instanceof ApiFailure ? value.code : null
  error.value =
    code === 'RECENT_AUTHENTICATION_REQUIRED'
      ? '申请删除与解除暂缓需要发起登录最近15分钟密码证据；取消和设置暂缓不额外要求。认证返回后须重查并明确提交。'
      : '删除状态、版本或独立台账配置尚未确认，请重新检查后明确提交；不会自动重试。'
}

async function loadHistory() {
  if (busy.value || !checked.value) return
  const current = generation
  busy.value = true
  history.value = null
  confirmed.value = false
  error.value = ''
  try {
    const result = await fetchDeletionHistory(checked.value.serverId)
    if (live && current === generation) history.value = result
  } catch (value) {
    if (live && current === generation) failure(value)
  } finally {
    busy.value = false
  }
}

async function load() {
  if (busy.value) return
  const current = generation
  busy.value = true
  checked.value = null
  confirmed.value = false
  error.value = ''
  message.value = ''
  try {
    const result = await fetchServerDeletion(server.value)
    if (live && current === generation) apply(result)
  } catch (value) {
    if (live && current === generation) failure(value)
  } finally {
    busy.value = false
  }
}

async function submit() {
  if (
    busy.value ||
    !live ||
    !checked.value ||
    !actions.value.includes(action.value) ||
    !confirmed.value ||
    !valid.value
  )
    return
  if (action.value === 'REQUEST' && (!await impact.verify() || !confirmed.value)) return
  if (!checked.value) return
  const current = generation
  busy.value = true
  error.value = ''
  message.value = ''
  try {
    const result = await changeServerDeletion(checked.value, action.value, reason.value)
    if (live && current === generation) {
      apply(result)
      message.value = '删除治理状态已提交，请按当前状态处理；没有人工立即执行删除的入口。'
    }
  } catch (value) {
    if (live && current === generation) failure(value)
  } finally {
    busy.value = false
    confirmed.value = false
  }
}

watch(
  server,
  () => {
    generation++
    checked.value = null
    history.value = null
    confirmed.value = false
    message.value = ''
  },
  { flush: 'sync' },
)
watch(
  [action, reason],
  () => {
    confirmed.value = false
    message.value = ''
  },
  { flush: 'sync' },
)
watch(
  () => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null),
  () => {
    live = false
    generation++
    checked.value = null
    history.value = null
    server.value = ''
    reason.value = ''
    confirmed.value = false
  },
)
onBeforeUnmount(() => {
  live = false
  generation++
  checked.value = null
  history.value = null
  reason.value = ''
  confirmed.value = false
})
</script>

<template>
  <section class="entry-panel deletion-panel" aria-labelledby="server-deletion-heading" :aria-busy="busy">
    <h3 id="server-deletion-heading">服务器永久删除治理</h3>
    <p>仅平台管理员。先归档，再申请等待30天；不是归档后自动倒计时。取消或设置暂缓不额外验证密码，申请与解除暂缓需要近期密码。</p>
    <p>暂缓不暂停计时；解除后保留原截止，已经满30天时可能立即由系统执行。进入 EXECUTING 后不能取消或恢复，只能等待受控重试。独立台账未确认时不谎报删除完成。</p>
    <form class="entry-confirm" @submit.prevent="load">
      <label for="deletion-server-reference">待检查的服务器引用（也可检查已不在普通列表中的执行任务）</label>
      <input id="deletion-server-reference" v-model="server" :disabled="busy" autocomplete="off" />
      <button class="button secondary" :disabled="busy || !server">明确检查服务器删除状态</button>
    </form>
    <div v-if="checked" class="entry-confirm">
      <p>服务器引用：{{ checked.serverId }} · 删除状态 {{ checked.state }} · 请求版本 {{ checked.revision }}</p>
      <p v-if="checked.dueAt">原删除截止：{{ checked.dueAt }}。待执行／暂缓中须先明确取消，才能恢复服务器。</p>
      <p v-if="checked.irreversibleAt">不可逆执行起点：{{ checked.irreversibleAt }}。此页不展示旧服务器内容，也不是游戏侧执行回执。</p>
      <p v-if="checked.state === 'NONE' && checked.serverState !== 'ARCHIVED'">该服务器尚未归档，不能申请永久删除。</p>
      <form v-if="actions.length" @submit.prevent="submit">
        <label for="deletion-action">已检查请求的删除治理操作</label>
        <select id="deletion-action" v-model="action" :disabled="busy">
          <option v-for="item in actions" :key="item" :value="item">{{ deletionActionLabel[item] }}</option>
        </select>
        <p v-if="action === 'UNHOLD'" role="note">解除暂缓后不重新等待30天；原截止已过时可能立即开始不可逆执行。</p>
        <label for="deletion-reason">删除治理理由（必填单行，最多512字符）</label>
        <input id="deletion-reason" v-model="reason" :disabled="busy" autocomplete="off" />
        <OperationImpact
          v-if="action === 'REQUEST'"
          inspectable
          :items="impact.reading.value?.items"
          :status="impact.status.value"
          :pending="impact.pending.value"
          :disabled="busy || !valid"
          @inspect="impact.inspect"
        />
        <label class="checkbox-label">
          <input v-model="confirmed" type="checkbox" :disabled="busy || !valid || (action === 'REQUEST' && (!impact.ready.value || impact.pending.value))" />确认对已检查的服务器和精确请求版本执行所选删除治理操作，理解暂缓不重置原截止。</label>
        <button class="button secondary" :disabled="busy || !valid || !confirmed || impact.pending.value">明确提交删除治理操作</button>
      </form>
      <p>邮件渠道不可用（CHANNEL_UNAVAILABLE），没有发送或排队邮件；安全和生命周期通知不可静音。</p>
      <button class="button secondary" :disabled="busy" @click="loadHistory">明确读取删除治理历史</button>
      <div v-if="history" class="entry-confirm">
        <p>仅当前平台管理员可读最近100条治理历史；读取不执行删除，也不代表全平台保留清理已完成。</p>
        <p v-if="!history.length">尚无删除治理历史。</p>
        <div v-for="row in history" :key="row.eventId">
          <p>{{ deletionActionLabel[row.action] }} · {{ row.occurredAt }} · 操作人引用 {{ row.actorId }}</p>
          <p>治理理由：<RetainedText :text="row.reason" :expired="row.reasonExpired" />
          </p>
        </div>
      </div>
    </div>
    <p v-if="busy" role="status">正在检查或提交删除治理，请等待。</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="message" role="status">{{ message }}</p>
  </section>
</template>

<style scoped>
.deletion-panel {
  min-width: 0;
  overflow-wrap: anywhere;
}
</style>
