<script setup lang="ts">
import type { InvitationIssue } from '~/utils/entry'
import { protectedLocalTime } from '~/utils/protected-page'

const props = defineProps<{ issue: InvitationIssue }>()
const emit = defineEmits<{ dismiss: [] }>()
const revealed = ref(false)
const message = ref('')
const error = ref('')
const copying = ref(false)
const fieldId = useId()
let generation = 0

watch(() => props.issue, () => { generation++; revealed.value = false; copying.value = false; message.value = ''; error.value = '' }, { flush: 'sync' })
onBeforeUnmount(() => { generation++ })

async function copy(withInstructions: boolean) {
  if (!props.issue.token || copying.value) return
  const current = generation
  const result = props.issue
  const text = withInstructions
    ? `邀请你加入 LAS 社区！\n请使用 SSO 登录 LAS LOG，进入邀请兑换页面填写邀请码。\n入站地址：${new URL('/onboarding', location.origin).href}\n邀请码：${result.token}\n有效期至：${protectedLocalTime(result.expiresAt)}`
    : result.token
  if (!text) return
  copying.value = true
  message.value = ''
  error.value = ''
  try {
    await navigator.clipboard.writeText(text)
    if (current === generation) message.value = withInstructions ? '已复制邀请文案。' : '已复制邀请码。'
  } catch {
    if (current === generation) error.value = '无法写入剪贴板。可以显示邀请码后手动复制。'
  } finally {
    if (current === generation) copying.value = false
  }
}
</script>

<template>
  <section class="entry-confirm" aria-label="邀请签发结果">
    <h4>邀请签发结果</h4>
    <p>邀请引用：<span class="mono-value">{{ issue.invitationId }}</span></p>
    <p>兑换截止：<time :datetime="issue.expiresAt">{{ protectedLocalTime(issue.expiresAt) }}</time></p>
    <p class="caption">UTC {{ issue.expiresAt }}</p>
    <template v-if="issue.token">
      <p>凭据仅本次交付。请通过可信渠道发送；历史记录不会显示邀请码。</p>
      <div class="button-row">
        <button type="button" class="button secondary" :aria-expanded="revealed" :aria-controls="fieldId" @click="revealed = !revealed">{{ revealed ? '隐藏邀请码' : '显示邀请码' }}</button>
        <button type="button" class="button secondary" :disabled="copying" @click="copy(false)">复制邀请码</button>
        <button type="button" class="button secondary" :disabled="copying" @click="copy(true)">复制邀请文案</button>
      </div>
      <div :id="fieldId">
        <template v-if="revealed">
          <label :for="`${fieldId}-code`">一次性交付邀请码</label>
          <textarea :id="`${fieldId}-code`" :value="issue.token" readonly rows="3" autocomplete="off" spellcheck="false" />
        </template>
        <p v-else>邀请码已隐藏</p>
      </div>
    </template>
    <p v-else>原请求已签发；重复响应不再交付邀请码。请在历史记录中核实。</p>
    <p v-if="message" role="status">{{ message }}</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <button type="button" class="button secondary" :disabled="copying" @click="emit('dismiss')">关闭签发结果</button>
  </section>
</template>

<style scoped>
.button-row {
  display: flex;
  flex-wrap: wrap;
  gap: .75rem;
}
.button-row .button { min-height: 44px; }
</style>
