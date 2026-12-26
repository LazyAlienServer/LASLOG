<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchGatewayDetail, rotateGatewayCredential, revokeGateway } from '~/utils/gateways'
import type { GatewayDetail, GatewayIssued } from '~/utils/gateways'
import type { ExecutionReference } from '~/utils/game-execution'
import { normalizeServerText } from '~/utils/servers'

const props = defineProps<{ gatewayId: string, shown: boolean }>()
const emit = defineEmits<{
  inspected: [value: GatewayDetail]
  invalidated: []
  execution: [value: ExecutionReference]
}>()

type Action = 'ROTATE' | 'REVOKE'

interface Command {
  checked: GatewayDetail
  action: Action
  reason: string
  key: string
}

const session = useSession()
const detail = shallowRef<GatewayDetail | null>(null)
const command = shallowRef<Command | null>(null)
const receipt = shallowRef<Pick<GatewayIssued, 'revision' | 'credentialGeneration'> | null>(null)
const action = ref<Action>('ROTATE')
const reason = ref('')
const confirmed = ref(false)
const retryConfirmed = ref(false)
const busy = ref(false)
const error = ref('')
const message = ref('')
const secret = ref<string | null>(null)
let generation = 0

async function load() {
  if (busy.value) return
  const current = ++generation
  busy.value = true
  detail.value = null
  confirmed.value = false
  retryConfirmed.value = false
  secret.value = null
  error.value = ''
  try {
    const result = await fetchGatewayDetail(props.gatewayId)
    if (current !== generation) return
    detail.value = result
    emit('inspected', result)
  } catch {
    if (current === generation) error.value = '当前详情暂不可确认，请检查权限后明确重读。不会自动提交或重试凭据操作。'
  } finally {
    if (current === generation) busy.value = false
  }
}

async function submit(retry = false) {
  if (busy.value) return
  let operation: Command
  if (retry) {
    if (!command.value || !retryConfirmed.value) return
    operation = command.value
  } else {
    if (!detail.value || detail.value.state !== 'ACTIVE' || command.value || !confirmed.value || !reason.value.trim())
      return
    let normalized: string
    try {
      normalized = normalizeServerText(reason.value, 512, true, false)!
    } catch {
      error.value = '原因必须为 1–512 个码点的单行纯文本。'
      return
    }
    operation = { checked: detail.value, action: action.value, reason: normalized, key: crypto.randomUUID() }
  }
  const current = ++generation
  busy.value = true
  error.value = ''
  message.value = ''
  secret.value = null
  receipt.value = null
  detail.value = null
  command.value = operation
  emit('invalidated')
  try {
    const result = await (operation.action === 'ROTATE' ? rotateGatewayCredential : revokeGateway)(
      operation.checked,
      operation.reason,
      operation.key,
    )
    if (current !== generation) return
    receipt.value = { revision: result.revision, credentialGeneration: result.credentialGeneration }
    secret.value = props.shown ? result.credential : null
    command.value = null
    reason.value = ''
    message.value = result.repeated
      ? '已取得原操作回执；不是当前详情，且不会重放秘密。请明确读取当前详情。'
      : operation.action === 'ROTATE'
        ? '轮换已提交，旧凭据立即失效。请经安全渠道协调插件负责人安装新凭据；本页面不修改或重启插件。请明确读取当前详情。'
        : '撤销已提交且不可恢复，凭据已失效并清除范围。游戏连接是否物理断开须另查执行回执。请明确读取当前详情。'
    if (operation.action === 'REVOKE')
      emit('execution', { kind: 'GATEWAY', reference: props.gatewayId, initialState: result.executionState })
  } catch (failure) {
    if (current !== generation) return
    if (
      failure instanceof ApiFailure &&
      failure.kind === 'http' &&
      failure.status !== null &&
      failure.status < 500 &&
      failure.code
    ) {
      const stale = failure.status === 412
      const conflict = failure.code === 'IDEMPOTENCY_CONFLICT'
      const password = failure.code === 'RECENT_AUTHENTICATION_REQUIRED'
      if (retry && !stale && !conflict) {
        error.value = password
          ? '本次重试缺少当前登录的近期密码认证；原操作结果仍未知。不会自动重发。'
          : '本次重试被拒绝，不能据此判断原操作是否已提交。原命令尚未更改，不会自动重发。'
      } else {
        command.value = null
        error.value = stale
          ? '版本已变化（412）。原检查已失效，请重新读取当前详情并再次确认；未自动重试。'
          : password
            ? '本浏览器近期密码认证被拒绝或已过期。完成密码认证后重新读取、重新确认；不会自动重发。'
            : conflict
              ? '操作键冲突或已过期，不能复用该回执。请重新读取当前详情后决定新操作；未自动重试。'
              : '请求已被拒绝，请检查当前权限与状态后重新读取；未自动重试。'
      }
    } else
      error.value =
        '网络／服务响应未确认，操作可能已提交。可先读取当前详情，再明确重试保留的原命令：若已提交只返回无秘密回执；未提交可首次执行并交付秘密，不延长或替换已提交结果。'
  } finally {
    if (current === generation) {
      busy.value = false
      confirmed.value = false
      retryConfirmed.value = false
    }
  }
}

