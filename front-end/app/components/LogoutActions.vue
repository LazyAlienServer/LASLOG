<script setup lang="ts">
import { activeContentDrafts, clearContentDraftsForLogout } from '~/utils/content-draft-store'
import { fetchProof, submitLogout } from '~/utils/csrf'
import { fetchEntry } from '~/utils/entry'
import { clearWorkReadingPositions } from '~/utils/work-reading-position'
const busy = ref(false)
const confirmGlobal = ref(false)
const error = ref('')
const session = useSession()
async function logout(scope: 'current' | 'global') {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    const proof = await fetchProof()
    const entry = await fetchEntry()
    if (entry.principalId) {
      try {
        const drafts = await activeContentDrafts(entry.principalId)
        const warning = drafts.length ? `此设备有 ${drafts.length} 份未同步的本地草稿。` : ''
        if (!window.confirm(`${warning}退出将清除此账号在当前浏览器的本地草稿和作品阅读位置（包括其他标签页未同步的修改），不会删除云端内容。确定退出？`)) return
        await clearContentDraftsForLogout(entry.principalId)
        clearWorkReadingPositions(entry.principalId)
      } catch {
        error.value = '无法确认本地草稿已清理，退出请求未发送。请检查浏览器对此网站的存储权限后重试。'
        return
      }
    }
    // Discard earlier session-check results; no optimistic logout success.
    session.reset()
    submitLogout(scope, proof)
  }
  catch { error.value = '退出请求尚未发送。请重新检查会话后再试。' }
  finally { busy.value = false }
}
</script>

<template>
  <div class="logout-actions">
    <div class="actions">
      <button class="button secondary" :disabled="busy" @click="logout('current')">{{ busy ? '正在准备退出…' : '退出此浏览器' }}</button>
      <button v-if="!confirmGlobal" class="button secondary" :disabled="busy" @click="confirmGlobal = true">退出 SSO 会话</button>
    </div>
    <div v-if="confirmGlobal" class="logout-confirm">
      <p>将跳转至 SSO 结束当前 SSO 会话；相关站点会按退出协议处理。不代表退出所有 Minecraft 游戏连接。</p>
      <div class="actions">
        <button class="button secondary" :disabled="busy" @click="logout('global')">确认并前往 SSO</button>
        <button class="button secondary" :disabled="busy" @click="confirmGlobal = false">取消</button>
      </div>
    </div>
    <p v-if="error" class="caption" role="alert">{{ error }}</p>
  </div>
</template>
