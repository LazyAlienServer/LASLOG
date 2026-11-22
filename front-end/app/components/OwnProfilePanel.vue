<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { avatarSelectionError, clearOwnAvatar, fetchOwnProfile, normalizeProfileText, qqPattern, replaceOwnAvatar, updateOwnContact, updateOwnProfile } from '~/utils/profile'
import type { OwnProfile } from '~/utils/profile'
const checked = shallowRef<OwnProfile | null>(null)
const displayName = ref('')
const bio = ref('')
const confirmed = ref(false)
const textDirty = ref(false)
const qq = ref('')
const qqDirty = ref(false)
const contactConfirmed = ref(false)
const selected = shallowRef<File | null>(null)
const preview = ref('')
const avatarConfirmed = ref(false)
const avatarError = ref('')
const fileInput = useTemplateRef<HTMLInputElement>('avatar-input')
const busy = ref(false)
const error = ref('')
const message = ref('')
const session = useSession()
let live = true
const nameCount = computed(() => [...displayName.value].length)
const bioCount = computed(() => [...bio.value].length)
const invalidText = computed(() => { try { normalizeProfileText(displayName.value, 64, false); normalizeProfileText(bio.value, 500, true); return false } catch { return true } })
const invalidQq = computed(() => qq.value ? !qqPattern.test(qq.value) : checked.value?.qqRequired === true)
type Edit = 'text' | 'contact' | 'image' | 'clear'

function discardImage() {
  if (preview.value) URL.revokeObjectURL(preview.value)
  preview.value = ''
  selected.value = null
  avatarConfirmed.value = false
  avatarError.value = ''
  if (fileInput.value) fileInput.value.value = ''
}

function selectImage(event: Event) {
  const file = (event.target as HTMLInputElement).files?.[0]
  discardImage()
  if (!file) return
  avatarError.value = avatarSelectionError(file)
  if (avatarError.value) return
  selected.value = file
  preview.value = URL.createObjectURL(file)
}

function previewFailed() {
  discardImage()
  avatarError.value = '无法预览所选图片。请另选一张完整的静态 JPEG 或 PNG 图片。'
}

function unconfirm() {
  confirmed.value = false
  contactConfirmed.value = false
  avatarConfirmed.value = false
}

function apply(profile: OwnProfile, edit?: Edit) {
  checked.value = profile
  if (!textDirty.value || edit === 'text') {
    displayName.value = profile.displayName ?? ''
    bio.value = profile.bio ?? ''
    textDirty.value = false
  }
  if (!qqDirty.value || edit === 'contact') {
    qq.value = profile.qq ?? ''
    qqDirty.value = false
  }
  if (edit === 'image' || edit === 'clear') discardImage()
}

function clear() {
  checked.value = null
  displayName.value = ''
  bio.value = ''
  qq.value = ''
  textDirty.value = false
  qqDirty.value = false
  discardImage()
  unconfirm()
}

function accessLost() {
  clear()
  error.value = '当前无法访问本人资料。请重新检查会话与入站状态。'
}

function failure(value: unknown, edit?: Edit) {
  if (!live) return
  const { code, status } = value instanceof ApiFailure ? value : { code: null, status: null }
  if (status === 401 || status === 403) clear()
  else if (!['FILE_LIMIT_EXCEEDED', 'IMAGE_NOT_DISPLAYABLE', 'FILE_CONTENT_INVALID', 'FILE_TRANSFER_BUSY', 'VALIDATION_FAILED'].includes(code ?? '')) {
    checked.value = null
    if (!qqDirty.value) qq.value = ''
  }
  error.value = code === 'VERSION_CONFLICT' ? '资料或平台关系已变化，草稿尚未保存。请重新读取最新资料，再检查并提交；不会自动重试。'
    : code === 'FILE_LIMIT_EXCEEDED' ? '图片超过上传限制，请选择不超过 2 MiB 的图片。'
      : code === 'IMAGE_NOT_DISPLAYABLE' || code === 'FILE_CONTENT_INVALID' ? '服务无法使用这张图片。请选择完整的静态 JPEG 或 PNG，图片边长不超过 2048 像素。'
        : code === 'FILE_TRANSFER_BUSY' ? '头像服务当前繁忙。请稍后重新确认并提交。'
          : code === 'VALIDATION_FAILED' ? (edit === 'contact' ? 'QQ 必须为 5–12 位数字，首位不能为 0；成员不能清空已填写的号码。' : '资料不符合格式要求，请修改后再提交。')
            : '本人资料暂时无法确认。请检查当前会话、入站状态与服务后重新读取。'
}

