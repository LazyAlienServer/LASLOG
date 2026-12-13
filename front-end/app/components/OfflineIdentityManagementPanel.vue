<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import {
  fetchOfflineIdentity,
  fetchOfflineReleaseStatus,
  releaseOfflineIdentity,
} from '~/utils/offline-identity-release'
import type { OfflineIdentity, OfflineReleased, OfflineReleaseStatus } from '~/utils/offline-identity-release'
import { securityLocalTime } from '~/utils/browser-sessions'

const props = defineProps<{ identityUuid: string }>()
const emit = defineEmits<{ invalidateSibling: []; recheckCurrent: [message: string] }>()
const session = useSession()
const detail = shallowRef<OfflineIdentity | null>(null)
const receipt = shallowRef<OfflineReleased | null>(null)
const outcome = shallowRef<OfflineReleaseStatus | null>(null)
const original = shallowRef<{ checked: OfflineIdentity; key: string } | null>(null)
const acknowledged = ref(false)
const confirmed = ref(false)
const retryAcknowledged = ref(false)
const retryConfirmed = ref(false)
const busy = ref(false)
const error = ref('')
const message = ref('')
let generation = 0

function clearConsent() {
  acknowledged.value = false
  confirmed.value = false
  retryAcknowledged.value = false
  retryConfirmed.value = false
}

function reset() {
  detail.value = null
  receipt.value = null
  outcome.value = null
  original.value = null
  clearConsent()
}

function authFailure(failure: unknown) {
  if (!(failure instanceof ApiFailure)) return false
  if (failure.status === 403 && failure.code !== 'RECENT_AUTHENTICATION_REQUIRED') {
    reset()
    message.value = ''
    return false
  }
  if (failure.status !== 401) return false
  reset()
  message.value = ''
  emit('recheckCurrent', '离线身份管理认证已失效，已清除敏感结果并只读重查此浏览器；不推断原释放命令成败。')
  return true
}

async function inspect() {
  if (busy.value) return
  const current = ++generation
  detail.value = null
  outcome.value = null
  clearConsent()
  busy.value = true
  error.value = ''
  message.value = ''
  try {
    const result = await fetchOfflineIdentity(props.identityUuid)
    if (current === generation) detail.value = result
  } catch (failure) {
    if (current !== generation) return
    emit('invalidateSibling')
    if (!authFailure(failure))
      error.value =
        '当前本人OFFLINE绑定暂不可读，或已不再属于本次可管理范围。不会披露后来的绑定者；请检查权限／服务后明确重读。'
  } finally {
    if (current === generation) busy.value = false
  }
}

async function release(retry = false) {
  if (busy.value) return
  const command = retry
    ? original.value
    : detail.value && acknowledged.value && confirmed.value
      ? { checked: detail.value, key: crypto.randomUUID() }
      : null
  if (!command || (retry && (!retryAcknowledged.value || !retryConfirmed.value))) return
  const current = ++generation
  busy.value = true
  error.value = ''
  message.value = ''
  detail.value = null
  outcome.value = null
  receipt.value = null
  original.value = command
  clearConsent()
  try {
    const result = await releaseOfflineIdentity(command.checked, command.key)
    if (current !== generation) return
    receipt.value = result
    original.value = null
    emit('invalidateSibling')
    message.value = result.repeated
      ? '已取得原释放回执，未重新释放或认领；这不是当前绑定归属。物理效果须明确读取本次operation。'
      : 'OFFLINE绑定释放事实已提交；旧挑战／准入须按后端屏障失效。其他人可用全新挑战认领，存档不清除。提交不代表连接已物理关闭。'
  } catch (failure) {
    if (current !== generation) return
    emit('invalidateSibling')
    if (authFailure(failure)) return
    const refused =
      failure instanceof ApiFailure &&
      failure.kind === 'http' &&
      failure.status !== null &&
      failure.status < 500 &&
      failure.code !== null
    if (refused) {
      const password = failure.code === 'RECENT_AUTHENTICATION_REQUIRED'
      const stale = failure.code === 'VERSION_CONFLICT'
      const conflict = failure.code === 'IDEMPOTENCY_CONFLICT'
      if (!retry || stale || conflict) original.value = null
      error.value = password
        ? retry
          ? '本次重试缺少发起登录的近期密码证据，不能判断原释放是否已提交。请在SSO验证密码；页面不会自动重发。'
          : '需要发起本次操作的浏览器登录最近15分钟密码证据。请在SSO完成认证后重读当前绑定并重新确认；不会自动重发。'
        : stale
          ? '绑定管理版本已变化（409），请重新读取；不会沿用旧确认释放后来新绑定。'
          : conflict
            ? '原回执键冲突或已过期，请重新检查；不能据此判断原释放是否已提交。未自动重试。'
            : retry
              ? '本次重试被拒绝，不能判断原释放是否已提交。请检查当前权限与绑定；未自动重试，不披露后来绑定者。'
              : '释放请求被拒绝，请重新检查当前权限与绑定；未自动重试，不披露后来绑定者。'
    } else
      error.value =
        '释放结果未知，可能已提交；尚未取得operationRef，不能猜测或读取operation。可安全重读本UUID管理详情，或再次明确两项确认后用同一原linkRef／版本／key重试；已提交只返原事实，不改变后来的归属。'
  } finally {
    if (current === generation) {
      busy.value = false
      clearConsent()
    }
  }
}

