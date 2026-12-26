<script setup lang="ts">
import { defaultDraftImageBudget, draftImageLimit, draftImageMarkdown, referencedDraftImages } from '~/utils/draft-images'
import type { DraftImageBudget } from '~/utils/draft-images'
import type { DraftImage } from '~/utils/content-draft-store'
import { markdownLink } from '~/utils/content-markdown'
import { needsLiteralSource, sourceEdit } from '~/utils/markdown-authoring'
import type { EditorCommand, EditorMode, EditorRange, MarkdownSurface } from '~/utils/markdown-authoring'

import type { ProjectMediaDocument } from '~/utils/content-markdown'

const props = defineProps<{ label: string, workId?: string, projectId?: string, mediaDocument?: ProjectMediaDocument, disabled?: boolean, readonly?: boolean, localImages?: DraftImage[], imageBudget?: DraftImageBudget | null, saving?: boolean, savedVersion?: string }>()
const text = defineModel<string>({ required: true })
const emit = defineEmits<{ images: [images: DraftImage[]] }>()
const mode = ref<EditorMode>(needsLiteralSource(text.value) ? 'source' : 'visual')
const preview = computed(() => mode.value === 'preview')
const root = useTemplateRef('surfaceRoot')
const input = useTemplateRef('input')
const surface = shallowRef<MarkdownSurface>()
const modeError = ref(false)
const visualError = ref(false)
const literal = computed(() => needsLiteralSource(text.value))
const locked = computed(() => !!(props.disabled || props.readonly))
const selected = shallowRef<DOMRect | null>(null)
const fullscreen = ref(false)
const menu = ref<'insert' | 'link'>()
const menuRoot = useTemplateRef('menuRoot')
const linkInput = ref('')
const linkError = ref('')
const imagePicker = useTemplateRef('imagePicker')
const previewImages = shallowRef<ReadonlyMap<string, string>>()
const previewBlobs = new Map<string, { blob: Blob, url: string }>()
const mayInsert = computed(() => props.localImages !== undefined && props.imageBudget !== null && !locked.value && !preview.value && !props.saving)
const kept = computed(() => referencedDraftImages({ body: text.value }, props.localImages ?? []))
const imageRoom = computed(() => {
  const budget = props.imageBudget ?? defaultDraftImageBudget
  let cloud = budget.remainingBytes, local = draftImageLimit, slots = budget.remainingImages
  for (const image of kept.value) {
    if (!image.fileId) {
      cloud -= image.blob.size
      if (slots !== undefined) slots--
    }
    local -= image.blob.size
  }
  return {
    perImageBytes: budget.perImageBytes,
    remainingBytes: Math.max(0, Math.min(cloud, local)),
    remainingImages: slots === undefined ? undefined : Math.max(0, slots),
  }
})

function openMenu(kind: 'insert' | 'link') {
  if (!menu.value) surface.value?.holdSelection(true)
  menu.value = kind
  linkError.value = ''
  if (kind === 'link') linkInput.value = ''
  void nextTick(() => menuRoot.value?.querySelector<HTMLElement>(kind === 'link' ? 'input' : 'button')?.focus())
}

function chooseMode(value: EditorMode) {
  if (value === 'visual' && literal.value) return
  if (value === 'visual') visualError.value = false
  if (value === mode.value) return
  selected.value = null
  menu.value = undefined
  modeError.value = false
  mode.value = value
}

watch([mode, root], async ([kind, host], _, cleanup) => {
  if (kind === 'preview' || !host) return
  let cancelled = false
  let ready: MarkdownSurface | undefined
  cleanup(() => {
    cancelled = true
    surface.value = undefined
    if (ready) void ready.destroy()
  })
  const hooks = {
    change: (value: string) => { if (!cancelled && !locked.value) text.value = value },
    literal: (value: string) => {
      if (cancelled || locked.value) return
      chooseMode('source')
      text.value = value
    },
    selection: (rect: DOMRect | null) => { if (!cancelled) selected.value = rect },
    slash: () => { if (!cancelled && !locked.value) openMenu('insert') },
  }
  try {
    const originalText = text.value
    // These client-only engines load only when the user opens the corresponding editing mode.
    if (kind === 'visual') {
      const { mountVisual } = await import('~/utils/markdown-visual.client')
      if (cancelled) return
      ready = await mountVisual(host, originalText, props.label, locked.value, hooks)
    } else {
      const { mountSource } = await import('~/utils/markdown-source.client')
      if (cancelled) return
      ready = mountSource(host, originalText, props.label, locked.value, hooks)
    }
    if (cancelled) { void ready.destroy(); return }
    surface.value = ready
    ready.readonly(locked.value)
    if (text.value !== originalText) ready.write(text.value)
  } catch {
    if (cancelled) return
    if (kind === 'visual') {
      visualError.value = true
      chooseMode('source')
    } else modeError.value = true
  }
}, { flush: 'post' })

