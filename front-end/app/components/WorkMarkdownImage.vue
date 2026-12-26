<script setup lang="ts">
import type { MarkdownImage } from '~/utils/content-markdown'
import { displayedImages, observeWorkMedia, subscribeWorkMedia, workImageDownloadName } from '~/utils/work-markdown-media'
import type { WorkMediaResult, WorkMediaScope } from '~/utils/work-markdown-media'
import { staticImagePreview } from '~/utils/raster-image'

const props = defineProps<{ image: MarkdownImage, scope: WorkMediaScope | null, localSrc?: string, fill?: boolean, solo?: boolean, caption?: string }>()
const emit = defineEmits<{ open: [trigger: HTMLElement], ratio: [value: number] }>()
const frame = useTemplateRef('frame')
const trigger = useTemplateRef('trigger')
const gallery = inject(displayedImages, undefined)
const near = ref(false)
const attempt = ref(0)
const result = shallowRef<WorkMediaResult>()
const failed = ref(false)
const natural = shallowRef<{ width: number, height: number }>()
const ratio = computed(() => natural.value && natural.value.width / natural.value.height)
const canRead = computed(() => !!props.image.url && !!props.scope)
const src = computed(() => result.value?.state === 'ready' ? result.value.src : undefined)
const playableWithoutPreview = computed(() => result.value?.state === 'retryable' && result.value.animated === true)
const animated = computed(() => result.value?.state === 'ready' ? result.value.animated : playableWithoutPreview.value)
watchEffect((cleanup) => {
  if (frame.value && !near.value && canRead.value) cleanup(observeWorkMedia(frame.value, () => { near.value = true }))
})
watch([() => props.scope, () => props.image.url, near, () => props.localSrc, attempt], ([scope, url, visible, localSrc], _, cleanup) => {
  result.value = undefined
  failed.value = false
  natural.value = undefined
  if (localSrc?.startsWith('blob:')) {
    const controller = new AbortController()
    let stillUrl: string | undefined
    cleanup(() => { controller.abort(); if (stillUrl) URL.revokeObjectURL(stillUrl) })
    void fetch(localSrc, { signal: controller.signal })
      .then(response => response.blob()).then(staticImagePreview).then(still => {
        if (!controller.signal.aborted) {
          if (still.animated) stillUrl = URL.createObjectURL(still.blob)
          result.value = { state: 'ready', src: stillUrl ?? localSrc, animated: still.animated }
        }
      }, () => { if (!controller.signal.aborted) failed.value = true })
  } else if (scope && url && visible) {
    cleanup(subscribeWorkMedia(scope, url, 'preview', value => { result.value = value }))
  }
}, { flush: 'sync', immediate: true })

watchPostEffect((cleanup) => {
  const button = trigger.value, preview = src.value
  if (!gallery || !button || failed.value || (!(preview && natural.value) && !playableWithoutPreview.value)) return
  const scope = props.scope, url = props.image.url, local = props.localSrc
  const fileId = url?.split('/').at(-2)
  gallery.set(button, {
    src: preview, width: natural.value?.width ?? 0, height: natural.value?.height ?? 0,
    alt: props.image.alt, caption: props.caption ?? '', animated: animated.value,
    ...(scope && url && fileId ? {
      loadOriginal: notify => subscribeWorkMedia(scope, url, 'inline', notify),
      ...('workId' in scope ? {
        authorizeDownload: () => workImageDownloadName(scope, fileId),
        download: (notify: Parameters<typeof subscribeWorkMedia>[3]) => subscribeWorkMedia(scope, url, 'download', notify),
      } : {}),
    } : local && animated.value ? {
      loadOriginal: (notify) => { notify({ state: 'ready', src: local }); return () => {} },
    } : {}),
  })
  cleanup(() => { gallery.delete(button) })
})
function measured(event: Event) {
  const image = event.target as HTMLImageElement
  if (!image.naturalHeight || !image.naturalWidth) return
  natural.value = { width: image.naturalWidth, height: image.naturalHeight }
  emit('ratio', image.naturalWidth / image.naturalHeight)
}
</script>

<template>
  <span ref="frame" class="work-image" :class="{ fill, solo }" :style="fill && ratio ? { '--media-ratio': ratio } : undefined">
    <button v-if="src && !failed" ref="trigger" type="button" class="work-image-trigger" :aria-label="image.alt ? `查看图片：${image.alt}` : '查看图片'" :disabled="!ratio" @click="emit('open', $event.currentTarget as HTMLElement)">
      <img :src="src" :alt="image.alt" decoding="async" @load="measured" @error="failed = true" />
      <span class="work-image-action" aria-hidden="true">{{ animated ? '动图 · 查看' : '查看' }}</span>
    </button>
    <span v-else-if="result?.state === 'retryable'" class="work-image-frame unavailable">
      {{ image.alt ? `${image.alt} · ` : '' }}静态预览暂不可用
      <button v-if="playableWithoutPreview" ref="trigger" class="button secondary work-image-trigger" type="button" :aria-label="image.alt ? `打开动图播放选项：${image.alt}` : '打开动图播放选项'" @click="emit('open', $event.currentTarget as HTMLElement)">打开动图播放选项</button>
      <button class="button secondary" type="button" @click="attempt++">重试预览</button>
    </span>
    <span v-else-if="(!canRead && !localSrc) || result?.state === 'unavailable' || failed" class="work-image-frame unavailable">
      {{ image.alt ? `${image.alt} · 图片不可用` : '图片不可用' }}
    </span>
    <span v-else class="work-image-frame">等待加载图片</span>
  </span>
</template>

<style scoped>
.work-image {
  display: block;
  max-inline-size: 100%;
  min-inline-size: 0;
}

.work-image-trigger {
  position: relative;
  display: block;
  max-inline-size: 100%;
  min-block-size: 44px;
  min-inline-size: 44px;
  margin: 0 auto;
  padding: 0;
  border: 0;
  border-radius: 10px;
  background: var(--color-soft);
  cursor: zoom-in;
}

.work-image-trigger img {
  display: block;
  max-inline-size: 100%;
  block-size: auto;
  object-fit: contain;
  border-radius: inherit;
}

.work-image-frame {
  display: grid;
  place-content: center;
  min-block-size: 44px;
  aspect-ratio: var(--media-ratio, 1.6);
  max-block-size: 18rem;
  padding: .45rem;
  border: 1px dashed var(--color-border);
  border-radius: 10px;
  background: var(--color-soft);
  color: var(--color-muted);
  text-align: center;
  font-size: .875rem;
  line-height: 1.4;
}

.work-image-frame.unavailable { aspect-ratio: auto; }

.fill .work-image-trigger {
  inline-size: 100%;
  aspect-ratio: var(--media-ratio, 1.6);
}

.solo .work-image-trigger { inline-size: min(100%, calc(24rem * var(--media-ratio, 1.6))); }

.fill .work-image-trigger img {
  inline-size: 100%;
  block-size: 100%;
}

.work-image-action {
  position: absolute;
  inset: auto .3rem .3rem auto;
  padding: .15rem .35rem;
  border-radius: 5px;
  background: var(--color-soft);
  color: var(--color-foreground);
  font-size: .75rem;
}
</style>