async function load() {
  if (!live || busy.value) return
  busy.value = true; error.value = ''; message.value = ''; checked.value = null; unconfirm()
  if (!qqDirty.value) qq.value = ''
  try { const result = await fetchOwnProfile(); if (live) apply(result) }
  catch (value) { failure(value) }
  finally { busy.value = false }
}

async function save(edit: Edit) {
  const current = checked.value
  const file = selected.value
  if (!live || busy.value || !current) return
  if (edit === 'text' && (!confirmed.value || invalidText.value)) return
  if (edit === 'contact' && (!contactConfirmed.value || invalidQq.value)) return
  if (edit === 'image' && (!avatarConfirmed.value || !file)) return
  if (edit === 'clear' && (!avatarConfirmed.value || !current.hasAvatar || file)) return
  busy.value = true; error.value = ''; message.value = ''
  try {
    const result = edit === 'text' ? await updateOwnProfile(displayName.value, bio.value, current)
      : edit === 'contact' ? await updateOwnContact(qq.value || null, current)
        : edit === 'image' && file ? await replaceOwnAvatar(file, current) : await clearOwnAvatar(current)
    if (!live) return
    apply(result, edit)
    message.value = result.revision === current.revision ? '资料未发生变化，已确认当前版本。'
      : edit === 'text' ? '本人资料已保存，SSO 登录身份与平台权限未改变。'
        : edit === 'contact' ? '私人联系方式已保存。'
          : edit === 'image' ? '头像已保存。' : '头像已移除。'
  }
  catch (value) { failure(value, edit) }
  finally { busy.value = false; unconfirm() }
}

function end() { live = false; clear() }
watch(() => session.state.value.status === 'authenticated' ? session.state.value.user.sub : null, end, { flush: 'sync' })
onBeforeUnmount(end)
</script>

