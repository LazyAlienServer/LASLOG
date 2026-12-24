<script setup lang="ts">
import type { ImageLayout, MarkdownImage } from '~/utils/content-markdown'
import type { WorkMediaScope } from '~/utils/work-markdown-media'

const props = defineProps<{ media: ImageLayout, scope: WorkMediaScope | null, draftImages?: ReadonlyMap<string, string> }>()
const emit = defineEmits<{ open: [image: MarkdownImage, caption: string, trigger: HTMLElement] }>()
const container = useTemplateRef('container')
const columns = ref(1)
const ratios = reactive(new Map<number, number>())
watch(() => props.media, () => ratios.clear())
watchEffect((cleanup) => {
  if (props.media.columns === 1 || !container.value) return
  const observer = new ResizeObserver(([entry]) => {
    const width = entry!.contentRect.width
    columns.value = Math.min(props.media.columns, width >= 640 ? 3 : width >= 420 ? 2 : 1)
  })
  observer.observe(container.value)
  cleanup(() => observer.disconnect())
})
const tiles = computed(() => {
  if (columns.value === 1) return []
  const sizes: { '--row-fraction': number, '--row-gaps': number }[] = []
  const count = props.media.images.length
  for (let i = 0; i < count;) {
    const row: number[] = []
    while (i < count && row.length < columns.value) {
      const ratio = ratios.get(i) ?? 1.6
      const extreme = ratio < .6 || ratio > 3
      if (extreme && row.length) break
      row.push(ratio)
      i++
      if (extreme) break
    }
    const total = row.reduce((sum, ratio) => sum + ratio, 0)
    for (const ratio of row) sizes.push({ '--row-fraction': ratio / total, '--row-gaps': row.length - 1 })
  }
  return sizes
})
</script>

<template>
  <figure class="markdown-figure" :class="[`align-${media.align}`, `width-${media.size}`, { gallery: media.columns > 1 }]">
    <div ref="container" class="figure-images">
      <div v-for="(image, index) in media.images" :key="`${index}:${image.url ?? image.draftId}`" class="figure-cell" :style="tiles[index]">
        <WorkMarkdownImage
          :image="image" :scope="scope" :local-src="image.draftId ? draftImages?.get(image.draftId) : undefined"
          :fill="media.columns > 1" :solo="media.columns > 1 && !tiles[index]?.['--row-gaps']"
          @ratio="ratios.set(index, $event)" @open="emit('open', image, media.caption, $event)"
        />
      </div>
    </div>
    <figcaption v-if="media.caption">{{ media.caption }}</figcaption>
  </figure>
</template>

<style scoped>
.markdown-figure {
  display: block;
  inline-size: min(100%, 36rem);
  margin: 1.25rem auto;
}

.markdown-figure.align-left { margin-inline: 0 auto; }
.markdown-figure.align-right { margin-inline: auto 0; }
.markdown-figure.width-25 { inline-size: 25%; }
.markdown-figure.width-50 { inline-size: 50%; }
.markdown-figure.width-75 { inline-size: 75%; }

.markdown-figure.width-100,
.markdown-figure.gallery { inline-size: 100%; }

.width-auto:not(.gallery) {
  inline-size: fit-content;
  min-inline-size: min(100%, 6.5rem);
  max-inline-size: 100%;
}
.width-auto.align-left :deep(.work-image-trigger) { margin-inline: 0 auto; }
.width-auto.align-right :deep(.work-image-trigger) { margin-inline: auto 0; }

.width-25 :deep(.work-image-trigger),
.width-50 :deep(.work-image-trigger),
.width-75 :deep(.work-image-trigger),
.width-100 :deep(.work-image-trigger),
.width-25 :deep(.work-image-trigger img),
.width-50 :deep(.work-image-trigger img),
.width-75 :deep(.work-image-trigger img),
.width-100 :deep(.work-image-trigger img) { inline-size: 100%; }

.gallery .figure-images {
  --media-gap: .5rem;

  display: flex;
  flex-wrap: wrap;
  align-items: start;
  gap: var(--media-gap);
}

.gallery .figure-cell {
  inline-size: calc((100% - var(--row-gaps, 0) * var(--media-gap)) * var(--row-fraction, 1));
  min-inline-size: 0;
}

.width-auto:not(.gallery) .figure-cell:has(:deep(.work-image-frame)) { inline-size: min(36rem, 65cqi); }

figcaption {
  margin-block-start: .5rem;
  color: var(--color-muted);
  text-align: center;
  font-size: .875rem;
  line-height: 1.5;
  overflow-wrap: anywhere;
}
</style>
