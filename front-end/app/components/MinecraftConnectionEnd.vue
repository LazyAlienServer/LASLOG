<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { endMinecraftConnection, fetchConnectionEnd, inspectScopedEnd } from '~/utils/minecraft-connection-end'
import type { ConnectionEndReceipt } from '~/utils/minecraft-connection-end'
import type { ConnectionScope, MinecraftConnection } from '~/utils/minecraft-connections'
import { protectedLocalTime } from '~/utils/protected-page'

const props = defineProps<{ scope: ConnectionScope, checked: MinecraftConnection }>()
const target = computed(() => ({ scope: props.scope, checked: props.checked }))
const receipt = shallowRef<ConnectionEndReceipt | null>(null)
const checking = ref(false)
const prepared = ref(false)
const inspection = ref<string | null>(null)
const reason = ref('')
const confirmed = ref(false)
const recoveryKey = ref<string | null>(null)
const error = ref('')
const used = ref(false)
let generation = 0
const status = useExecutionCheck<ConnectionEndReceipt, ConnectionEndReceipt['progress']>({
  target: () => receipt.value ?? '',
  initial: () => receipt.value?.progress,
  status: value => value.progress,
  pending: state => state === 'PENDING' || state === 'ENFORCEMENT_PENDING',
  read: signal => fetchConnectionEnd(target.value, { operation: receipt.value!.operationRef }, signal),
})
const current = computed(() => status.error.value ? null : status.result.value ?? receipt.value)

async function prepare() {
  if (checking.value || used.value) return
  const request = ++generation
  checking.value = true
  error.value = ''
  try {
    if (props.scope.kind === 'server') {
      const value = await inspectScopedEnd(props.scope, props.checked)
      if (request !== generation) return
      inspection.value = value
    }
    prepared.value = true
  } catch {
    if (request === generation) error.value = '无法确认本服限定断开。请重新读取连接详情并检查当前权限、版本及部署能力；不会改用网关级断开。'
  } finally {
    if (request === generation) checking.value = false
  }
}

async function submit() {
  if (checking.value || used.value || !prepared.value || !confirmed.value || (props.scope.kind !== 'own' && !reason.value.trim())) return
  const request = ++generation
  const key = crypto.randomUUID()
  checking.value = true
  used.value = true
  prepared.value = false
  confirmed.value = false
  error.value = ''
  try {
    const value = await endMinecraftConnection(target.value, key, reason.value.trim(), inspection.value)
    if (request === generation) receipt.value = value
  } catch (failure) {
    if (request !== generation) return
    if (failure instanceof ApiFailure && failure.kind === 'http' && failure.status !== null && failure.status < 500) {
      error.value = failure.code === 'RECENT_AUTHENTICATION_REQUIRED'
        ? '需要同次登录的近期密码认证。完成后请重新读取详情，再明确确认；不会自动重发。'
        : '此操作被拒绝。请重查权限、范围及当前连接版本；不会自动重发。'
    } else {
      recoveryKey.value = key
      error.value = '提交结果未确认。可按本次操作键查询，不会再次提交断开。'
    }
  } finally {
    if (request === generation) {
      checking.value = false
      reason.value = ''
      inspection.value = null
    }
  }
}

async function recover() {
  if (!recoveryKey.value || checking.value) return
  const request = ++generation
  checking.value = true
  try {
    const value = await fetchConnectionEnd(target.value, { key: recoveryKey.value })
    if (request !== generation) return
    receipt.value = value
    recoveryKey.value = null
    error.value = ''
  } catch {
    if (request === generation) error.value = '无法确认原操作。找不到记录也不能证明未提交；不会再次提交。'
  } finally {
    if (request === generation) checking.value = false
  }
}

watch(reason, () => { confirmed.value = false })
onBeforeUnmount(() => { generation++ })
</script>

<template>
  <section class="entry-panel" :aria-busy="checking || status.busy.value">
    <h5>结束这条游戏连接</h5>
    <p>仅针对已检查的连接，不会更改白名单、封禁、账号绑定、浏览器或 SSO 登录。</p>
    <p v-if="scope.kind === 'server'">只有执行时仍核实为本服同一次到达的连接才会断开；读取记录不是当前位置的证明，不会回退到网关级断开。</p>
    <button v-if="!prepared && !used" class="button secondary" type="button" :disabled="checking" @click="prepare">检查结束这条连接</button>
    <form v-if="prepared" class="entry-form" @submit.prevent="submit">
      <label v-if="scope.kind !== 'own'">本次断开原因
        <input v-model="reason" maxlength="512" autocomplete="off" />
      </label>
      <label class="checkbox-label">
        <input v-model="confirmed" type="checkbox" :disabled="scope.kind !== 'own' && !reason.trim()" />确认结束这条 Minecraft 连接</label>
      <button class="button secondary" :disabled="!confirmed || checking">明确提交断开请求</button>
    </form>
    <p v-if="error" role="status">{{ error }}</p>
    <button v-if="recoveryKey" class="button secondary" type="button" :disabled="checking" @click="recover">查询本次提交结果</button>
    <div v-if="receipt && status.allowed.value" class="notice" role="status">
      <p v-if="current?.endedAt">LAS LOG 已记录连接结束：{{ protectedLocalTime(current.endedAt) }}。这不是客户端断线证明。</p>
      <p v-if="current?.progress === 'ENFORCEMENT_PENDING' || current?.progress === 'PENDING'">游戏执行待确认；尚不能认定玩家已断开。</p>
      <p v-else-if="current?.progress === 'CLAIMED'">网关已领取本服条件操作，未确认断开。</p>
      <p v-else-if="current?.progress === 'NO_ACTION'">本服条件操作没有执行断开（{{ current.outcome }}）。</p>
      <p v-else-if="current?.progress === 'UNCERTAIN'">本服条件操作结果不确定，未确认断开。</p>
      <p v-else-if="current?.progress === 'EXECUTED'">本服操作已完成，并收到与本次操作关联的物理关闭证据。</p>
      <p v-else-if="current?.progress === 'APPLIED'">已收到执行回执；仅凭此回执不能认定物理关闭。</p>
      <p v-if="current">物理关闭证据：{{ current.physical === 'PHYSICAL_CLOSED' ? '已确认' : '尚未确认' }}。</p>
      <p v-if="status.checking.value" class="caption">每 3 秒检查一次，最多 30 秒；不会重新提交断开。</p>
      <p v-if="status.error.value">执行状态暂不可用，请明确重查。</p>
      <button class="button secondary" type="button" :disabled="status.busy.value" @click="status.inspect">读取本次断开的执行状态</button>
    </div>
  </section>
</template>