async function status() {
  if (busy.value || !receipt.value) return
  const checked = receipt.value
  const current = ++generation
  busy.value = true
  error.value = ''
  outcome.value = null
  clearConsent()
  try {
    const result = await fetchOfflineReleaseStatus(checked)
    if (current === generation) outcome.value = result
  } catch (failure) {
    if (current !== generation) return
    emit('invalidateSibling')
    if (!authFailure(failure))
      error.value =
        '本次释放operation状态不可确认或已不再保留；未知不是物理关闭或clean。原释放回执不授予后来的绑定归属。'
  } finally {
    if (current === generation) busy.value = false
  }
}

function discard() {
  if (busy.value) return
  original.value = null
  detail.value = null
  clearConsent()
  message.value = '只清除了内存原命令，不撤回可能已提交的释放。请明确重读。'
  error.value = ''
}

watch(
  () => props.identityUuid,
  () => {
    generation++
    reset()
    busy.value = false
    error.value = ''
    message.value = ''
  },
  { flush: 'sync' },
)
watch(
  () => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null),
  () => {
    generation++
    reset()
    busy.value = false
    error.value = ''
    message.value = ''
  },
  { flush: 'sync' },
)
onBeforeUnmount(() => {
  generation++
  reset()
})
</script>

<template>
  <section class="entry-panel" aria-labelledby="offline-release-heading" :aria-busy="busy">
    <h4 id="offline-release-heading">仅本人OFFLINE身份解绑</h4>
    <p class="mono-value">待检查离线角色UUID：{{ identityUuid }}</p>
    <p>名称未提供，不猜名字。这里只释放OFFLINE，不处理PREMIUM、legacy路线、SSO删除或清档。须另读当前linkRef／版本，不能把UUID当管理引用。</p>
    <button class="button secondary" :disabled="busy" @click="inspect">读取本人离线绑定管理详情</button>
    <div class="notice warning">
      <strong>存档交接风险：</strong>其他用户用新挑战重新绑定后，可能获得此UUID原有背包、末影箱、进度及角色数据。LASLOG不会自动清空、隔离或迁移存档，也不额外封存角色；不转移LASLOG账号、角色、白名单或按账号封禁。需要清档须另走服务器管理流程。</div>
    <form v-if="detail && !original" class="entry-confirm" @submit.prevent="release()">
      <p class="mono-value">已读linkRef {{ detail.linkRef }} · 管理版本 {{ detail.revision }} · {{ detail.state }}</p>
      <p>绑定时间 {{ securityLocalTime(detail.linkedAt) }} · UTC {{ detail.linkedAt }}</p>
      <label class="checkbox-label">
        <input v-model="acknowledged" type="checkbox" :disabled="busy" />我理解其他人重新认领可能取得该角色原有游戏存档，并明确接受此后果。</label>
      <label class="checkbox-label">
        <input v-model="confirmed" type="checkbox" :disabled="busy" />确认只释放这条已检查的本人OFFLINE绑定；旧授权不能被新认领复用。</label>
      <button class="button secondary" :disabled="busy || !acknowledged || !confirmed">明确释放本人离线绑定</button>
    </form>
    <div v-if="original" class="entry-confirm">
      <p class="mono-value">结果未知原命令linkRef {{ original.checked.linkRef }} · 原版本 {{ original.checked.revision }}</p>
      <p>尚无operationRef；重读不会改原命令，不猜后来绑定归属。</p>
      <label class="checkbox-label">
        <input v-model="retryAcknowledged" type="checkbox" :disabled="busy" />再次确认存档交接风险：后来认领者可能取得此UUID原有游戏数据。</label>
      <label class="checkbox-label">
        <input v-model="retryConfirmed" type="checkbox" :disabled="busy" />确认仅同一原linkRef／版本／key重试，不释放或认领新的绑定。</label>
      <button
        class="button secondary"
        :disabled="busy || !retryAcknowledged || !retryConfirmed"
        @click="release(true)"
      >明确重试原离线释放命令</button>
      <button class="button secondary" :disabled="busy" @click="discard">放弃内存原释放命令（不撤回操作）</button>
    </div>
    <div v-if="receipt" class="notice" role="status">
      <p>{{ message }}</p>
      <p class="mono-value">原operation {{ receipt.operationRef }} · RELEASED · 结果版本 {{ receipt.revision }} · UTC {{ receipt.releasedAt }}</p>
      <p v-if="!outcome">{{ receipt.executionState === 'ENFORCEMENT_PENDING' ? '本次释放执行待确认；物理状态尚未读取。' : '物理状态尚未读取；HTTP成功不证明关闭。' }}</p>
      <button class="button secondary" :disabled="busy" @click="status">读取本次离线释放operation状态</button>
    </div>
    <div v-if="outcome" class="entry-confirm">
      <p>仅本operation捕获指令：{{ outcome.execution.state }} · 待处理 {{ outcome.execution.pendingCommands }} · 有回执 {{ outcome.execution.appliedCommands }}；不是主体累计状态。</p>
      <p v-if="outcome.physical.state === 'UNKNOWN'">物理状态 UNKNOWN：尚未确认所有需关闭的exact owner已有关闭事实；FENCED／DB END／入队／HTTP200均不能当物理关闭。</p>
      <p v-else-if="outcome.physical.state === 'PHYSICAL_CLOSED'">物理状态 PHYSICAL_CLOSED：本operation所需exact owner均有已接受关闭事实；不授予新的准入。</p>
      <p v-else>物理状态 NOT_REQUIRED：本operation无需要物理关闭的指令，不是观察到关闭，也不从计数推导。</p>
    </div>
    <p v-if="message && !receipt" role="status">{{ message }}</p>
    <p v-if="busy" role="status">正在明确读取或提交离线绑定管理状态。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