watch(text, (value) => {
  if (mode.value === 'visual' && needsLiteralSource(value)) chooseMode('source')
  else surface.value?.write(value)
})
watch(locked, (value) => {
  surface.value?.readonly(value)
  if (value) { selected.value = null; menu.value = undefined }
})

watch(() => props.savedVersion, () => {
  if (preview.value) chooseMode(literal.value ? 'source' : 'visual')
})
watch([preview, () => props.localImages, () => props.saving, text], () => {
  if (!preview.value || props.saving || !props.localImages) {
    for (const { url } of previewBlobs.values()) URL.revokeObjectURL(url)
    previewBlobs.clear()
    previewImages.value = undefined
    return
  }
  const retained = new Map(kept.value.map(image => [image.id, image.blob]))
  let changed = false
  for (const [id, current] of previewBlobs) {
    if (retained.get(id) === current.blob) continue
    URL.revokeObjectURL(current.url)
    previewBlobs.delete(id)
    changed = true
  }
  for (const [id, blob] of retained) {
    if (previewBlobs.has(id)) continue
    previewBlobs.set(id, { blob, url: URL.createObjectURL(blob) })
    changed = true
  }
  if (changed) previewImages.value = new Map(Array.from(previewBlobs, ([id, { url }]) => [id, url]))
})
onBeforeUnmount(() => {
  for (const { url } of previewBlobs.values()) URL.revokeObjectURL(url)
})
function transferImages(event: ClipboardEvent | DragEvent) {
  if (!mayInsert.value) return
  imagePicker.value?.transfer(event)
  if (event.defaultPrevented) event.stopPropagation()
}
function addImages(files: File[]) {
  if (!mayInsert.value) return
  const next = files.map(file => ({ id: crypto.randomUUID(), name: file.name, blob: file }))
  const current = kept.value
  const markdown = `\n\n${next.map(draftImageMarkdown).join('\n\n')}\n\n`
  if (mode.value === 'visual' && surface.value?.insertLiteral) {
    // Make the same edit as typed Markdown without serializing the visual DOM.
    if (!surface.value.insertLiteral(markdown)) return
  } else {
    const offset = selectedRange()?.end ?? text.value.length
    if (mode.value === 'visual') chooseMode('source')
    void replaceRange(offset, offset, markdown, { start: offset + markdown.length, end: offset + markdown.length })
  }
  emit('images', [...current, ...next])
}
const tools: { title: string, command: EditorCommand }[] = [
  { title: '撤销', command: 'undo' }, { title: '重做', command: 'redo' },
  { title: '标题', command: 'heading' }, { title: '加粗', command: 'bold' },
  { title: '斜体', command: 'italic' }, { title: '删除线', command: 'strike' },
]
const insertTools: { title: string, command: EditorCommand }[] = [
  { title: '链接', command: 'link' }, { title: '无序列表', command: 'list' }, { title: '有序列表', command: 'ordered' },
  { title: '引用', command: 'quote' }, { title: '行内代码', command: 'code' }, { title: '代码块', command: 'block' },
  { title: '表格', command: 'table' }, { title: '分割线', command: 'rule' },
]
const extensions = [
  { title: '数学公式（源码）', value: '$$\nx^2\n$$' },
  { title: '流程图（源码）', value: '```mermaid\nflowchart TD\nA[开始] --> B[结束]\n```' },
  { title: '时序图（源码）', value: '```mermaid\nsequenceDiagram\nA->>B: 请求\nB-->>A: 响应\n```' },
  { title: '脚注（源码）', value: '注释标记[^note]\n\n[^note]: 脚注内容' },
  { title: '提示块（源码）', value: ':::note\n补充说明\n:::' },
  { title: '折叠块（源码）', value: ':::details 查看详情\n详情内容\n:::' },
]

async function format(action: EditorCommand, url?: string) {
  if (locked.value || preview.value) return
  if (action === 'link' && !url) { openMenu('link'); return }
  menu.value = undefined
  if (surface.value) { surface.value.command(action, url); return }
  const range = selectedRange()
  const edit = range && sourceEdit(text.value, range, action, url)
  if (edit) await replaceRange(edit.range.start, edit.range.end, edit.value, edit.select)
}
function insertLink() {
  const href = markdownLink(linkInput.value.trim())
  if (!href || /[<>\s]/.test(href)) { linkError.value = '请输入安全的 HTTPS 链接、站内链接或章节链接。'; return }
  void format('link', href)
}
function closeMenu(focus = true) {
  menu.value = undefined
  surface.value?.holdSelection(false)
  if (focus) surface.value?.focus()
}
function menuKeys(event: KeyboardEvent) {
  if (event.key === 'Escape') { closeMenu(); event.stopPropagation(); return }
  if (event.key !== 'ArrowDown' && event.key !== 'ArrowUp') return
  const buttons = Array.from(menuRoot.value?.querySelectorAll('button') ?? [])
  const index = buttons.indexOf(document.activeElement as HTMLButtonElement)
  if (menu.value !== 'insert' || !buttons.length) return
  event.preventDefault()
  buttons[(index + buttons.length + (event.key === 'ArrowDown' ? 1 : -1)) % buttons.length]?.focus()
}
function leaveFullscreen() {
  fullscreen.value = false
  surface.value?.focus()
}

