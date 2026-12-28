<script setup lang="ts">
import { subscribeInviteeThumbnail } from '~/utils/work-markdown-media'

const props = defineProps<{ url: string }>()
const { state, resuming } = useSession()
const source = shallowRef<string>()
onMounted(() => {
  watch([() => props.url, () => state.value.status === 'authenticated' && !resuming.value ? state.value.user.sub : null],
    ([url, subject], _, cleanup) => {
      source.value = undefined
      if (!subject) return
      cleanup(subscribeInviteeThumbnail(subject, url, (result) => { source.value = result.state === 'ready' ? result.src : undefined }))
    }, { immediate: true, flush: 'sync' })
})
</script>

<template>
  <img v-if="source" :src="source" alt="" class="invitee-cover" decoding="async" />
</template>

<style scoped>
.invitee-cover {
  display: block;
  width: min(100%, 15rem);
  aspect-ratio: 16 / 9;
  object-fit: cover;
}
</style>
