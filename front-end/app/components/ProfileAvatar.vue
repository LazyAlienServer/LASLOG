<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchProfileAvatar } from '~/utils/profile'
const props = defineProps<{ saved: boolean, target?: string, version?: string, preview?: string, compact?: boolean }>()
const emit = defineEmits<{ previewError: [], accessLost: [] }>()
const image = ref('')
const busy = ref(false)
const unavailable = ref(false)
let refresh = 0
const attempt = ref(0)
watch(() => [props.saved, props.target, props.version, attempt.value] as const, async ([saved, target], _old, onCleanup) => {
  const current = ++refresh
  const abort = new AbortController()
  onCleanup(() => {
    ++refresh
    abort.abort()
    if (image.value) URL.revokeObjectURL(image.value)
    image.value = ''
  })
  unavailable.value = false
  busy.value = saved
  if (!saved) return
  try {
    const png = await fetchProfileAvatar(target, abort.signal)
    if (current === refresh) image.value = URL.createObjectURL(png)
  }
  catch (failure) {
    if (current !== refresh) return
    const status = failure instanceof ApiFailure ? failure.status : null
    if (status === 401 || status === 403 || (target !== undefined && status === 404)) emit('accessLost')
    unavailable.value = true
  }
  finally { if (current === refresh) busy.value = false }
}, { immediate: true })
function failed() {
  if (props.preview) { emit('previewError'); return }
  if (image.value) URL.revokeObjectURL(image.value)
  image.value = ''
  unavailable.value = true
}
</script>

<template>
  <div>
    <div class="profile-avatar" :class="{ compact }" :aria-hidden="compact || undefined">
      <img v-if="preview || image" :src="preview || image" :alt="compact ? '' : preview ? '所选头像的本地预览' : '已保存头像'" :width="compact ? 32 : 96" :height="compact ? 32 : 96" @error="failed" />
      <AppIcon v-else name="user" :size="compact ? 18 : 36" />
    </div>
    <template v-if="!compact && !preview">
      <p v-if="busy" role="status" class="caption">正在读取已保存头像…</p>
      <p v-else-if="unavailable" role="alert" class="caption">暂时无法读取已保存头像。</p>
      <button v-if="unavailable" class="button secondary" type="button" @click="attempt++">重新读取头像</button>
    </template>
  </div>
</template>

<style scoped>
.profile-avatar {
  display: grid;
  width: 96px;
  height: 96px;
  overflow: hidden;
  place-items: center;
  border: 1px solid var(--color-border);
  border-radius: 50%;
  background: var(--color-surface);
}

.profile-avatar.compact {
  width: 32px;
  height: 32px;
}

.profile-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
</style>