// The future resource picker can insert an already authorized directive without teaching this editor to fetch resource data.
async function insertMarkdown(value: string) {
  if (locked.value || preview.value) return false
  const range = selectedRange() ?? { start: text.value.length, end: text.value.length }
  menu.value = undefined
  if (mode.value === 'visual' && surface.value?.insertLiteral) return surface.value.insertLiteral(`\n\n${value}\n\n`)
  if (mode.value === 'visual') chooseMode('source')
  await replaceRange(range.start, range.end, `\n\n${value}\n\n`)
  return true
}
defineExpose({ insertMarkdown })

function selectedRange() {
  const field = input.value
  return surface.value?.range?.() ?? (field ? { start: field.selectionStart, end: field.selectionEnd } : undefined)
}

async function replaceRange(start: number, end: number, value: string, selection?: EditorRange) {
  if (locked.value || preview.value) return
  if (mode.value === 'source' && surface.value?.replace) {
    surface.value.replace({ start, end }, value, selection)
    return
  }
  text.value = text.value.slice(0, start) + value + text.value.slice(end)
  await nextTick()
  const field = input.value
  if (field) {
    field.focus()
    field.setSelectionRange(selection?.start ?? start, selection?.end ?? start + value.length)
  }
}
</script>

<template>
  <div class="editor" :class="{ 'editor-fullscreen': fullscreen }" @keydown.esc="fullscreen && !menu && leaveFullscreen()">
    <div class="editor-bar" role="group" :aria-label="`${label}编辑工具`">
      <strong>{{ label }}</strong>
      <button v-for="tool in tools" :key="tool.command" type="button" :disabled="locked || preview" @mousedown.prevent @click="format(tool.command)">{{ tool.title }}</button>
      <button type="button" :aria-expanded="menu === 'insert'" :disabled="locked || preview" @mousedown.prevent @click="menu === 'insert' ? closeMenu() : openMenu('insert')">插入</button>
      <button v-if="localImages" type="button" :disabled="!mayInsert" @click="imagePicker?.open()">插入本地图片</button>
      <button type="button" :aria-pressed="fullscreen" @click="fullscreen = !fullscreen">{{ fullscreen ? '退出全屏' : '全屏' }}</button>
      <div class="editor-modes" role="group" aria-label="编辑模式">
        <button type="button" :aria-pressed="mode === 'visual'" :disabled="literal" @click="chooseMode('visual')">可视化</button>
        <button type="button" :aria-pressed="mode === 'source'" @click="chooseMode('source')">源码</button>
        <button type="button" :aria-pressed="preview" @click="chooseMode('preview')">预览</button>
      </div>
    </div>
    <div v-if="menu" ref="menuRoot" class="editor-menu" :aria-label="menu === 'insert' ? '插入到正文' : '添加链接'" @keydown="menuKeys">
      <template v-if="menu === 'insert'">
        <button v-for="tool in insertTools" :key="tool.command" class="button secondary" type="button" @click="format(tool.command)">{{ tool.title }}</button>
        <button v-for="tool in extensions" :key="tool.title" class="button secondary" type="button" @click="insertMarkdown(tool.value)">{{ tool.title }}</button>
        <button class="button secondary" type="button" @click="insertMarkdown('/')">插入 /</button>
      </template>
      <template v-else>
        <label>链接地址 <input v-model="linkInput" type="text" placeholder="https://…" @keydown.enter.prevent="insertLink" /></label>
        <button class="button secondary" type="button" @click="insertLink">应用链接</button>
        <span v-if="linkError" role="alert">{{ linkError }}</span>
      </template>
      <button class="button secondary" type="button" @click="closeMenu()">关闭插入工具</button>
    </div>
    <p v-if="literal && !preview" class="editor-mode-note">此文档包含仅在源码中编辑的扩展语法；切换预览可查看，源码不会被转换。</p>
    <p v-else-if="visualError && mode === 'source'" class="editor-mode-note" role="status">可视化编辑器无法载入，已切换到源码，正文未改变。</p>
    <p v-if="preview && !saving && previewImages?.size" class="editor-image-status">本地图片 · 未同步云端</p>
    <ContentMarkdown v-if="preview && !saving" :source="text" :work-id="locked ? undefined : workId" :project-id="locked ? undefined : projectId" :media-document="locked ? undefined : mediaDocument" :draft-images="previewImages" preview />
    <template v-else-if="!preview">
      <ContentMarkdownTools v-if="mode === 'source' && !locked" :source="text" :work-id="workId" :project-id="projectId" :media-document="mediaDocument" :selection="selectedRange" @replace="replaceRange" />
      <p v-if="modeError" class="editor-mode-note" role="status">源码编辑器无法载入，已保留纯文本编辑。</p>
      <textarea v-if="modeError" ref="input" v-model="text" :aria-label="label" rows="8" :disabled="disabled" :readonly="readonly" @paste="transferImages" @drop="transferImages" @dragover="mayInsert && $event.dataTransfer?.types.includes('Files') && $event.preventDefault()" />
      <div
        v-else :key="mode" ref="surfaceRoot" class="editor-surface" :aria-busy="!surface"
        @paste.capture="transferImages" @drop.capture="transferImages" @dragover="mayInsert && $event.dataTransfer?.types.includes('Files') && $event.preventDefault()"
      />
      <div
        v-if="selected && !locked && !menu" class="editor-floating" role="group" aria-label="选中文字的格式"
        :style="{ left: `${Math.max(8, Math.min(selected.left, 0.55 * (root?.ownerDocument.defaultView?.innerWidth ?? 0)))}px`, top: `${Math.max(0, selected.top - 52)}px` }"
      >
        <button v-for="tool in tools.slice(3)" :key="tool.command" class="button secondary" type="button" @mousedown.prevent @click="format(tool.command)">{{ tool.title }}</button>
      </div>
    </template>
    <p v-if="localImages && imageBudget === null && !preview" class="editor-image-status" role="status">无法确认当前图片容量，暂不可插入新图片。</p>
    <ContentImagePicker v-if="localImages" ref="imagePicker" :label="`${label}本地图片`" :enabled="mayInsert" :budget="imageRoom" local @confirm="addImages" />
  </div>
