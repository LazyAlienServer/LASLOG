<script setup lang="ts">
import { checkDraftImageSpace, draftImageAccept, draftImageLimit, draftImageMarkdown, prepareDraftImage, referencedDraftImages } from '~/utils/draft-images'
import type { PreparedDraftImage } from '~/utils/draft-images'
import type { DraftImage } from '~/utils/content-draft-store'

const props = defineProps<{ label: string, workId?: string, disabled?: boolean, readonly?: boolean, localImages?: DraftImage[] }>()
const text = defineModel<string>({ required: true })
const emit = defineEmits<{ images: [images: DraftImage[]] }>()
const preview = ref(false)
const input = useTemplateRef('input')
const picker = useTemplateRef('picker')
const imageError = ref('')
const preparing = ref(false)
const candidate = shallowRef<PreparedDraftImage[]>([])
const original = ref<number[]>([])
const previewImages = shallowRef<ReadonlyMap<string, string>>()
const previewBlobs = new Map<string, { blob: Blob, url: string }>()
const mayInsert = computed(() => props.localImages !== undefined && !props.disabled && !props.readonly && !preview.value)
let alive = true

watch([preview, () => props.localImages, text], () => {
  if (!preview.value || !props.localImages) {
    for (const { url } of previewBlobs.values()) URL.revokeObjectURL(url)
    previewBlobs.clear()
    previewImages.value = undefined
    return
  }
  const retained = new Map(referencedDraftImages({ body: text.value }, props.localImages).map(image => [image.id, image.blob]))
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
  alive = false
  for (const { url } of previewBlobs.values()) URL.revokeObjectURL(url)
})
async function chooseFiles(files: File[]) {
  if (!mayInsert.value || preparing.value || !files.length) return
  preparing.value = true; imageError.value = ''; candidate.value = []; original.value = []
  try {
    if (files.reduce((sum, file) => sum + file.size, 0) > draftImageLimit) throw new Error('单次选择的图片原文件总计不可超过 50 MB。')
    const ready: PreparedDraftImage[] = []
    for (const file of files) ready.push(await prepareDraftImage(file))
    if (alive && mayInsert.value) candidate.value = ready
  } catch (error) { if (alive) imageError.value = (error as Error).message }
  finally { if (alive) preparing.value = false }
}
function transferImages(event: ClipboardEvent | DragEvent) {
  if (!mayInsert.value) return
  const files = [...(('clipboardData' in event ? event.clipboardData : event.dataTransfer)?.files ?? [])]
  if (!files.length) return
  event.preventDefault()
  void chooseFiles(files)
}
function pickImages(event: Event) {
  const control = event.target as HTMLInputElement
  void chooseFiles([...(control.files ?? [])])
  control.value = ''
}
async function addImages() {
  if (!mayInsert.value || preparing.value || !candidate.value.length) return
  preparing.value = true; imageError.value = ''
  const files = candidate.value.map((pair, index) => original.value.includes(index) ? pair.original : pair.optimized)
  const bytes = files.reduce((sum, file) => sum + file.size, 0)
  try {
    const kept = referencedDraftImages({ body: text.value }, props.localImages ?? [])
    if (kept.reduce((sum, file) => sum + file.blob.size, bytes) > draftImageLimit) throw new Error('此篇新增本地图片总计不可超过 50 MB。')
    await checkDraftImageSpace(bytes)
    if (!alive || !mayInsert.value) return
    const next = files.map(file => ({ id: crypto.randomUUID(), name: file.name, blob: file }))
    const field = input.value
    const offset = field?.selectionEnd ?? text.value.length
    const markdown = next.map(draftImageMarkdown).join('\n\n')
    emit('images', [...kept, ...next])
    text.value = `${text.value.slice(0, offset)}\n\n${markdown}\n\n${text.value.slice(offset)}`
    candidate.value = []
    await nextTick()
    field?.focus()
    field?.setSelectionRange(offset + markdown.length + 4, offset + markdown.length + 4)
  } catch (error) { if (alive) imageError.value = (error as Error).message }
  finally { if (alive) preparing.value = false }
}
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

function selectedRange() {
  const field = input.value
  if (field) return { start: field.selectionStart, end: field.selectionEnd }
}

async function replaceRange(start: number, end: number, value: string) {
  const field = input.value
  if (!field || props.disabled || props.readonly || preview.value) return
  text.value = text.value.slice(0, start) + value + text.value.slice(end)
  await nextTick()
  field.focus()
  field.setSelectionRange(start, start + value.length)
}
</script>

<template>
  <div class="editor">
    <div class="editor-bar">
      <strong>{{ label }}</strong>
      <button v-for="tool in tools" :key="tool.title" type="button" :disabled="disabled || readonly || preview" @click="format(tool.before, tool.after)">{{ tool.title }}</button>
      <button v-if="localImages" type="button" :disabled="!mayInsert || preparing" @click="picker?.click()">插入本地图片</button>
      <input v-if="localImages" ref="picker" type="file" :accept="draftImageAccept" :aria-label="`${label}本地图片`" hidden multiple @change="pickImages" />
      <button type="button" :aria-pressed="preview" @click="preview = !preview">{{ preview ? '编辑' : '预览' }}</button>
    </div>
    <p v-if="preview && previewImages?.size" class="editor-image-status">本地图片 · 未同步云端</p>
    <ContentMarkdown v-if="preview" :source="text" :work-id="workId" :draft-images="previewImages" preview />
    <template v-else>
      <ContentMarkdownTools v-if="!disabled && !readonly" :source="text" :work-id="workId" :selection="selectedRange" @replace="replaceRange" />
      <textarea ref="input" v-model="text" :aria-label="label" rows="8" :disabled="disabled" :readonly="readonly" placeholder="支持 Markdown 格式" @paste="transferImages" @drop="transferImages" @dragover="mayInsert && $event.dataTransfer?.types.includes('Files') && $event.preventDefault()" />
    </template>
    <div v-if="localImages" class="editor-images">
      <p v-if="preparing" role="status">正在检查图片…</p>
      <p v-if="imageError" role="alert">{{ imageError }}</p>
      <fieldset v-if="candidate.length" :disabled="!mayInsert || preparing">
        <legend>检查图片大小，确认插入</legend>
        <label v-for="(pair, index) in candidate" :key="index">
          <input v-if="pair.optimized !== pair.original" v-model="original" type="checkbox" :value="index" />
          {{ pair.original.name }}：原图 {{ pair.original.size.toLocaleString() }} 字节 → {{ pair.optimized.size.toLocaleString() }} 字节
          {{ pair.optimized !== pair.original ? '（勾选使用原图）' : '（保留原图）' }}
        </label>
        <div class="actions">
          <button class="button primary" type="button" @click="addImages">确认插入图片</button>
          <button class="button secondary" type="button" @click="candidate = []">取消</button>
        </div>
      </fieldset>
    </div>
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
.editor-bar input[hidden] { display: none; }

.editor-bar button {
  border: 0;
  background: transparent;
  color: var(--color-primary-hover);
  font-size: 0.875rem;
  border-radius: 6px;
  padding: 0.45rem;
  min-height: 44px;
}
.editor-bar button:last-child { margin-left: auto; }
.editor-bar button:hover, .editor-bar button[aria-pressed='true'] { background: var(--color-surface); }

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

.editor-images, .editor-image-status { padding-inline: .75rem; }

.editor-images fieldset {
  display: grid;
  gap: .5rem;
  min-width: 0;
}
.editor-images label { overflow-wrap: anywhere; }
.editor-image-status { padding-block-start: .5rem; }
</style>
