<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import {
  endBrowserSession,
  fetchBrowserSessions,
  fetchCurrentBrowserSessionRef,
} from '~/utils/browser-sessions'
import { protectedLocalTime } from '~/utils/protected-page'
import type {
  BrowserSession,
  BrowserSessionEndCommand,
  BrowserSessionEnded,
  BrowserSessions,
} from '~/utils/browser-sessions'
import { fetchProof } from '~/utils/csrf'
import type { BrowserCommandRecovery } from '~/composables/useBrowserCommandRecovery'

const { recovery } = defineProps<{ recovery: BrowserCommandRecovery<BrowserSessionEndCommand> }>()
const emit = defineEmits<{ recheckCurrent: [message: string]; invalidateSibling: [] }>()
const session = useSession()
const inventory = shallowRef<BrowserSessions | null>(null)
const selected = shallowRef<BrowserSession | null>(null)
const { pending, checking } = recovery
const unresolved = computed(() => pending.value?.command ?? null)
const receipt = shallowRef<BrowserSessionEnded | null>(null)
const confirmed = ref(false)
const retryConfirmed = ref(false)
const retryReady = ref(false)
const busy = ref(false)
const error = ref('')
const message = ref('')
let generation = 0

function blocked() {
  return busy.value || checking.value || session.state.value.status !== 'authenticated'
}

function clearInspection() {
  selected.value = null
  confirmed.value = false
  retryConfirmed.value = false
}

function resetSensitive() {
  inventory.value = null
  receipt.value = null
  retryReady.value = false
  clearInspection()
}

async function load(next = false) {
  if (blocked() || (next && !inventory.value?.nextCursor)) return
  const cursor = next ? inventory.value!.nextCursor : null
  const current = ++generation
  clearInspection()
  inventory.value = null
  retryReady.value = false
  busy.value = true
  error.value = ''
  try {
    const result = await fetchBrowserSessions(cursor)
    if (current !== generation) return
    if (pending.value && pending.value.sessionRef !== result.currentSession.sessionRef) recovery.clear()
    inventory.value = result
    retryReady.value = unresolved.value !== null
  } catch (failure) {
    if (current !== generation) return
    emit('invalidateSibling')
    if (failure instanceof ApiFailure && failure.status === 401) {
      recovery.clear()
      resetSensitive()
      emit('recheckCurrent', '当前认证已失效；正在权威重查此浏览器，不推断此前命令成败。')
    } else {
      if (failure instanceof ApiFailure && failure.status === 403) {
        recovery.clear()
        resetSensitive()
      }
      error.value =
        failure instanceof ApiFailure && failure.code === 'INVALID_REQUEST'
          ? '续页凭据无效、过期或上下文已变化。请明确重新读取第一页；不会自动续页。'
          : '本人浏览器登录清单暂不可确认，请检查当前权限与服务后明确重读；不可用不表示没有其他登录。'
    }
  } finally {
    if (current === generation) busy.value = false
  }
}

function choose(row: BrowserSession) {
  if (blocked() || unresolved.value) return
  clearInspection()
  selected.value = row
  receipt.value = null
  message.value = ''
  error.value = ''
}

