<script setup lang="ts">
import { MergeView } from '@codemirror/merge'
import { EditorState } from '@codemirror/state'
import { EditorView } from '@codemirror/view'

const props = defineProps<{ mine: string, latest: string, latestLabel: string }>()
const host = useTemplateRef('host')
watch([host, () => props.mine, () => props.latest, () => props.latestLabel], ([parent, mine, latest, label], _, cleanup) => {
  if (!parent) return
  const config = (doc: string, name: string) => ({ doc, extensions: [
    EditorState.readOnly.of(true), EditorView.editable.of(false), EditorView.lineWrapping,
    EditorView.contentAttributes.of({ 'aria-label': name, 'aria-readonly': 'true', tabindex: '0', dir: 'auto' }),
  ] })
  const view = new MergeView({ parent, a: config(mine, '我的修改'), b: config(latest, label), gutter: true, highlightChanges: true, diffConfig: { scanLimit: 500 } })
  cleanup(() => view.destroy())
}, { flush: 'post' })
</script>

<template>
  <div ref="host" class="markdown-merge" aria-label="Markdown 原文差异" />
</template>

<style scoped>
.markdown-merge {
  max-block-size: 19rem;
  overflow: auto;
  border: 1px solid var(--color-border);
  border-radius: .5rem;
  background: var(--color-soft);
}

.markdown-merge :deep(.cm-content) { font-size: .9rem; }
.markdown-merge :deep([class~='cm-mergeViewEditor']) { min-inline-size: 0; }
.markdown-merge :deep([class~='cm-deletedChunk']) { background: var(--color-danger-soft); }
.markdown-merge :deep([class~='cm-insertedChunk']) { background: var(--color-success-soft); }
</style>