</template>

<style scoped>
.editor {
  width: 100%;
  min-width: 0;
  margin-block: 1rem;
  border: 1px solid var(--color-border);
  border-radius: 12px;
  background: var(--color-surface);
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
  min-height: 44px;
}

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

.editor-image-status { padding: .5rem .75rem 0; }

.editor-modes {
  display: flex;
  flex-wrap: wrap;
  gap: .15rem;
  margin-inline-start: auto;
}

.editor-menu {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: .5rem;
  padding: .75rem;
  border-block-end: 1px solid var(--color-border);
}

.editor-menu button, .editor-floating button { min-block-size: 44px; }
.editor-bar button:hover, .editor-bar button[aria-pressed='true'] { background: var(--color-surface); }
.editor-mode-note { padding: .5rem .75rem; }

.editor-surface { min-block-size: 10rem; }

.editor-surface :deep(.milkdown) {
  --crepe-color-background: var(--color-surface);
  --crepe-color-on-background: var(--color-foreground);
  --crepe-color-surface: var(--color-soft);
  --crepe-color-surface-low: var(--color-soft);
  --crepe-color-on-surface: var(--color-foreground);
  --crepe-color-on-surface-variant: var(--color-muted);
  --crepe-color-outline: var(--color-border-control);
  --crepe-color-primary: var(--color-primary);

  background: var(--color-surface);
  color: var(--color-foreground);
}

.editor-surface :deep(.cm-content) {
  min-block-size: 10rem;
  font-size: .95rem;
}

.editor-surface :deep([class~='ProseMirror']) {
  min-block-size: 10rem;
  padding: 1rem;
  overflow-wrap: anywhere;
}

.editor-surface :deep(.author-image-token) {
  display: inline-block;
  padding: .2rem .5rem;
  border: 1px solid var(--color-border);
  border-radius: .4rem;
  background: var(--color-soft);
}

.editor-surface :deep(.author-link-token) {
  color: var(--color-primary-hover);
  text-decoration: underline;
}

.editor-floating {
  position: fixed;
  z-index: 20;
  display: flex;
  gap: .25rem;
  padding: .25rem;
  border: 1px solid var(--color-border);
  border-radius: .5rem;
  background: var(--color-surface);
}

.editor-fullscreen {
  position: fixed;
  z-index: 50;
  inset: 0;
  width: 100%;
  margin: 0;
  overflow: auto;
  overscroll-behavior: contain;
  border-radius: 0;
}

.editor-fullscreen .editor-bar {
  position: sticky;
  z-index: 10;
  inset-block-start: 0;
}
</style>
