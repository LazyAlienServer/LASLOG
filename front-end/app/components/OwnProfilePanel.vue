<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchOwnProfile, normalizeProfileText, updateOwnProfile } from '~/utils/profile'
import type { OwnProfile } from '~/utils/profile'
const checked = shallowRef<OwnProfile | null>(null)
const displayName = ref('')
const bio = ref('')
const confirmed = ref(false)
const busy = ref(false)
const error = ref('')
const message = ref('')
const session = useSession()
let live = true
const nameCount = computed(() => [...displayName.value].length)
const bioCount = computed(() => [...bio.value].length)
const invalidText = computed(() => { try { normalizeProfileText(displayName.value, 64, false); normalizeProfileText(bio.value, 500, true); return false } catch { return true } })
function apply(profile: OwnProfile) { if (!live) return; checked.value = profile; displayName.value = profile.displayName ?? ''; bio.value = profile.bio ?? ''; confirmed.value = false }
function failure(value: unknown) {
  if (!live) return
  checked.value = null; confirmed.value = false
  const code = value instanceof ApiFailure ? value.code : null
  if (code === 'SSO_ACCESS_DENIED' || code === 'SESSION_EXPIRED' || code === 'PLATFORM_ACCESS_SUSPENDED' || code === 'ACCESS_DENIED') { displayName.value = ''; bio.value = '' }
  error.value = code === 'VERSION_CONFLICT' ? '资料或平台关系已变化，草稿尚未保存。请明确重新读取最新资料，再检查并提交；不会自动重试。'
    : code === 'VALIDATION_FAILED' ? '显示名或简介不符合长度或文本规则，请修改后重新读取当前版本并提交。'
      : '本人资料暂时无法确认。请检查当前会话、入站状态与服务后重新读取。'
}
async function load() {
  if (busy.value) return
  busy.value = true; error.value = ''; message.value = ''; confirmed.value = false; checked.value = null
  try { apply(await fetchOwnProfile()) }
  catch (value) { failure(value) }
  finally { busy.value = false }
}
async function save() {
  if (busy.value || !checked.value || !confirmed.value || invalidText.value) return
  const current = checked.value
  busy.value = true; error.value = ''; message.value = ''
  try {
    const result = await updateOwnProfile(displayName.value, bio.value, current)
    if (!live) return
    apply(result)
    message.value = result.revision === current.revision ? '资料未发生变化，已确认当前版本。' : '本人资料已保存，SSO 登录身份与平台权限未改变。'
  }
  catch (value) { failure(value) }
  finally { busy.value = false; confirmed.value = false }
}
watch([displayName, bio], () => { confirmed.value = false; message.value = '' }, { flush: 'sync' })
watch(() => session.state.value.status, (value) => { if (value !== 'authenticated') { live = false; checked.value = null; displayName.value = ''; bio.value = '' } })
onBeforeUnmount(() => { live = false; checked.value = null; displayName.value = ''; bio.value = '' })
</script>

<template>
  <section class="entry-panel" aria-labelledby="own-profile-heading" :aria-busy="busy">
    <h3 id="own-profile-heading">我的 LAS LOG 资料</h3>
    <p>显示名与简介只属于 LAS LOG 本人资料，不修改 SSO 登录名、主体或权限。均为可选纯文本，可清空。</p>
    <p class="caption">重新读取会用当前服务器资料替换未保存草稿。草稿只保留在此页面内，离开后清除。</p>
    <button class="button secondary" :disabled="busy" @click="load">明确读取本人资料</button>
    <p v-if="!checked && !busy">资料版本尚未确认，不能保存。</p>
    <div class="entry-confirm profile-editor">
      <p v-if="checked">本人资料引用：{{ checked.principalId }} · 已检查版本 {{ checked.revision }}</p>
      <label for="profile-display-name">LAS LOG 显示名（可选）</label>
      <input id="profile-display-name" v-model="displayName" autocomplete="off" :disabled="busy" aria-describedby="profile-name-count" />
      <p id="profile-name-count">{{ nameCount }} / 64 字符</p>
      <label for="profile-bio">本人简介（可选纯文本）</label>
      <textarea id="profile-bio" v-model="bio" rows="4" :disabled="busy" aria-describedby="profile-bio-count" />
      <p id="profile-bio-count">{{ bioCount }} / 500 字符 · 允许换行，不能输入其他控制字符。</p>
      <p v-if="invalidText" role="alert">请将文本改为规定长度与格式，字符按 Unicode 码点计数。</p>
      <label class="checkbox-label"><input v-model="confirmed" type="checkbox" :disabled="busy || !checked || invalidText" />确认保存本人的显示名与简介，空字段将清除。</label>
      <button class="button primary" :disabled="busy || !checked || !confirmed || invalidText" @click="save">明确保存本人资料</button>
    </div>
    <div v-if="checked" class="entry-confirm">
      <p>已保存显示名：{{ checked.displayName ?? '未设置' }}</p>
      <p class="profile-bio-text">已保存简介：{{ checked.bio ?? '未设置' }}</p>
      <p v-if="checked.updatedAt">最近资料修改：{{ checked.updatedAt }}</p>
    </div>
    <p v-if="busy" role="status">正在读取或保存，请等待。</p>
    <p v-if="error" role="alert" class="caption">{{ error }}</p><p v-if="message" role="status" class="caption">{{ message }}</p>
  </section>
</template>

<style scoped>
.profile-editor input {
  width: 100%;
  min-height: 44px;
  padding: 10px 12px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: var(--color-surface);
  color: var(--color-foreground);
  font: inherit;
}

.profile-editor input:focus-visible {
  outline: 3px solid var(--color-focus);
  outline-offset: 3px;
}

.profile-bio-text {
  white-space: pre-wrap;
}
</style>
