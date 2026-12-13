<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchNotificationPreference, updateNotificationPreference } from '~/utils/notification-preferences'
import type { NotificationPreference } from '~/utils/notification-preferences'

const checked = shallowRef<NotificationPreference | null>(null)
const enabled = ref(false)
const confirmed = ref(false)
const busy = ref(false)
const error = ref('')
const message = ref('')
const session = useSession()
let live = true

function apply(value: NotificationPreference) {
  if (!live) return
  checked.value = value
  enabled.value = value.whitelistRemindersEnabled
  confirmed.value = false
}

function failed(value: unknown) {
  if (!live) return
  checked.value = null
  confirmed.value = false
  message.value = ''
  error.value =
    value instanceof ApiFailure && ['VERSION_CONFLICT', 'PRECONDITION_FAILED'].includes(value.code ?? '')
      ? '提醒偏好已变化，本次未保存。请明确重新读取后确认，不会自动重试。'
      : '提醒偏好尚未确认。请检查当前会话与服务后明确重新读取，不会自动重试。'
}

async function load() {
  if (busy.value) return
  busy.value = true
  checked.value = null
  confirmed.value = false
  error.value = ''
  message.value = ''
  try {
    apply(await fetchNotificationPreference())
  } catch (value) {
    failed(value)
  } finally {
    busy.value = false
  }
}

async function save() {
  if (busy.value || !live || !checked.value || !confirmed.value) return
  const original = checked.value
  busy.value = true
  error.value = ''
  message.value = ''
  try {
    const result = await updateNotificationPreference(enabled.value, original)
    if (!live) return
    apply(result)
    message.value =
      result.revision === original.revision
        ? '偏好未变化，已确认当前版本。'
        : '全局普通提醒偏好已保存；安全和生命周期通知仍照常。'
  } catch (value) {
    failed(value)
  } finally {
    busy.value = false
    confirmed.value = false
  }
}

watch(
  enabled,
  () => {
    confirmed.value = false
    message.value = ''
  },
  { flush: 'sync' },
)
watch(
  () => session.state.value.status,
  value => {
    if (value !== 'authenticated') {
      live = false
      checked.value = null
      enabled.value = false
      confirmed.value = false
    }
  },
)
onBeforeUnmount(() => {
  live = false
  checked.value = null
  confirmed.value = false
})
</script>

<template>
  <section class="entry-confirm" aria-labelledby="notification-preferences-heading" :aria-busy="busy">
    <h4 id="notification-preferences-heading">白名单普通到期提醒</h4>
    <p>全局开关覆盖所有服务器，仅控制按有效资格汇总的 30／7／1 天站内提醒。更长期或无限期来源不会为短来源重复提醒；错过阶段只补当前最近一档，已到期不补提前提醒。</p>
    <p>安全、封禁和生命周期通知不可静音；关闭不会延长权益，开启也不是游戏许可。已投递提示保留原截止时间，请另行检查当前资格。</p>
    <button class="button secondary" :disabled="busy" @click="load">明确读取提醒偏好</button>
    <p v-if="!checked && !busy">偏好版本尚未确认，不能保存。</p>
    <p v-if="checked">已保存：{{ checked.whitelistRemindersEnabled ? '开启' : '静音' }} · 已检查版本 {{ checked.revision }}</p>
    <label class="checkbox-label">
      <input v-model="enabled" type="checkbox" :disabled="busy || !checked" />开启全局白名单普通到期提醒</label>
    <label class="checkbox-label">
      <input v-model="confirmed" type="checkbox" :disabled="busy || !checked" />确认保存此全局普通提醒开关，安全和生命周期通知不受影响。</label>
    <button class="button primary" :disabled="busy || !checked || !confirmed" @click="save">明确保存提醒偏好</button>
    <p v-if="busy" role="status">正在读取或保存提醒偏好，请等待。</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="message" role="status">{{ message }}</p>
  </section>
</template>

<style scoped>
h4 { margin-top: 0; }
</style>
