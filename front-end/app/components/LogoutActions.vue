<script setup lang="ts">
import { fetchProof, submitLogout } from '~/utils/csrf'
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
    // Discard earlier session-check results; no optimistic logout success.
    session.reset()
    submitLogout(scope, proof)
  }
  catch {
    error.value = '退出请求尚未发送。请重新检查会话后再试。'
    busy.value = false
  }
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
