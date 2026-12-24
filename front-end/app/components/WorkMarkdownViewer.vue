<script setup lang="ts">
import { subscribeWorkMedia } from '~/utils/work-markdown-media'
import type { WorkMediaResult, WorkMediaScope } from '~/utils/work-markdown-media'

const props = defineProps<{ url: string | null, localSrc?: string, alt: string, caption: string, scope: WorkMediaScope | null }>()
const emit = defineEmits<{ close: [] }>()
const dialog = useTemplateRef('dialog')
const titleId = useId()
const preview = shallowRef<WorkMediaResult>()
const original = shallowRef<WorkMediaResult>()
const requested = ref(false)
const originalInvalid = ref(false)
const previewInvalid = ref(false)
const previewSrc = computed(() => !previewInvalid.value ? props.localSrc ?? (preview.value?.state === 'ready' ? preview.value.src : null) : null)
const originalSrc = computed(() => original.value?.state === 'ready' && !originalInvalid.value ? original.value.src : null)
watchEffect((cleanup) => {
  if (props.scope && props.url) cleanup(subscribeWorkMedia(props.scope, props.url, false, value => { preview.value = value }))
})
watchEffect((cleanup) => {
  if (requested.value && props.scope && props.url) cleanup(subscribeWorkMedia(props.scope, props.url, true, value => { original.value = value }))
})
onMounted(() => dialog.value?.showModal())
</script>

<template>
  <dialog ref="dialog" class="work-media-viewer" :aria-labelledby="titleId" @close="emit('close')">
    <div class="viewer-heading">
      <h2 :id="titleId">图片查看器</h2>
      <button type="button" class="button secondary" autofocus @click="dialog?.close()">关闭</button>
    </div>
    <figure class="viewer-media">
      <img v-if="originalSrc" :src="originalSrc" :alt="alt" @error="originalInvalid = true" />
      <img v-else-if="previewSrc" :src="previewSrc" :alt="alt" @error="previewInvalid = true" />
      <p v-else-if="preview?.state === 'unavailable' || previewInvalid" role="status">{{ alt ? `${alt} · 图片不可用` : '图片不可用' }}</p>
      <p v-else role="status">正在加载图片…</p>
      <figcaption v-if="caption">{{ caption }}</figcaption>
    </figure>
    <div v-if="previewSrc && url" class="viewer-actions">
      <button v-if="!originalSrc" class="button secondary" type="button" :disabled="requested" @click="requested = true">显示原图</button>
      <span v-if="requested" role="status">{{ originalSrc ? '正在显示原图' : original?.state === 'unavailable' || originalInvalid ? '原图不可用' : '正在加载原图…' }}</span>
    </div>
  </dialog>
</template>

<style scoped>
.work-media-viewer {
  position: fixed;
  inline-size: min(calc(100% - 1.25rem), 64rem);
  max-block-size: 92dvh;
  padding: clamp(.75rem, 3vw, 1.5rem);
  border: 1px solid var(--color-border);
  border-radius: 14px;
  background: var(--color-surface, white);
  color: var(--color-foreground);
  overflow-wrap: anywhere;
}

.work-media-viewer::backdrop { background: rgb(14 24 35 / 72%); }

.viewer-heading,
.viewer-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: .5rem;
}

.viewer-heading h2 {
  margin: 0;
  font-size: 1.125rem;
}
.viewer-heading button, .viewer-actions button { min-block-size: 44px; }
.viewer-media { margin: 1rem 0; }

.viewer-media img {
  display: block;
  max-inline-size: 100%;
  max-block-size: 65dvh;
  block-size: auto;
  margin-inline: auto;
  object-fit: contain;
}

.viewer-media figcaption {
  margin-block-start: .5rem;
  text-align: center;
  color: var(--color-muted);
}
</style>
