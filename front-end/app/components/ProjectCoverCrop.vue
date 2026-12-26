<script setup lang="ts">
import { draftImageAccept } from '~/utils/draft-images'
import { projectImageBytes } from '~/utils/project-media'

const props = defineProps<{ disabled: boolean }>()
const emit = defineEmits<{ apply: [blob: Blob], cancel: [] }>()
const preview = useTemplateRef('preview')
const bitmap = shallowRef<ImageBitmap | null>(null)
const zoom = ref(1)
const x = ref(50)
const y = ref(50)
const error = ref('')
const busy = ref(false)
let generation = 0
let cropped: Blob | null = null

function clear() {
  generation++
  bitmap.value?.close()
  bitmap.value = null
}
function draw(target: HTMLCanvasElement, image: ImageBitmap, outputWidth: number) {
  const aspect = 16 / 9
  const width = Math.min(image.width, image.height * aspect) / zoom.value
  const height = width / aspect
  target.width = Math.max(1, Math.min(Math.floor(width), outputWidth))
  target.height = Math.max(1, Math.round(target.width / aspect))
  target.getContext('2d')!.drawImage(image, (image.width - width) * x.value / 100, (image.height - height) * y.value / 100,
    width, height, 0, 0, target.width, target.height)
}
watchEffect(() => {
  if (preview.value && bitmap.value) {
    draw(preview.value, bitmap.value, 640)
    cropped = null
  }
})
onBeforeUnmount(clear)
async function pick(event: Event) {
  const control = event.target as HTMLInputElement
  const file = control.files?.[0]
  control.value = ''
  if (!file || props.disabled) return
  clear()
  const sequence = generation
  error.value = ''; busy.value = true
  try {
    if (file.size < 1 || file.size > projectImageBytes || !draftImageAccept.split(',').includes(file.type)) throw new Error('请选择不超过 10 MB 的 JPEG、PNG、WebP 或 GIF 图片。')
    const decoded = await createImageBitmap(file)
    if (sequence !== generation) { decoded.close(); return }
    x.value = 50; y.value = 50; zoom.value = 1
    bitmap.value = decoded
  } catch (cause) {
    if (sequence === generation) error.value = cause instanceof DOMException ? '无法读取这张图片。' : (cause as Error).message
  } finally { if (sequence === generation) busy.value = false }
}
async function apply() {
  if (!bitmap.value || busy.value || props.disabled) return
  const sequence = generation
  busy.value = true; error.value = ''
  try {
    if (!cropped) {
      const output = document.createElement('canvas')
      draw(output, bitmap.value, 1920)
      const blob = await new Promise<Blob | null>(resolve => output.toBlob(resolve, 'image/webp', 0.9))
      if (sequence !== generation) return
      if (!blob || blob.size > projectImageBytes) throw new Error('裁剪后的封面不可用或超过 10 MB。')
      cropped = blob
    }
    emit('apply', cropped)
  } catch (cause) { if (sequence === generation) error.value = (cause as Error).message }
  finally { if (sequence === generation) busy.value = false }
}
</script>

<template>
  <fieldset class="cover-crop" :disabled="busy || disabled">
    <legend>裁剪封面</legend>
    <p>预览 16:9 裁剪范围。封面为静态图片；原文件不变。</p>
    <label>选择封面图片 <input type="file" :accept="draftImageAccept" @change="pick" /></label>
    <template v-if="bitmap">
      <canvas ref="preview" role="img" aria-label="裁剪后的封面预览" />
      <label>缩放 <input v-model.number="zoom" type="range" min="1" max="3" step=".01" /></label>
      <label>水平位置 <input v-model.number="x" type="range" min="0" max="100" /></label>
      <label>垂直位置 <input v-model.number="y" type="range" min="0" max="100" /></label>
    </template>
    <div class="actions">
      <button v-if="bitmap" type="button" class="button primary" @click="apply">同步此封面</button>
      <button type="button" class="button secondary" @click="emit('cancel')">取消封面编辑</button>
    </div>
    <p v-if="error" role="alert">{{ error }}</p>
  </fieldset>
</template>

<style scoped>
.cover-crop {
  display: grid;
  gap: .75rem;
  min-inline-size: 0;
}

.cover-crop canvas {
  inline-size: min(100%, 38rem);
  border-radius: .5rem;
}

.cover-crop label {
  display: grid;
  gap: .375rem;
}

.cover-crop input { min-inline-size: 0; }
</style>
