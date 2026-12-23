<script setup lang="ts">
const props = defineProps<{ label: string, workId?: string, disabled?: boolean, readonly?: boolean }>()
const text = defineModel<string>({ required: true })
const preview = ref(false)
const input = useTemplateRef('input')
const tools = [
  { title: '标题', before: '## ', after: '' },
  { title: '加粗', before: '**', after: '**' },
  { title: '列表', before: '- ', after: '' },
  { title: '引用', before: '> ', after: '' },
  { title: '链接', before: '[', after: '](https://)' },
  { title: '代码', before: '`', after: '`' },
]
async function format(before: string, after: string) {
  const field = input.value
  if (!field || props.disabled || props.readonly) return
  const { selectionStart: start, selectionEnd: end } = field
  const prefix = !after && start && text.value[start - 1] !== '\n' ? '\n' + before : before
  text.value = text.value.slice(0, start) + prefix + text.value.slice(start, end) + after + text.value.slice(end)
  await nextTick()
  field.focus()
  field.setSelectionRange(start + prefix.length, end + prefix.length)
}
</script>

<template>
  <div class="editor">
    <div class="editor-bar">
      <strong>{{ label }}</strong>
      <button v-for="tool in tools" :key="tool.title" type="button" :disabled="disabled || readonly || preview" @click="format(tool.before, tool.after)">{{ tool.title }}</button>
      <button type="button" :aria-pressed="preview" @click="preview = !preview">{{ preview ? '编辑' : '预览' }}</button>
    </div>
    <ContentMarkdown v-if="preview" :source="text" :work-id="workId" />
    <textarea v-else ref="input" v-model="text" :aria-label="label" rows="8" :disabled="disabled" :readonly="readonly" placeholder="支持 Markdown 格式" />
  </div>
</template>

<style scoped>
.editor {
  width: 100%;
  min-width: 0;
  margin-block: 1rem;
  border: 1px solid var(--color-border);
  border-radius: 12px;
  background: white;
}

.editor-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  padding: 0.3rem 0.5rem;
  gap: 0.25rem;
  background: var(--color-soft);
  border-radius: 12px 12px 0 0;
}
.editor-bar strong { padding-inline: 0.5rem; }

.editor-bar button {
  border: 0;
  background: transparent;
  color: var(--color-primary-hover);
  font-size: 0.875rem;
  border-radius: 6px;
  padding: 0.45rem;
  min-height: 40px;
}
.editor-bar button:last-child { margin-left: auto; }
.editor-bar button:hover, .editor-bar button[aria-pressed='true'] { background: white; }

.editor textarea, .editor .content-markdown {
  display: block;
  padding: 1rem;
  width: 100%;
  font: inherit;
  border: 0;
  min-height: 12rem;
  resize: vertical;
  border-radius: 0 0 12px 12px;
}
</style>