function discard() {
  if (busy.value) return
  command.value = null
  detail.value = null
  reason.value = ''
  confirmed.value = false
  retryConfirmed.value = false
  error.value = ''
  message.value = '已放弃内存中的原命令；这不会撤回可能已提交的操作。请重新读取当前详情。'
}

watch(() => props.shown, shown => { if (!shown) secret.value = null })
watch([action, reason], () => {
  confirmed.value = false
})

function reset() {
  generation++
  secret.value = null
  command.value = null
  detail.value = null
  receipt.value = null
  reason.value = ''
  confirmed.value = false
  retryConfirmed.value = false
  busy.value = false
  error.value = ''
  message.value = ''
}

watch(() => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null), reset, {
  flush: 'sync',
})
onBeforeUnmount(reset)
</script>

<template>
  <section class="entry-panel" aria-labelledby="gateway-credentials-title">
    <h3 id="gateway-credentials-title">轮换或撤销凭据</h3>
    <p>轮换立即停用旧凭据，不改端点绑定派生的服务器范围。撤销为终态，清除凭据及范围，不能恢复。历史秘密不可查询。</p>
    <button class="button secondary" :disabled="busy" @click="load">读取当前凭据详情</button>
    <div v-if="detail" class="notice">
      <p>{{ detail.name }} · 当前状态 {{ detail.state }} · 当前版本 {{ detail.revision }} · 凭据代次 {{ detail.credentialGeneration }}</p>
      <p class="mono-value">端点绑定派生范围：{{ detail.serverIds.join('、') || '没有服务器范围' }}</p>
      <p v-if="detail.state === 'REVOKED'">此网关已终态撤销，不能轮换或再次撤销。执行状态仍可独立读取。</p>
    </div>
    <form v-if="detail?.state === 'ACTIVE' && !command" class="entry-form" @submit.prevent="submit()">
      <label for="gateway-credential-action">凭据操作</label>
      <select id="gateway-credential-action" v-model="action" :disabled="busy">
        <option value="ROTATE">轮换凭据（立即停旧）</option>
        <option value="REVOKE">终态撤销网关（不可恢复）</option>
      </select>
      <label for="gateway-credential-reason">凭据操作原因</label>
      <input id="gateway-credential-reason" v-model="reason" maxlength="512" autocomplete="off" :disabled="busy" />
      <p v-if="action === 'REVOKE'" class="notice warning">不可恢复：此网关将失去全部服务器范围。撤销提交不等于已有玩家已物理断开。</p>
      <label class="checkbox-label">
        <input v-model="confirmed" type="checkbox" :disabled="busy || !reason.trim()" />{{ action === 'ROTATE' ? '确认轮换已检查版本的凭据，旧凭据立即失效，新秘密仅首次交付。' : '确认终态撤销已检查版本的网关，清除全部范围且不能恢复。' }}</label>
      <button
        class="button"
        :class="action === 'REVOKE' ? 'secondary' : 'primary'"
        :disabled="busy || !confirmed"
      >{{ action === 'ROTATE' ? '明确轮换凭据' : '明确终态撤销网关' }}</button>
    </form>
    <div v-if="command" class="entry-confirm">
      <p>结果未确认的原命令：{{ command.action === 'ROTATE' ? '轮换' : '终态撤销' }} · 原版本 {{ command.checked.revision }}。重读详情不会修改此命令的版本、原因或操作键。</p>
      <p class="mono-value">原原因：{{ command.reason }}</p>
      <label class="checkbox-label">
        <input v-model="retryConfirmed" type="checkbox" :disabled="busy" />确认仅重试同一原命令；已提交只返回无秘密回执，未提交可首次执行，不延长或替换已提交结果。</label>
      <button class="button secondary" :disabled="busy || !retryConfirmed" @click="submit(true)">明确重试原凭据命令</button>
      <button class="button secondary" :disabled="busy" @click="discard">放弃原命令（不撤回已提交操作）</button>
    </div>
    <p v-if="busy" role="status">正在读取或提交，请勿重复操作。</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <div v-if="message" role="status" class="notice">
      <p>{{ message }}</p>
      <p v-if="receipt">操作回执版本 {{ receipt.revision }} · 凭据代次 {{ receipt.credentialGeneration }}（不代表当前详情）</p>
    </div>
    <div v-if="secret" class="entry-confirm">
      <p>新凭据仅在本页面内存显示；重读、离开页面或清除后不可恢复。不要把它放入 URL、日志或聊天。</p>
      <code class="mono-value">{{ secret }}</code>
      <button class="button secondary" @click="secret = null">清除新凭据</button>
    </div>
  </section>
</template>
