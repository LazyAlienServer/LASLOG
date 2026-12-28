<script setup lang="ts">
import { imageAlignments, imageSizes, markdownImageLayout, parseContentMarkdown, parseLayoutSelection, validMediaCaption } from '~/utils/content-markdown'
import type { ImageAlignment, ImageSize, MarkdownImage, ProjectMediaDocument } from '~/utils/content-markdown'

const props = defineProps<{ source: string, workId?: string, projectId?: string, mediaDocument?: ProjectMediaDocument, selection: () => { start: number, end: number } | undefined }>()
const emit = defineEmits<{ replace: [start: number, end: number, value: string] }>()
const mode = ref<'images' | 'anchor'>()
const error = ref('')
const rows = ref<(MarkdownImage & { key: number })[]>([])
const columns = ref<1 | 2 | 3>(1)
const alignment = ref<ImageAlignment>('center')
const size = ref<ImageSize>('auto')
const caption = ref('')
const anchor = ref('')
const panel = useTemplateRef('panel')
const placement = { left: '左对齐', center: '居中', right: '右对齐' }
let range: { start: number, end: number } | undefined
let snapshot = ''
const dragged = ref<number | null>(null)
const warnings = computed(() => mode.value === 'anchor' ? parseContentMarkdown(props.source).warnings : [])

async function open(target: 'images' | 'anchor') {
  error.value = ''
  snapshot = props.source
  range = props.selection()
  mode.value = target
  rows.value = []
  anchor.value = ''
  if (range) {
    if (target === 'images') {
      const layout = parseLayoutSelection(snapshot.slice(range.start, range.end), props.workId, props.mediaDocument ?? props.projectId)
      if (layout) {
        rows.value = layout.images.map((image, key) => ({ ...image, key }))
        columns.value = layout.columns
        alignment.value = layout.align
        size.value = layout.size
        caption.value = layout.caption
      }
    } else {
      const line = snapshot.slice(0, range.start).split('\n').length - 1
      anchor.value = parseContentMarkdown(snapshot).headings.find(heading => heading.start === line)?.marker ?? ''
    }
  }
  await nextTick()
  panel.value?.focus()
}

function applyMedia(split = false) {
  if (!range || !rows.value.length) return
  if (props.source !== snapshot) { error.value = '正文已变化，请重新选择图片。'; return }
  if (!split && !validMediaCaption(caption.value.trim())) { error.value = '图注须为最多 300 字的单行文字。'; return }
  const value = markdownImageLayout({ columns: columns.value, align: alignment.value, size: size.value, caption: caption.value.trim(), images: rows.value }, split)
  const before = snapshot.slice(0, range.start), after = snapshot.slice(range.end)
  const lead = before && !before.endsWith('\n\n') ? before.endsWith('\n') ? '\n' : '\n\n' : ''
  const tail = after && !after.startsWith('\n\n') ? after.startsWith('\n') ? '\n' : '\n\n' : ''
  emit('replace', range.start, range.end, lead + value + tail)
  mode.value = undefined
}

function move(from: number, to: number) {
  if (from === to || to < 0 || to >= rows.value.length) return
  const [row] = rows.value.splice(from, 1)
  rows.value.splice(to, 0, row!)
}

