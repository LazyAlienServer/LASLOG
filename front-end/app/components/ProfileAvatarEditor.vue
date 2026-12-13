<script setup lang="ts">
import { avatarSelectionError } from '~/utils/profile'
import type { OwnProfile } from '~/utils/profile'

const props = defineProps<{ checked: OwnProfile | null; busy: boolean }>()
const emit = defineEmits<{ upload: [file: File]; remove: []; accessLost: [] }>()

const selected = shallowRef<File | null>(null)
const preview = ref('')
const avatarConfirmed = ref(false)
const avatarError = ref('')
const fileInput = useTemplateRef<HTMLInputElement>('avatar-input')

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

function submit() {
  if (!props.checked || props.busy || !avatarConfirmed.value) return
  avatarConfirmed.value = false
  if (selected.value) emit('upload', selected.value)
  else if (props.checked.hasAvatar) emit('remove')
}

// A reread can preserve the chosen file, never consent for a previous revision.
watch(() => props.busy, () => { avatarConfirmed.value = false })
onBeforeUnmount(discardImage)
</script>

<template>
  <div v-if="checked" class="entry-confirm profile-editor">
    <h4>头像（可选）</h4>
    <p
      id="profile-avatar-help"
      class="caption"
    >本人可管理头像；社区可见性取决于资料就绪状态和当前查看者权限。选择静态 JPEG 或 PNG，最大 2 MiB、每边最多 2048 像素；保存时居中裁切为方形。</p>
    <ProfileAvatar
      :saved="checked.hasAvatar"
      :version="checked.revision"
      :preview="preview"
      @preview-error="previewFailed"
      @access-lost="emit('accessLost')"
    />
    <label for="profile-avatar-file">选择头像图片</label>
    <input
      id="profile-avatar-file"
      ref="avatar-input"
      type="file"
      accept="image/jpeg,image/png"
      :disabled="busy"
      aria-describedby="profile-avatar-help"
      @change="selectImage"
    />
    <p v-if="avatarError" role="alert">{{ avatarError }}</p>
    <button v-if="selected" class="button secondary" :disabled="busy" @click="discardImage">取消所选图片</button>
    <template v-if="selected || checked.hasAvatar">
      <label class="checkbox-label">
        <input v-model="avatarConfirmed" type="checkbox" :disabled="busy" />{{ selected ? '确认用所选图片设置头像。' : '确认移除已保存的头像。' }}</label>
      <button
        v-if="selected"
        class="button primary"
        :disabled="busy || !avatarConfirmed"
        @click="submit"
      >上传头像</button>
      <button
        v-else
        class="button secondary"
        :disabled="busy || !avatarConfirmed"
        @click="submit"
      >移除头像</button>
    </template>
  </div>
</template>
