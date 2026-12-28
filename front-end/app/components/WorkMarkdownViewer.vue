<script setup lang="ts">
import type { ImageViewerEntry, WorkMediaResult } from '~/utils/work-markdown-media'

const props = defineProps<{ images: readonly ImageViewerEntry[], initial: ImageViewerEntry }>()
const emit = defineEmits<{ close: [] }>()
const dialog = useTemplateRef('dialog')
const stage = useTemplateRef('stage')
const picture = useTemplateRef('picture')
const titleId = useId()
const current = shallowRef(props.initial)
const position = computed(() => props.images.indexOf(current.value))
const original = shallowRef<WorkMediaResult>()
const originalState = ref<'still' | 'loading' | 'shown' | 'failed'>('still')
const downloadName = ref<string>()
const downloadState = ref<'idle' | 'loading' | 'failed'>('idle')
const broken = ref(false)
const src = computed(() => original.value?.state === 'ready' ? original.value.src : current.value.src)
let releaseOriginal: (() => void) | undefined
let releaseDownload: (() => void) | undefined
let closing = false

const scale = ref(1), x = ref(0), y = ref(0)
const frame = shallowRef({ width: 0, height: 0 })
const natural = shallowRef({ width: props.initial.width, height: props.initial.height })
const fit = computed(() => natural.value.width ? Math.min(1, frame.value.width / natural.value.width, frame.value.height / natural.value.height) : 0)
const width = computed(() => natural.value.width * fit.value)
const height = computed(() => natural.value.height * fit.value)
const maximum = computed(() => Math.max(8, Math.min(64, 1 / (fit.value || 1))))
const imageStyle = computed(() => ({
  width: width.value ? `${width.value}px` : undefined,
  height: height.value ? `${height.value}px` : undefined,
  transform: `translate(${x.value}px, ${y.value}px) scale(${scale.value})`,
}))
const percent = computed(() => `${Math.round(scale.value * 100)}%`)
const moving = ref(false)
const pointers = new Map<number, { x: number, y: number }>()
let start: { x: number, y: number } | undefined
let swiping = false

function constrain(nextX: number, nextY: number, zoom = scale.value) {
  const horizontal = Math.max(0, (width.value * zoom - frame.value.width) / 2)
  const vertical = Math.max(0, (height.value * zoom - frame.value.height) / 2)
  x.value = Math.min(horizontal, Math.max(-horizontal, nextX))
  y.value = Math.min(vertical, Math.max(-vertical, nextY))
}
function reset() {
  scale.value = 1; x.value = 0; y.value = 0
}
function zoom(value: number, atX = 0, atY = 0, fromX = atX, fromY = atY) {
  if (!src.value || broken.value || !natural.value.width) return
  const next = Math.min(maximum.value, Math.max(1, value))
  const change = next / scale.value
  scale.value = next
  constrain(atX + (x.value - fromX) * change, atY + (y.value - fromY) * change, next)
}
function center() {
  const rect = stage.value!.getBoundingClientRect()
  return { x: rect.x + rect.width / 2, y: rect.y + rect.height / 2 }
}
function wheel(event: WheelEvent) {
  const point = center()
  const delta = event.deltaMode === 1 ? event.deltaY * 16 : event.deltaMode === 2 ? event.deltaY * frame.value.height : event.deltaY
  zoom(scale.value * Math.exp(-delta / 360), event.clientX - point.x, event.clientY - point.y)
}
function doubleClick(event: MouseEvent) {
  const point = center()
  if (scale.value > 1) reset()
  else zoom(2.5, event.clientX - point.x, event.clientY - point.y)
}
function step(direction: number) {
  const next = props.images[position.value + direction]
  if (next && position.value >= 0) current.value = next
}
function keydown(event: KeyboardEvent) {
  if (event.altKey || event.ctrlKey || event.metaKey || event.shiftKey) return
  switch (event.key) {
    case 'ArrowLeft': step(-1); break
    case 'ArrowRight': step(1); break
    case '+': case '=': zoom(scale.value * 1.3); break
    case '-': zoom(scale.value / 1.3); break
    case '0': reset(); break
    default: return
  }
  event.preventDefault()
}
function pointerDown(event: PointerEvent) {
  if (pointers.size >= 2 || event.button !== 0) return
  const point = { x: event.clientX, y: event.clientY }
  if (!pointers.size) { start = point; swiping = event.pointerType === 'touch' && scale.value === 1 }
  else swiping = false
  pointers.set(event.pointerId, point)
  stage.value?.setPointerCapture(event.pointerId)
}
function pointerMove(event: PointerEvent) {
  const before = pointers.get(event.pointerId)
  if (!before) return
  const after = { x: event.clientX, y: event.clientY }
  pointers.set(event.pointerId, after)
  if (pointers.size === 2) {
    const other = [...pointers].find(([id]) => id !== event.pointerId)![1]
    const previousDistance = Math.hypot(before.x - other.x, before.y - other.y)
    if (!previousDistance) return
    const point = center()
    zoom(scale.value * Math.hypot(after.x - other.x, after.y - other.y) / previousDistance,
      (after.x + other.x) / 2 - point.x, (after.y + other.y) / 2 - point.y,
      (before.x + other.x) / 2 - point.x, (before.y + other.y) / 2 - point.y)
  } else if (scale.value > 1) {
    moving.value = true
    constrain(x.value + after.x - before.x, y.value + after.y - before.y)
  }
}
function pointerEnd(event: PointerEvent) {
  if (!pointers.delete(event.pointerId) || pointers.size) return
  if (swiping && start && event.type === 'pointerup') {
    const dx = event.clientX - start.x, dy = event.clientY - start.y
    if (Math.abs(dx) >= 48 && Math.abs(dx) > Math.abs(dy) * 1.5) step(dx < 0 ? 1 : -1)
  }
  start = undefined; swiping = false; moving.value = false
}
function loaded(image: HTMLImageElement | null) {
  if (!image?.naturalWidth) return
  natural.value = { width: image.naturalWidth, height: image.naturalHeight }
  constrain(x.value, y.value)
}