function applyAnchor() {
  if (!range) return
  if (props.source !== snapshot) { error.value = '正文已变化，请重新选择标题。'; return }
  const start = snapshot.lastIndexOf('\n', range.start - 1) + 1
  const next = snapshot.indexOf('\n', range.start)
  const end = next < 0 ? snapshot.length : next
  const line = snapshot.slice(0, start).split('\n').length - 1
  const heading = parseContentMarkdown(snapshot).headings.find(item => item.start === line)
  const old = snapshot.slice(start, end)
  if (!heading || !/^ {0,3}#{1,3}[ \t]/.test(old)) { error.value = '请把光标放在以 #、## 或 ### 开头的标题行。'; return }
  const id = anchor.value.trim()
  if (id && !/^[a-z][a-z0-9_-]{0,63}$/.test(id)) { error.value = '标识须以小写英文字母开头，最多 64 字，可用数字、短横线、下划线。'; return }
  const title = old.trimEnd().replace(/[ \t]+#+$/, '').replace(heading.marker !== undefined ? /(?:^|\s)\{#[^{}]*\}$/ : /$^/, '')
  const value = title + (id ? ` {#${id}}` : '')
  if (id) {
    const candidate = parseContentMarkdown(snapshot.slice(0, start) + value + snapshot.slice(end))
    if (candidate.warnings.some(warning => warning.line === line + 1 && warning.type === 'invalid')) {
      error.value = '这个固定章节标识为系统保留，无法使用。'; return
    }
    if (candidate.headings.some(item => item.start !== line && item.marker === id)) {
      error.value = '这个固定章节标识已在正文中使用。'; return
    }
  }
  emit('replace', start, end, value)
  mode.value = undefined
}
</script>

<template>
  <div class="markdown-tools">
    <div class="tool-launchers">
      <button class="button secondary" type="button" :aria-expanded="mode === 'images'" @click="open('images')">图片排版</button>
      <button class="button secondary" type="button" :aria-expanded="mode === 'anchor'" @click="open('anchor')">章节标识</button>
    </div>
    <section v-if="mode" ref="panel" class="tool-panel" tabindex="-1" :aria-label="mode === 'images' ? '图片排版' : '章节标识'">
      <template v-if="mode === 'images'">
        <p v-if="!rows.length">先在正文选中一个或多个完整图片行，或选中整个已排版的图片块，再打开图片排版。</p>
        <template v-else>
          <div class="tool-fields">
            <label v-if="rows.length > 1">列数 <select v-model="columns"><option :value="2">双列</option><option :value="3">三列</option></select></label>
            <template v-else>
              <label>对齐方式 <select v-model="alignment"><option v-for="option in imageAlignments" :key="option" :value="option">{{ placement[option] }}</option></select></label>
              <label>正文宽度 <select v-model="size"><option v-for="option in imageSizes" :key="option" :value="option">{{ option === 'auto' ? '自动' : `${option}%` }}</option></select></label>
            </template>
            <label class="tool-caption">图注（选填）<input v-model="caption" maxlength="300" placeholder="说明画面；与替代文字分开" /></label>
          </div>
          <ol class="tool-order">
            <li v-for="(row, index) in rows" :key="row.key" @dragover.prevent @drop.prevent="dragged !== null && move(dragged, index); dragged = null">
              <span v-if="rows.length > 1" class="drag-image" draggable="true" aria-hidden="true" @dragstart="dragged = index; $event.dataTransfer?.setData('text/plain', String(index))" @dragend="dragged = null">⋮⋮</span>
              <label>第 {{ index + 1 }} 张的替代文字 <input v-model="row.alt" /></label>
              <button v-if="rows.length > 1" class="button secondary" type="button" :aria-label="`上移第 ${index + 1} 张`" :disabled="!index" @click="move(index, index - 1)">上移</button>
              <button v-if="rows.length > 1" class="button secondary" type="button" :aria-label="`下移第 ${index + 1} 张`" :disabled="index === rows.length - 1" @click="move(index, index + 1)">下移</button>
            </li>
          </ol>
        </template>
      </template>
      <template v-else>
        <p>把光标放在一级至三级标题行。留空可恢复自动标识。</p>
        <label>固定章节标识 <input v-model="anchor" maxlength="64" placeholder="materials" /></label>
        <ul v-if="warnings.length" aria-label="章节标识提示">
          <li v-for="warning in warnings" :key="warning.line">第 {{ warning.line }} 行：{{ warning.type === 'duplicate' ? '固定标识重复' : '固定标识无效' }}</li>
        </ul>
      </template>
      <p v-if="error" role="alert">{{ error }}</p>
      <div class="tool-actions">
        <button v-if="mode === 'anchor'" class="button primary" type="button" @click="applyAnchor">应用标识</button>
        <button v-if="mode === 'images' && rows.length" class="button primary" type="button" @click="applyMedia()">应用图片排版</button>
        <button v-if="mode === 'images' && rows.length > 1" class="button secondary" type="button" @click="applyMedia(true)">解除组合</button>
        <button class="button secondary" type="button" @click="mode = undefined">关闭工具</button>
      </div>
    </section>
  </div>
</template>

<style scoped>
.markdown-tools {
  padding: .5rem;
  border-block-end: 1px solid var(--color-border);
}
.tool-panel { padding: .75rem .5rem .25rem; }
.tool-panel p { margin-block: 0 .5rem; }

.tool-launchers, .tool-actions, .tool-fields {
  display: flex;
  flex-wrap: wrap;
  gap: .5rem;
}

.tool-panel label {
  display: grid;
  gap: .25rem;
  min-inline-size: 0;
}
.tool-caption { flex: 1 1 12rem; }
.tool-panel :is(input, select, button), .tool-launchers button { min-block-size: 44px; }
.tool-panel input { inline-size: 100%; }

.tool-order {
  display: grid;
  gap: .5rem;
  margin-block: .75rem;
  padding: 0;
  list-style: none;
}

.tool-order li {
  display: flex;
  flex-wrap: wrap;
  align-items: end;
  gap: .5rem;
}

.tool-order label { flex: 1 1 10rem; }

.drag-image {
  min-block-size: 44px;
  padding: .25rem;
  cursor: grab;
  font-size: 1.4rem;
}
</style>
