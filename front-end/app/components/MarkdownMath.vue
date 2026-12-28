<script setup lang="ts">
import katex from 'katex'

const props = defineProps<{ source: string, block?: boolean }>()
const output = useTemplateRef('output')
const rendered = ref(false)
watch([output, () => props.source, () => props.block], ([element, source, block]) => {
  if (!element) return
  rendered.value = false
  element.replaceChildren()
  if (source.length > 2000) return
  try {
    katex.render(source, element, {
      output: 'mathml', displayMode: block, trust: false, strict: 'error', throwOnError: true,
      maxExpand: 100, maxSize: 10,
    })
    rendered.value = true
  } catch { /* Unsupported expressions remain readable as literal math source. */ }
}, { flush: 'post' })
</script>

<template>
  <component :is="block ? 'div' : 'span'" class="markdown-math">
    <span ref="output" />
    <code v-if="!rendered">{{ source }}</code>
  </component>
</template>

<style scoped>
div.markdown-math { overflow-x: auto; }
</style>