watch(picture, (image) => { if (image?.complete) loaded(image) }, { flush: 'post' })
function imageFailed() {
  if (original.value?.state === 'ready') {
    releaseOriginal?.(); releaseOriginal = undefined
    original.value = undefined; originalState.value = 'failed'
  } else broken.value = true
}
function requestOriginal() {
  if (originalState.value === 'shown') {
    releaseOriginal?.(); releaseOriginal = undefined
    original.value = undefined; originalState.value = 'still'; return
  }
  if (!current.value.loadOriginal || originalState.value === 'loading') return
  releaseOriginal?.()
  originalState.value = 'loading'
  releaseOriginal = current.value.loadOriginal(value => {
    original.value = value
    originalState.value = value.state === 'ready' ? 'shown' : 'failed'
  })
}
function downloadImage() {
  if (!downloadName.value || downloadState.value === 'loading' || !current.value.download) return
  releaseDownload?.()
  downloadState.value = 'loading'
  const name = downloadName.value
  releaseDownload = current.value.download(value => {
    if (value.state !== 'ready') { downloadState.value = 'failed'; return }
    const link = document.createElement('a')
    link.href = value.src; link.download = name
    link.click()
    downloadState.value = 'idle'
  })
}
function release() {
  releaseOriginal?.(); releaseOriginal = undefined
  releaseDownload?.(); releaseDownload = undefined
  original.value = undefined
}
function close() {
  if (closing) return
  closing = true
  release()
  emit('close')
}
watch(current, (image, _, cleanup) => {
  release()
  reset(); pointers.clear(); moving.value = false; natural.value = { width: image.width, height: image.height }
  originalState.value = 'still'; downloadName.value = undefined; downloadState.value = 'idle'; broken.value = false
  let active = true
  cleanup(() => { active = false })
  void image.authorizeDownload?.().then(name => { if (active && !closing) downloadName.value = name }, () => {})
}, { immediate: true, flush: 'sync' })
watch(() => props.images, (images) => { if (!images.includes(current.value)) close() }, { flush: 'sync' })
onMounted(() => {
  dialog.value?.showModal()
  const resize = new ResizeObserver(([entry]) => {
    frame.value = { width: entry!.contentRect.width, height: entry!.contentRect.height }
    constrain(x.value, y.value)
  })
  resize.observe(stage.value!)
  onBeforeUnmount(() => resize.disconnect())
})
onBeforeUnmount(() => { closing = true; release() })
</script>