async function end(retry = false) {
  if (blocked()) return
  let operation = unresolved.value
  if (retry) {
    if (!operation || !retryReady.value || !retryConfirmed.value) return
  } else {
    if (operation || !selected.value || !confirmed.value) return
    const { sessionRef, current, revision, createdAt } = selected.value
    operation = { checked: { sessionRef, current, revision, createdAt }, key: crypto.randomUUID() }
  }
  const expectedRef = retry ? pending.value?.sessionRef : inventory.value?.currentSession.sessionRef
  if (!expectedRef) return
  const current = ++generation
  busy.value = true
  error.value = ''
  message.value = ''
  resetSensitive()
  let dispatched = false
  try {
    // Fetch the login-bound CSRF proof before checking the caller reference; no await before dispatch.
    const proof = await fetchProof()
    if (current !== generation) return
    const sessionRef = await fetchCurrentBrowserSessionRef()
    if (current !== generation) return
    if (sessionRef !== expectedRef) {
      recovery.clear()
      error.value = '当前浏览器登录已变化。请明确重读清单；未发送结束命令。'
      return
    }
    if (!operation.checked.current && !recovery.remember(sessionRef, operation)) return
    dispatched = true
    const result = await endBrowserSession(operation, proof)
    if (current !== generation) return
    recovery.clear(operation)
    if (result.current) {
      resetSensitive()
      emit('recheckCurrent', '本次LASLOG登录结束回执已返回；正在权威重查当前浏览器，不代表SSO或远端令牌已全部撤销。')
    } else {
      receipt.value = result
      message.value = result.repeated
        ? '已取得原结束操作回执；不是当前清单，也未重新结束其他登录。请明确重读。'
        : '所选其他LASLOG登录已提交本地结束。此浏览器未被重置；请明确重读清单。远端令牌清理未断言完成。'
    }
  } catch (failure) {
    if (failure instanceof ApiFailure && (failure.status === 401 || failure.status === 403)) recovery.clear(operation)
    if (current !== generation) return
    emit('invalidateSibling')
    const knownRefusal =
      failure instanceof ApiFailure &&
      failure.kind === 'http' &&
      failure.status !== null &&
      failure.status < 500 &&
      failure.code !== null
    if (failure instanceof ApiFailure && failure.status === 401) {
      resetSensitive()
      emit('recheckCurrent', '当前认证无法继续；正在权威重查。401不能证明原结束命令成功或失败。')
    } else if (!dispatched) {
      recovery.clear(operation)
      error.value = '未能确认当前浏览器登录及安全凭据，未发送结束命令；请明确重读清单。'
    } else if (operation.checked.current && !knownRefusal) {
      resetSensitive()
      emit('recheckCurrent', '本次结束结果未确认，可能已提交。正在只读检查当前浏览器，不自动重试原命令。')
    } else if (
      knownRefusal &&
      (!retry ||
        failure.status === 403 ||
        failure.code === 'MANAGEMENT_VERSION_CONFLICT' ||
        failure.code === 'IDEMPOTENCY_CONFLICT')
    ) {
      recovery.clear(operation)
      error.value =
        failure.code === 'MANAGEMENT_VERSION_CONFLICT'
          ? '已检查版本发生变化（409），请重读清单并重新选择确认；未自动重试。'
          : failure.code === 'IDEMPOTENCY_CONFLICT'
            ? '原操作键冲突或回执已过期，请重读清单后再决定；未自动创建新命令。'
            : '结束请求已被拒绝，请检查当前权限与资源后重读；原检查已清除，未自动重试。'
    } else {
      const retained = await recovery.revalidate()
      if (current !== generation) return
      error.value = !retained
        ? '其他登录的结束结果未确认，可能已提交。无法确认仍是原浏览器登录，已清除原命令；不会自动重试。'
        : knownRefusal
          ? '本次重试被拒绝，原结束结果仍未知。请重新读取清单；不会自动重发原命令。'
          : '其他登录的结束结果未确认，可能已提交。请先明确读取清单，再确认是否用原引用、版本和操作键重试；已提交时只取原回执。'
    }
  } finally {
    if (current === generation) busy.value = false
  }
}

function discard() {
  if (blocked()) return
  recovery.clear()
  resetSensitive()
  message.value = '已清除内存中的原命令；这不会撤回可能已提交的结束操作。请明确重读。'
  error.value = ''
}

watch(
  session.state,
  () => {
    generation++
    resetSensitive()
    busy.value = false
    error.value = ''
    message.value = ''
  },
  { flush: 'sync' },
)
onBeforeUnmount(() => {
  generation++
  resetSensitive()
})
</script>

