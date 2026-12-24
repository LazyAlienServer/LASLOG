<script setup lang="ts">
import type { MarkdownImage } from '~/utils/content-markdown'
import { observeWorkMedia, subscribeWorkMedia } from '~/utils/work-markdown-media'
import type { WorkMediaResult, WorkMediaScope } from '~/utils/work-markdown-media'

const props = defineProps<{ image: MarkdownImage, scope: WorkMediaScope | null, localSrc?: string, fill?: boolean, solo?: boolean }>()
const emit = defineEmits<{ open: [trigger: HTMLElement], ratio: [value: number] }>()
const frame = useTemplateRef('frame')
const near = ref(false)
const result = shallowRef<WorkMediaResult>()
const failed = ref(false)
const ratio = ref<number>()
const canRead = computed(() => !!props.image.url && !!props.scope)
const src = computed(() => props.localSrc ?? (result.value?.state === 'ready' ? result.value.src : undefined))
watchEffect((cleanup) => {
  if (frame.value && !near.value && canRead.value) cleanup(observeWorkMedia(frame.value, () => { near.value = true }))
})
watch([() => props.scope, () => props.image.url, near, () => props.localSrc], ([scope, url, visible, localSrc], _, cleanup) => {
  result.value = undefined
  failed.value = false
  ratio.value = undefined
  if (scope && url && visible && !localSrc) cleanup(subscribeWorkMedia(scope, url, false, value => { result.value = value }))
}, { flush: 'sync' })
function measured(event: Event) {
  const image = event.target as HTMLImageElement
  if (!image.naturalHeight || !image.naturalWidth) return
  ratio.value = image.naturalWidth / image.naturalHeight
  emit('ratio', ratio.value)
}
</script>

<template>
  <span ref="frame" class="work-image" :class="{ fill, solo }" :style="fill && ratio ? { '--media-ratio': ratio } : undefined">
    <button v-if="src && !failed" type="button" class="work-image-trigger" :aria-label="image.alt ? `查看图片：${image.alt}` : '查看图片'" @click="emit('open', $event.currentTarget as HTMLElement)">
      <img :src="src" :alt="image.alt" :loading="localSrc ? 'lazy' : undefined" decoding="async" @load="measured" @error="failed = true" />
      <span class="work-image-action" aria-hidden="true">查看</span>
    </button>
    <span v-else-if="!canRead || result?.state === 'unavailable' || failed" class="work-image-frame unavailable">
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
