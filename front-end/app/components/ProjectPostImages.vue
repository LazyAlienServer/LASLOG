<script setup lang="ts">
import { documentImagePath } from '~/utils/project-media'
import { postImageOwner } from '~/utils/project-post-media'
import { displayedImages } from '~/utils/work-markdown-media'
import type { ImageViewerEntry, WorkMediaScope } from '~/utils/work-markdown-media'

const props = defineProps<{ projectId: string, postId: string, imageIds: string[], sessionRef: string | null }>()
const session = useSession()
const gallery = useTemplateRef('gallery')
const owner = computed(() => postImageOwner(props.projectId, props.postId))
const scope = computed<WorkMediaScope | null>(() => props.sessionRef && session.state.value.status === 'authenticated' && !session.resuming.value
  ? { principal: `${session.state.value.user.sub}:${props.sessionRef}`, ...owner.value }
  : null)
const images = computed(() => props.imageIds.map((id, index) => ({ id, url: documentImagePath(owner.value, id), alt: `动态图片 ${index + 1}` })))
const registered = shallowReactive(new Map<HTMLElement, ImageViewerEntry>())
provide(displayedImages, registered)
const viewer = shallowRef<{ trigger: HTMLElement, initial: ImageViewerEntry, candidates: HTMLElement[] }>()
const visible = computed(() => viewer.value?.candidates.flatMap(trigger => {
  const entry = registered.get(trigger)
  return entry && trigger.getClientRects().length ? [entry] : []
}) ?? [])

function open(trigger: HTMLElement) {
  const initial = registered.get(trigger)
  if (!initial || !gallery.value) return
  const candidates = [...gallery.value.querySelectorAll<HTMLElement>('.work-image-trigger')]
    .filter(button => registered.has(button) && button.getClientRects().length)
  if (candidates.includes(trigger)) viewer.value = { trigger, initial, candidates }
}

async function close() {
  const trigger = viewer.value?.trigger
  viewer.value = undefined
  await nextTick()
  if (trigger?.isConnected) trigger.focus({ preventScroll: true })
  else gallery.value?.focus({ preventScroll: true })
}

watch([scope, () => props.imageIds], () => {
  if (viewer.value) void close()
}, { flush: 'sync' })
</script>

<template>
  <div v-if="scope && images.length">
    <ul ref="gallery" class="post-images" aria-label="动态图片" tabindex="-1">
      <li v-for="image in images" :key="image.id">
        <WorkMarkdownImage :image="image" :scope="scope" @open="open" />
      </li>
    </ul>
    <WorkMarkdownViewer v-if="viewer" :images="visible" :initial="viewer.initial" @close="close" />
  </div>
</template>

<style scoped>
.post-images {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 9rem), 1fr));
  gap: 8px;
  padding: 0;
  margin: 0;
  list-style: none;
}
</style>