<template>
  <section class="entry-panel" aria-labelledby="own-profile-heading" :aria-busy="busy">
    <h3 id="own-profile-heading">我的 LAS LOG 资料</h3>
    <p>显示名与简介为可选纯文本，默认对已入站成员可见。已入站访客只可看他人头像，未入站或匿名用户不可读。</p>
    <p class="caption">重新读取将核对当前版本，不会覆盖此页面的未保存草稿；请对照已保存值后再确认。离开页面即清除草稿。</p>
    <button class="button secondary" :disabled="busy" @click="load">明确读取本人资料</button>
    <p v-if="!checked && !busy">资料版本尚未确认，不能保存。</p>
    <div class="entry-confirm profile-editor">
      <p v-if="checked">本人资料引用：{{ checked.principalId }} · 已检查版本 {{ checked.revision }}</p>
      <label for="profile-display-name">LAS LOG 显示名（可选）</label>
      <input id="profile-display-name" v-model="displayName" autocomplete="off" :disabled="busy" aria-describedby="profile-name-count" @input="textDirty = true; confirmed = false; message = ''" />
      <p id="profile-name-count">{{ nameCount }} / 64 字符</p>
      <label for="profile-bio">本人简介（可选纯文本）</label>
      <textarea id="profile-bio" v-model="bio" rows="4" :disabled="busy" aria-describedby="profile-bio-count" @input="textDirty = true; confirmed = false; message = ''" />
      <p id="profile-bio-count">{{ bioCount }} / 500 字符 · 允许换行，不能输入其他控制字符。</p>
      <p v-if="invalidText" role="alert">请将文本改为规定长度与格式，字符按 Unicode 码点计数。</p>
      <label class="checkbox-label"><input v-model="confirmed" type="checkbox" :disabled="busy || !checked || invalidText" />确认保存本人的显示名与简介，空字段将清除。</label>
      <button class="button primary" :disabled="busy || !checked || !confirmed || invalidText" @click="save('text')">明确保存本人资料</button>
    </div>
    <div v-if="checked" class="entry-confirm">
      <p>已保存显示名：{{ checked.displayName ?? '未设置' }}</p>
      <p class="profile-bio-text">已保存简介：{{ checked.bio ?? '未设置' }}</p>
      <p v-if="checked.updatedAt">最近资料修改：{{ checked.updatedAt }}</p>
      <NuxtLink class="text-link" :to="`/profiles/${checked.principalId}`">打开可分享的资料页（仍需登录和入站）</NuxtLink>
    </div>
    <div v-if="checked || selected" class="entry-confirm profile-editor">
      <h4>头像（可选）</h4>
      <p id="profile-avatar-help" class="caption">已入站成员和访客可见。选择静态 JPEG 或 PNG，最大 2 MiB、每边最多 2048 像素；保存时居中裁切为方形。</p>
      <ProfileAvatar :saved="checked?.hasAvatar ?? false" :version="checked?.revision" :preview="preview" @preview-error="previewFailed" @access-lost="accessLost" />
      <label for="profile-avatar-file">选择头像图片</label>
      <input id="profile-avatar-file" ref="avatar-input" type="file" accept="image/jpeg,image/png" :disabled="busy" aria-describedby="profile-avatar-help" @change="selectImage" />
      <p v-if="avatarError" role="alert">{{ avatarError }}</p>
      <button v-if="selected" class="button secondary" :disabled="busy" @click="discardImage">取消所选图片</button>
      <template v-if="selected || checked?.hasAvatar">
        <label class="checkbox-label"><input v-model="avatarConfirmed" type="checkbox" :disabled="busy || !checked" />{{ selected ? '确认用所选图片设置头像。' : '确认移除已保存的头像。' }}</label>
        <button v-if="selected" class="button primary" :disabled="busy || !checked || !avatarConfirmed" @click="save('image')">上传头像</button>
        <button v-else class="button secondary" :disabled="busy || !avatarConfirmed" @click="save('clear')">移除头像</button>
      </template>
    </div>
    <div v-if="checked || qqDirty" class="entry-confirm profile-editor">
      <h4>私人联系方式</h4>
      <p id="profile-qq-help" class="caption">QQ 仅本人及授权联络员可查看，仅用于成员联络，不验证号码归属。输入 5–12 位数字，首位不能为 0。</p>
      <p v-if="checked?.qqRequired && checked.qq === null">请补填 QQ；既有成员无需重新兑换邀请，仍可编辑展示资料。</p>
      <p v-else-if="checked && !checked.qqRequired">访客可以留空或清除 QQ。</p>
      <p v-if="checked">已保存 QQ：{{ checked.qq ?? '未填写' }}</p>
      <label for="profile-qq">QQ 号码{{ checked?.qqRequired ? '（成员联系方式）' : '' }}</label>
      <input id="profile-qq" v-model="qq" inputmode="numeric" autocomplete="off" maxlength="12" :disabled="busy" :aria-invalid="qqDirty && invalidQq" aria-describedby="profile-qq-help" @input="qqDirty = true; contactConfirmed = false; message = ''" />
      <label class="checkbox-label"><input v-model="contactConfirmed" type="checkbox" :disabled="busy || !checked || invalidQq || !qqDirty" />确认保存私人联系方式。</label>
      <button class="button primary" :disabled="busy || !checked || invalidQq || !qqDirty || !contactConfirmed" @click="save('contact')">保存 QQ</button>
    </div>
    <p v-if="busy" role="status">正在读取或保存，请等待。</p>
    <p v-if="error" role="alert" class="caption">{{ error }}</p><p v-if="message" role="status" class="caption">{{ message }}</p>
  </section>
</template>

<style scoped>
.profile-editor input:not([type="checkbox"]) {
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
  overflow-wrap: anywhere;
}
</style>
