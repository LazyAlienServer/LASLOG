<script setup lang="ts">
import { h } from 'vue'
import type { CodeLanguage, CodeSpan } from '~/utils/markdown-code-highlight'

const props = defineProps<{ source: string, language: CodeLanguage }>()
const spans = shallowRef<CodeSpan[]>()
watch([() => props.source, () => props.language], ([source, language], _, cleanup) => {
  spans.value = undefined
  let stale = false
  cleanup(() => { stale = true })
  void import('~/utils/markdown-code-highlight').then(({ highlightCode }) => highlightCode(source, language)).then((result) => {
    if (!stale) spans.value = result
  }, () => { /* Plain source remains visible if a grammar cannot load. */ })
}, { immediate: true })

// Keep code text exact, including whitespace between highlighted tokens.
const Code = () => h('pre', h('code', spans.value?.map(({ text, style }) => style ? h('span', { class: style }, text) : text) ?? props.source))
</script>

<template>
  <Code />
</template>
