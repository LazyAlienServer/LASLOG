<script setup lang="ts">
import type { ResourceProjection } from '~/utils/resource-picker'

const props = defineProps<{ candidates: (signal: AbortSignal) => Promise<readonly ResourceProjection[]>, disabled?: boolean }>()
const selected = defineModel<string[]>({ required: true })
const people = shallowRef<readonly ResourceProjection[]>()
const failed = ref(false)
const request = new AbortController()
onMounted(async () => {
  try {
    const names = await props.candidates(request.signal)
    if (!request.signal.aborted) people.value = names
  } catch { if (!request.signal.aborted) failed.value = true }
})
onBeforeUnmount(() => request.abort())
</script>

<template>
  <fieldset v-if="people?.length" :disabled="disabled">
    <legend>发送提及通知（选填）</legend>
    <p>仅所选用户会在正式发布后收到通知。</p>
    <div v-for="person in people" :key="person.id"><label><input v-model="selected" type="checkbox" :value="person.id" /> {{ person.title }}</label></div>
  </fieldset>
  <p v-else-if="failed" role="status">暂时无法读取可通知的用户。仍可发布，不发送提及通知。</p>
  <p v-else-if="!people" role="status">正在核对可通知的用户…</p>
</template>
