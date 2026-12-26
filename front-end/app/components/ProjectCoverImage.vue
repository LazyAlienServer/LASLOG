<script setup lang="ts">
import { projectImagePath } from '~/utils/project-media'
import { observeWorkMedia, subscribeWorkMedia } from '~/utils/work-markdown-media'

const props = defineProps<{ projectId: string, imageId: string, principal: string, thumbnail?: boolean }>()
const frame = useTemplateRef('frame')
const nearby = ref(false)
const src = ref('')
watchEffect((cleanup) => {
  if (frame.value && !nearby.value) cleanup(observeWorkMedia(frame.value, () => { nearby.value = true }))
})
watch([() => props.projectId, () => props.imageId, () => props.principal, () => props.thumbnail, nearby], ([projectId, imageId, principal, thumbnail, visible], _, cleanup) => {
  src.value = ''
  if (principal && visible) cleanup(subscribeWorkMedia({ projectId, principal, purpose: 'cover', thumbnail }, projectImagePath(projectId, 'cover', imageId), 'preview', (result) => {
    src.value = result.state === 'ready' ? result.src : ''
  }))
}, { flush: 'sync' })
</script>

<template>
  <div ref="frame" class="project-cover" :class="{ thumbnail }">
    <img v-if="src" :src="src" alt="项目封面" decoding="async" @error="src = ''" />
  </div>
</template>

<style scoped>
.project-cover { inline-size: min(100%, 38rem); }
.project-cover.thumbnail { inline-size: min(100%, 10rem); }

.project-cover img {
  display: block;
  inline-size: 100%;
  aspect-ratio: 16 / 9;
  border-radius: .5rem;
  object-fit: cover;
}
</style>
