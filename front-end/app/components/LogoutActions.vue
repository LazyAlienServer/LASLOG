<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { clearContentDraftsForLogout, countContentDraftsForLogout, notifyContentLogout } from '~/utils/content-draft-store'
import { fetchLogoutProof, submitLogout } from '~/utils/csrf'
import type { FormProof } from '~/utils/csrf'
import { fetchLogoutEntry } from '~/utils/entry'
import { fetchSessionSnapshot } from '~/utils/session'
import type { SessionState } from '~/utils/session'
import { clearWorkReadingPositions } from '~/utils/work-reading-position'

type Scope = 'current' | 'global'
type Attempt = {
  scope: Scope
  state: Extract<SessionState, { status: 'authenticated' }>
  loginContext: string
  controller: AbortController
  draftsCleared: boolean
}
class LogoutLoginChanged extends Error {}

const session = useSession()
const busy = ref(false)
const confirmGlobal = ref(false)
const fallback = ref(false)
const error = ref('')
const submitted = ref(false)
const notSent = '退出请求尚未发送。请重新检查会话后再试。'
const blocked = computed(() => busy.value || submitted.value || session.resuming.value || session.state.value.status !== 'authenticated')
let attempt: Attempt | null = null

function cancel() {
  attempt?.controller.abort()
  attempt = null
  confirmGlobal.value = false
  fallback.value = false
  busy.value = false
}

watch([session.state, session.resuming, session.resumeRevision], cancel, { flush: 'sync' })
onBeforeUnmount(cancel)

function assertActive(original: Attempt) {
  if (attempt !== original || session.state.value !== original.state || session.resuming.value) throw new LogoutLoginChanged()
}

async function confirmLogin(original: Attempt) {
  assertActive(original)
  const current = await fetchSessionSnapshot(original.controller.signal)
  assertActive(original)
  if (current.status !== 'authenticated' || current.user.sub !== original.state.user.sub
    || current.loginContext !== original.loginContext) throw new LogoutLoginChanged()
}

async function boundProof(original: Attempt) {
  const reply = await fetchLogoutProof(original.loginContext, original.controller.signal)
  assertActive(original)
  if (reply.loginContext !== original.loginContext) throw new LogoutLoginChanged()
  return reply.proof
}

async function verifyLogout(original: Attempt) {
  const proof = await boundProof(original)
  await confirmLogin(original)
  return proof
}

async function offerFallback(original: Attempt) {
  await verifyLogout(original)
  fallback.value = true
}

function submit(original: Attempt, proof: FormProof) {
  assertActive(original)
  submitLogout(original.scope, proof)
  submitted.value = true
  // Discard earlier session-check results; arrival at the destination is not proof of logout.
  session.reset()
}

function reportFailure(original: Attempt) {
  if (attempt !== original) return
  cancel()
  error.value = original.draftsCleared ? `已清理此账号在此浏览器的本地草稿。${notSent}` : notSent
}

async function prepareLogout(original: Attempt) {
  const signal = original.controller.signal
  let entry
  try { entry = await fetchLogoutEntry(signal) }
  catch (failure) {
    if (failure instanceof ApiFailure && (failure.status === 401
      || ['AUTHENTICATION_REQUIRED', 'SESSION_EXPIRED', 'SSO_ACCESS_DENIED', 'CSRF_INVALID'].includes(failure.code ?? ''))) throw failure
    await offerFallback(original)
    return
  }
  assertActive(original)
  if (entry.loginContext === null) {
    await offerFallback(original)
    return
  }
  if (entry.loginContext !== original.loginContext) throw new LogoutLoginChanged()
  const { principal } = entry
  if (!principal) {
    submit(original, await verifyLogout(original))
    return
  }

  let count
  try { count = await countContentDraftsForLogout(principal) }
  catch { await offerFallback(original); return }
  assertActive(original)
  const warning = count ? `此设备有 ${count} 份未同步的本地草稿。` : ''
  if (!window.confirm(`${warning}退出将清除此账号在当前浏览器的本地草稿和作品阅读位置（包括其他标签页未同步的修改），不会删除云端内容。确定退出？`)) return
  let proof
  let verified = false
  try {
    proof = await clearContentDraftsForLogout(principal, signal, async () => {
      const bound = await verifyLogout(original)
      verified = true
      return bound
    })
  } catch (failure) {
    assertActive(original)
    if (failure instanceof ApiFailure || failure instanceof LogoutLoginChanged) throw failure
    if (verified) fallback.value = true
    else await offerFallback(original)
    return
  }
  original.draftsCleared = true
  assertActive(original)
  notifyContentLogout(principal)
  // Draft deletion committed asynchronously. Recheck before touching reading positions or posting.
  await confirmLogin(original)
  try { clearWorkReadingPositions(principal) }
  catch { fallback.value = true; return }
  submit(original, proof)
}

async function logout(scope: Scope) {
  const state = session.state.value
  if (blocked.value || attempt || state.status !== 'authenticated') return
  error.value = ''
  if (!state.loginContext) {
    error.value = notSent
    return
  }
  const original = { scope, state, loginContext: state.loginContext, controller: new AbortController(), draftsCleared: false }
  attempt = original
  busy.value = true
  try { await prepareLogout(original) }
  catch { reportFailure(original) }
  finally {
    if (attempt === original) {
      if (!fallback.value) attempt = null
      busy.value = false
    }
  }
}

async function leaveWithoutCleanup() {
  if (!attempt || blocked.value || !fallback.value) return
  const original = attempt
  busy.value = true
  try { submit(original, await verifyLogout(original)) }
  catch { reportFailure(original) }
}
</script>

<template>
  <div class="logout-actions">
    <template v-if="!fallback">
      <div class="actions">
        <button class="button secondary" :disabled="blocked" @click="logout('current')">{{ busy ? '正在准备退出…' : '退出此浏览器' }}</button>
        <button v-if="!confirmGlobal" class="button secondary" :disabled="blocked" @click="confirmGlobal = true">退出 SSO 会话</button>
      </div>
      <div v-if="confirmGlobal" class="logout-confirm">
        <p>将跳转至 SSO 结束当前 SSO 会话；相关站点会按退出协议处理。不代表退出所有 Minecraft 游戏连接。</p>
        <div class="actions">
          <button class="button secondary" :disabled="blocked" @click="logout('global')">确认并前往 SSO</button>
          <button class="button secondary" :disabled="blocked" @click="cancel()">取消</button>
        </div>
      </div>
    </template>
    <div v-else class="logout-confirm">
      <p class="notice warning" role="alert">无法确认本地草稿和阅读位置已全部清理。继续退出不会再尝试清理，数据可能留在此浏览器。使用公用设备时，建议取消并检查存储权限，或在确认无需保留本站数据后，离开前通过浏览器设置清除本站数据。</p>
      <div class="actions">
        <button class="button secondary" :disabled="blocked" @click="cancel()">取消</button>
        <button class="button secondary" :disabled="blocked" @click="leaveWithoutCleanup()">{{ busy ? '正在准备退出…' : confirmGlobal ? '仍然退出 SSO 会话' : '仍然退出此浏览器' }}</button>
      </div>
    </div>
    <p v-if="error" class="caption" role="alert">{{ error }}</p>
  </div>
</template>
