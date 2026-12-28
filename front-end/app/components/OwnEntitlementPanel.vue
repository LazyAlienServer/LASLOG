<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { endEntitlement, fetchEntitlementDetail } from '~/utils/entitlement-governance'
import type { EntitlementDetail, GameExecutionState } from '~/utils/entitlement-governance'
import { fetchOwnEntitlements } from '~/utils/whitelist-review'
import type { OwnEntitlement } from '~/utils/whitelist-review'
import { fetchOwnSupport } from '~/utils/entitlement-support'
import type { EntitlementSupport } from '~/utils/entitlement-support'

const props = defineProps<{ serverRef: string, focused?: boolean }>()
const emit = defineEmits<{ ended: [] }>()
const session = useSession()
const rows = shallowRef<OwnEntitlement[] | null>(null)
const detail = shallowRef<EntitlementDetail | null>(null)
const support = shallowRef<EntitlementSupport | null>(null)
const executionState = ref<GameExecutionState>()
const selected = ref('')
const confirmed = ref(false)
const busy = ref(false)
const error = ref('')
const message = ref('')
let live = true
let generation = 0

function invalidate() {
  generation++
  rows.value = null
  detail.value = null
  support.value = null
  executionState.value = undefined
  confirmed.value = false
}

async function loadSupport() {
  if (busy.value || !props.serverRef.trim()) return
  support.value = null
  const current = generation
  busy.value = true
  error.value = ''
  try {
    const result = await fetchOwnSupport(props.serverRef.trim())
    if (live && current === generation) support.value = result
  } catch (value) {
    if (live && current === generation) failure(value)
  } finally {
    if (live) busy.value = false
  }
}

function failure(value: unknown) {
  invalidate()
  const code = value instanceof ApiFailure ? value.code : null
  error.value = ['VERSION_CONFLICT', 'STATE_CONFLICT'].includes(code ?? '')
    ? '权益版本、到期或状态已变化。请重新读取本人权益与详情，检查后明确提交；不会自动重试。'
    : '本人权益暂时无法确认。请检查会话与服务后明确重新读取。'
}

async function load() {
  if (busy.value || !props.serverRef.trim()) return
  invalidate()
  const current = generation
  busy.value = true
  error.value = ''
  message.value = ''
  try {
    const result = await fetchOwnEntitlements(props.serverRef.trim())
    if (live && current === generation) rows.value = result
  } catch (value) {
    if (live && current === generation) failure(value)
  } finally {
    if (live) busy.value = false
  }
}

async function inspect() {
  if (busy.value || !rows.value?.some(row => row.entitlementId === selected.value)) return
  detail.value = null
  confirmed.value = false
  const current = generation
  busy.value = true
  error.value = ''
  message.value = ''
  try {
    const result = await fetchEntitlementDetail(props.serverRef.trim(), selected.value, true)
    if (live && current === generation) detail.value = result
  } catch (value) {
    if (live && current === generation) failure(value)
  } finally {
    if (live) busy.value = false
  }
}

async function surrender() {
  if (busy.value || !confirmed.value || detail.value?.state !== 'ACTIVE') return
  const current = generation
  busy.value = true
  error.value = ''
  try {
    const result = await endEntitlement(detail.value, 'surrender')
    if (!live || current !== generation) return
    invalidate()
    detail.value = result
    executionState.value = result.executionState
    message.value =
      result.state === 'VOLUNTARY_SURRENDER'
        ? '本人权益已主动放弃，不新增申请冷却；其他既有冷却仍有效。旧权益不会复活，请重新读取本人申请状态。'
        : `实际结果：${result.state}，资格或期限已先结束，未执行主动放弃、不新增冷却。请重新读取。`
    emit('ended')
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
  selected,
  () => {
    generation++
    detail.value = null
    executionState.value = undefined
    confirmed.value = false
    message.value = ''
  },
  { flush: 'sync' },
)
watch(
  () => props.serverRef,
  () => {
    invalidate()
    selected.value = ''
    error.value = ''
    message.value = ''
  },
  { flush: 'sync' },
)
watch(
  () => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null),
  () => {
    live = false
    invalidate()
  },
  { flush: 'sync' },
)
onMounted(() => { if (props.focused) void load() })
onBeforeUnmount(() => {
  live = false
  invalidate()
})
</script>