<template>
  <section class="entry-panel" aria-labelledby="browser-sessions-heading" :aria-busy="busy || checking">
    <h3 id="browser-sessions-heading">我的LASLOG浏览器登录</h3>
    <p>只列本人当前仍可用的本地登录，不列结束历史。记录可用不代表设备在线；不显示设备、IP或SSO会话。结束此处登录不结束SSO或已建立的Minecraft连接。</p>
    <p v-if="checking" role="status">正在只读确认是否仍是原浏览器登录。</p>
    <button class="button secondary" :disabled="busy || checking" @click="load()">读取本人浏览器登录</button>
    <template v-if="inventory">
      <p>本次读取时间：<time :datetime="inventory.observedAt">{{ protectedLocalTime(inventory.observedAt) }}</time> · UTC {{ inventory.observedAt }}</p>
      <article class="entry-confirm">
        <h4>此浏览器 · 当前登录 <span class="status-tag">{{ inventory.currentSession.persistent ? '持久登录' : '会话登录' }}</span>
        </h4>
        <p class="mono-value">{{ inventory.currentSession.sessionRef }}</p>
        <dl class="session-facts">
          <dt>保持方式</dt>
          <dd>{{ inventory.currentSession.persistent ? '已启用持久 Cookie（关闭浏览器保留，受服务端期限与重启规则约束）' : '仅当前浏览器会话' }}</dd>
          <dt>建立时间</dt>
          <dd>{{ protectedLocalTime(inventory.currentSession.createdAt) }}<small>UTC {{ inventory.currentSession.createdAt }}</small>
          </dd>
          <dt>空闲截止</dt>
          <dd>{{ protectedLocalTime(inventory.currentSession.idleExpiresAt) }}<small>UTC {{ inventory.currentSession.idleExpiresAt }}</small>
          </dd>
          <dt>绝对截止</dt>
          <dd>{{ protectedLocalTime(inventory.currentSession.absoluteExpiresAt) }}<small>UTC {{ inventory.currentSession.absoluteExpiresAt }}</small>
          </dd>
        </dl>
        <button
          class="button secondary"
          :disabled="busy || !!unresolved"
          @click="choose(inventory.currentSession)"
        >选择结束此浏览器登录</button>
      </article>
      <h4>其他本地登录 · 本页 {{ inventory.items.length }} 条</h4>
      <p v-if="!inventory.items.length">本页没有其他可读的可用登录；这不是设备在线统计。</p>
      <article v-for="row in inventory.items" :key="row.sessionRef" class="entry-confirm">
        <p class="mono-value">其他登录 {{ row.sessionRef }} <span class="status-tag">{{ row.persistent ? '持久登录' : '会话登录' }}</span>
        </p>
        <dl class="session-facts">
          <dt>保持方式</dt>
          <dd>{{ row.persistent ? '持久 Cookie' : '会话 Cookie' }}</dd>
          <dt>建立时间</dt>
          <dd>{{ protectedLocalTime(row.createdAt) }}<small>UTC {{ row.createdAt }}</small>
          </dd>
          <dt>空闲截止</dt>
          <dd>{{ protectedLocalTime(row.idleExpiresAt) }}<small>UTC {{ row.idleExpiresAt }}</small>
          </dd>
          <dt>绝对截止</dt>
          <dd>{{ protectedLocalTime(row.absoluteExpiresAt) }}<small>UTC {{ row.absoluteExpiresAt }}</small>
          </dd>
        </dl>
        <button
          class="button secondary"
          :disabled="busy || !!unresolved"
          @click="choose(row)"
        >选择结束其他登录 {{ row.sessionRef }}</button>
      </article>
      <button
        v-if="inventory.nextCursor"
        class="button secondary"
        :disabled="busy"
        @click="load(true)"
      >读取下一页其他登录</button>
      <p v-else>其他登录已到本次查询末页；无全量计数，不代表设备离线。</p>
    </template>
    <form v-if="selected" class="entry-confirm" @submit.prevent="end()">
      <p class="mono-value">已检查管理引用 {{ selected.sessionRef }} · 管理版本 {{ selected.revision }}</p>
      <p v-if="selected.current" class="notice warning">将结束此浏览器的LASLOG登录，需要重新登录；不会结束SSO会话或已建立Minecraft连接。</p>
      <p v-else>只结束所选的一条其他LASLOG登录，不结束本浏览器，不更改SSO或Minecraft连接。</p>
      <label class="checkbox-label">
        <input v-model="confirmed" type="checkbox" :disabled="busy" />确认仅结束这条已检查的LASLOG本地登录，不要求额外密码或填写理由。</label>
      <button class="button secondary" :disabled="busy || !confirmed">明确结束所选本地登录</button>
    </form>
    <div v-if="unresolved && !busy" class="entry-confirm">
      <p class="mono-value">保留的原其他登录命令 {{ unresolved.checked.sessionRef }} · 原版本 {{ unresolved.checked.revision }}</p>
      <p>结果未确认，可能已提交。必须先只读清单。同一原命令若已提交只返回原回执；若未提交仍可首次执行，不替换已提交结果。</p>
      <label class="checkbox-label">
        <input v-model="retryConfirmed" type="checkbox" :disabled="!retryReady" />确认用相同原引用、版本与操作键重试其他登录结束。</label>
      <button
        class="button secondary"
        :disabled="!retryReady || !retryConfirmed"
        @click="end(true)"
      >明确重试原其他登录结束</button>
      <button class="button secondary" @click="discard">放弃原结束命令（不撤回操作）</button>
    </div>
    <p v-if="busy" role="status">正在读取或提交本地登录状态，请勿重复操作。</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <div v-if="message" class="notice" role="status">
      <p>{{ message }}</p>
      <p v-if="receipt">本地结束回执：{{ receipt.sessionRef }} · 原结果版本 {{ receipt.revision }} · {{ protectedLocalTime(receipt.endedAt) }}（UTC {{ receipt.endedAt }}）；远端令牌清理 NOT_ASSERTED。</p>
    </div>
  </section>
</template>

<style scoped>
.session-facts {
  display: grid;
  gap: 6px;
  margin: 0;
}
.session-facts dt { font-weight: 650; }

.session-facts dd {
  margin: 0 0 8px;
  overflow-wrap: anywhere;
}
.session-facts small { display: block; }
</style>