<template>
  <dialog ref="dialog" class="work-media-viewer" :aria-labelledby="titleId" @close="close" @keydown="keydown">
    <div class="viewer-heading">
      <h2 :id="titleId">图片查看器</h2>
      <div class="viewer-nav">
        <button class="button secondary" type="button" aria-label="上一张" :aria-disabled="position <= 0" @click="step(-1)">‹</button>
        <output aria-live="polite">{{ position + 1 }} / {{ images.length }}</output>
        <button class="button secondary" type="button" aria-label="下一张" :aria-disabled="position >= images.length - 1" @click="step(1)">›</button>
      </div>
      <button class="button secondary" type="button" autofocus @click="dialog?.close()">关闭</button>
    </div>
    <figure class="viewer-media">
      <div ref="stage" class="viewer-stage" :class="{ zoomed: scale > 1, moving }" @wheel.prevent="wheel" @dblclick="doubleClick" @pointerdown="pointerDown" @pointermove="pointerMove" @pointerup="pointerEnd" @pointercancel="pointerEnd" @lostpointercapture="pointerEnd">
        <img v-if="src && !broken" :key="src" ref="picture" :src="src" :alt="current.alt" :style="imageStyle" draggable="false" @load="loaded(picture)" @error="imageFailed" />
        <p v-else role="status">{{ current.alt ? `${current.alt} · ` : '' }}{{ broken ? '图片不可用' : '静态预览暂不可用。选择播放动图才会请求原图。' }}</p>
      </div>
      <figcaption v-if="current.caption">{{ current.caption }}</figcaption>
    </figure>
    <div class="viewer-actions">
      <div class="viewer-zoom">
        <button class="button secondary" type="button" aria-label="缩小" :aria-disabled="scale <= 1" @click="zoom(scale / 1.3)">−</button>
        <button class="button secondary" type="button" aria-label="还原适合窗口" :aria-disabled="scale === 1" @click="reset">{{ percent }}</button>
        <button class="button secondary" type="button" aria-label="放大" :aria-disabled="!src || broken || scale >= maximum" @click="zoom(scale * 1.3)">+</button>
      </div>
      <div v-if="current.loadOriginal || downloadName" class="viewer-original">
        <button v-if="current.loadOriginal" class="button secondary" type="button" :aria-disabled="originalState === 'loading'" @click="requestOriginal">
          {{ current.animated ? originalState === 'shown' ? '停止播放' : '播放动图' : originalState === 'shown' ? '返回预览' : '显示原图' }}
        </button>
        <button v-if="downloadName" class="button secondary" type="button" :aria-disabled="downloadState === 'loading'" @click="downloadImage">下载原图</button>
      </div>
    </div>
    <p v-if="current.animated || originalState !== 'still' || downloadState !== 'idle'" class="viewer-status" role="status">
      {{ downloadState === 'failed' ? '无法下载原图' : downloadState === 'loading' ? '正在准备下载…' : originalState === 'failed' ? '原图不可用' : originalState === 'loading' ? '正在加载原图…' : originalState === 'shown' ? current.animated ? '正在播放动图' : '正在显示原图' : current.src ? '动图 · 静态预览' : '动图 · 尚未播放' }}
    </p>
  </dialog>
</template>

<style scoped>
.work-media-viewer {
  position: fixed;
  inline-size: min(calc(100% - 1rem), 72rem);
  max-block-size: calc(100dvh - 1rem);
  padding: clamp(.5rem, 2vw, 1rem);
  border: 1px solid var(--color-border);
  border-radius: 14px;
  background: var(--color-surface, white);
  color: var(--color-foreground);
  overflow-wrap: anywhere;
  overscroll-behavior: contain;
}

.work-media-viewer::backdrop { background: rgb(14 24 35 / 80%); }

.viewer-heading, .viewer-actions, .viewer-nav, .viewer-zoom, .viewer-original {
  display: flex;
  align-items: center;
  gap: .5rem;
}

.viewer-heading, .viewer-actions { justify-content: space-between; }

.viewer-actions {
  flex-wrap: wrap;
  justify-content: center;
}

.viewer-heading h2 {
  margin: 0;
  font-size: 1rem;
}

.viewer-heading button, .viewer-actions button {
  min-block-size: 44px;
  min-inline-size: 44px;
  padding-inline: .5rem;
}

.work-media-viewer button[aria-disabled="true"] {
  opacity: .55;
  cursor: default;
}

.viewer-nav output {
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}
.viewer-media { margin: .5rem 0; }

.viewer-stage {
  display: grid;
  place-items: center;
  block-size: min(64dvh, calc(100dvh - 10rem));
  min-block-size: 5rem;
  overflow: clip;
  border-radius: 8px;
  background: var(--color-soft);
  touch-action: none;
  user-select: none;
}

.viewer-stage img {
  display: block;
  max-inline-size: none;
  pointer-events: none;
}

.viewer-stage.zoomed { cursor: grab; }
.viewer-stage.moving { cursor: grabbing; }

.viewer-media figcaption, .viewer-status {
  margin: .5rem 0 0;
  text-align: center;
  color: var(--color-muted);
  font-size: .875rem;
}
</style>