<template>
  <section class="entry-panel own-entitlements" aria-labelledby="own-entitlement-heading" :aria-busy="busy">
    <h3 id="own-entitlement-heading">本人独立白名单权益</h3>
    <button class="button secondary" :disabled="busy || !serverRef.trim()" @click="loadSupport">读取当前权益支持汇总</button>
    <EntitlementSupportFacts v-if="support" :support="support" />
    <p>下方按来源查看和操作。放弃一份不代表失去本服全部资格；请重新读取汇总确认是否仍有其他来源支持。</p>
    <button class="button secondary" :disabled="busy || !serverRef.trim()" @click="load">读取本人独立白名单权益</button>
    <div v-if="rows" class="entry-confirm">
      <p v-if="!rows.length">本人没有此服务器的独立权益记录。</p>
      <div v-for="row in rows" :key="row.entitlementId">
        <p>权益 {{ row.entitlementId }} · {{ row.state }}</p>
        <p>{{ row.source === 'DIRECT_GRANT' ? '管理员直接授予' : row.source === 'MEMBER_INVITATION' ? '成员邀请接受' : `来源申请 ${row.applicationId}` }} · 建立 {{ row.createdAt }}</p>
        <p>到期 {{ row.expiresAt ?? '无绝对期限' }}<span v-if="row.endedAt"> · 结束 {{ row.endedAt }}</span>
        </p>
      </div>
      <form v-if="rows.length" class="entry-form" @submit.prevent="inspect">
        <label for="own-entitlement-selection">本人权益记录</label>
        <select id="own-entitlement-selection" v-model="selected" :disabled="busy">
          <option value="">请选择</option>
          <option
            v-for="row in rows"
            :key="row.entitlementId"
            :value="row.entitlementId"
          >{{ row.state }} · {{ row.entitlementId }}</option>
        </select>
        <button class="button secondary" :disabled="busy || !selected">明确读取本人权益详情</button>
      </form>
    </div>
    <div v-if="detail" class="entry-confirm">
      <EntitlementFacts :detail="detail" />
      <EntitlementExtensionHistory
        :key="`${detail.entitlementId}:${detail.revision}`"
        :server-ref="detail.serverId"
        :entitlement-ref="detail.entitlementId"
        :own="true"
      />
      <form v-if="detail.state === 'ACTIVE'" class="entry-form" @submit.prevent="surrender">
        <p>主动放弃不可撤销，只结束这份本人权益，不新增重新申请冷却，也不清除其他既有冷却。重新授予会创建新记录，管理员不能代本人放弃。</p>
        <label class="checkbox-label">
          <input v-model="confirmed" type="checkbox" :disabled="busy" />确认主动放弃这份本人权益，了解旧权益不可恢复。</label>
        <button class="button secondary" :disabled="busy || !confirmed">明确放弃本人权益</button>
      </form>
    </div>
    <EntitlementExecutionState
      v-if="detail && detail.state !== 'ACTIVE'"
      :key="detail.entitlementId"
      :server-ref="detail.serverId"
      :entitlement-ref="detail.entitlementId"
      :own="true"
      :initial-state="executionState"
    />
    <p>权益记录不代表账号、服务器、身份链接和游戏准入条件均已满足；权益变更与游戏执行回执分别确认。</p>
    <p v-if="busy" role="status">正在确认本人权益与当前状态。</p>
    <p v-if="error" role="alert" class="caption">{{ error }}</p>
    <p v-if="message" role="status" class="caption">{{ message }}</p>
  </section>
</template>

<style scoped>
.own-entitlements {
  min-width: 0;
  overflow-wrap: anywhere;
}
</style>
