<script setup lang="ts">
import { adjustDraftImage, checkDraftImageSpace, draftImageAccept, prepareDraftImage } from '~/utils/draft-images'
import type { DraftImageBudget, DraftImageOutput, PreparedDraftImage } from '~/utils/draft-images'

const props = defineProps<{ label: string, enabled: boolean, budget: DraftImageBudget, single?: boolean, local?: boolean, confirmLabel?: string }>()
const emit = defineEmits<{ confirm: [files: File[]] }>()
const picker = useTemplateRef('picker')
const error = ref('')
const busy = ref(false)
type Candidate = { id: number, source: File, image?: PreparedDraftImage, useSource: boolean, adjusted?: DraftImageOutput, quality: number, edge: number, error?: string }
const candidates = ref<Candidate[]>([])
const comparison = ref<number>()
const previews = shallowRef<{ before: string, after: string }>()
let generation = 0

const selected = computed(() => candidates.value.map(row => row.useSource ? row.image?.original : row.adjusted ?? row.image?.optimized))
const bytes = computed(() => selected.value.reduce((sum, output) => sum + (output?.file.size ?? 0), 0))
const slots = computed(() => props.single ? Math.min(1, props.budget.remainingImages ?? 1) : props.budget.remainingImages)
const overCount = computed(() => slots.value !== undefined && candidates.value.length > slots.value)
const overBytes = computed(() => bytes.value > props.budget.remainingBytes || selected.value.some(output => output && output.file.size > props.budget.perImageBytes))
const blocked = computed(() => overCount.value || overBytes.value || selected.value.some(output => !output))

function cancel() {
  generation++
  comparison.value = undefined; candidates.value = []; error.value = ''
}
function open() {
  if (props.enabled && !busy.value) picker.value?.click()
}
function choose(files: File[]) {
  if (!props.enabled || busy.value || !files.length) return
  cancel()
  candidates.value = files.map((source, id) => ({ id, source, useSource: false, quality: 85, edge: 0 }))
  void prepare()
}
async function prepare() {
  if (!props.enabled || busy.value || overCount.value || !candidates.value.some(row => !row.image && !row.error)) return
  const stamp = generation
  busy.value = true
  try {
    for (const row of candidates.value) {
      if (row.image || row.error) continue
      try {
        const image = await prepareDraftImage(row.source)
        if (stamp !== generation) return
        row.image = image
        row.edge = Math.max(image.original.width, image.original.height)
      } catch (failure) {
        if (stamp !== generation) return
        row.error = (failure as Error).message
      }
      if (overCount.value) return
    }
  } finally { busy.value = false }
}
function remove(index: number) {
  if (!props.enabled || busy.value) return
  if (comparison.value === candidates.value[index]!.id) comparison.value = undefined
  candidates.value.splice(index, 1)
  void prepare()
}
function transfer(event: ClipboardEvent | DragEvent) {
  if (!props.enabled) return
  const files = [...(('clipboardData' in event ? event.clipboardData : event.dataTransfer)?.files ?? [])]
  if (!files.length) return
  event.preventDefault()
  choose(files)
}
function picked(event: Event) {
  const input = event.target as HTMLInputElement
  choose([...(input.files ?? [])])
  input.value = ''
}
async function adjust(index: number) {
  if (!props.enabled || busy.value || !overBytes.value) return
  const row = candidates.value[index]!, image = row.image
  if (!image || image.animated) return
  if (!Number.isInteger(row.quality) || row.quality < 10 || row.quality > 85 || !Number.isInteger(row.edge) || row.edge < 1 || row.edge > Math.max(image.original.width, image.original.height)) {
    row.error = '请输入 10–85 的质量，以及不超过原图的正整数长边。'; return
  }
  const stamp = generation
  busy.value = true; row.error = ''
  try {
    const adjusted = await adjustDraftImage(image, row.quality, row.edge)
    if (stamp === generation) { row.adjusted = adjusted; row.useSource = false }
  } catch (failure) { if (stamp === generation) row.error = (failure as Error).message }
  finally { busy.value = false }
}
async function confirm() {
  if (!props.enabled || busy.value || blocked.value || !selected.value.length) return
  const stamp = generation
  if (props.local) {
    busy.value = true
    try { await checkDraftImageSpace(bytes.value) }
    catch (failure) {
      if (stamp === generation) error.value = (failure as Error).message
      return
    } finally { busy.value = false }
  }
  if (stamp !== generation || !props.enabled || blocked.value) return
  emit('confirm', selected.value.map(output => output!.file))
  cancel()
}

const comparisonIndex = computed(() => candidates.value.findIndex(row => row.id === comparison.value))
watch(computed(() => candidates.value[comparisonIndex.value]?.image?.original), (original, _, cleanup) => {
  if (!original) return
  const stop = watch(() => selected.value[comparisonIndex.value], (after, _old, release) => {
    if (!after || original === after) return
    const beforeUrl = URL.createObjectURL(original.file), afterUrl = URL.createObjectURL(after.file)
    previews.value = { before: beforeUrl, after: afterUrl }
    release(() => { previews.value = undefined; URL.revokeObjectURL(beforeUrl); URL.revokeObjectURL(afterUrl) })
  }, { immediate: true })
  cleanup(stop)
})
watch(() => props.enabled, (enabled) => { if (!enabled) cancel() }, { flush: 'sync' })
watch(overCount, (over) => { if (!over) void prepare() })
onBeforeUnmount(cancel)
defineExpose({ open, transfer })
</script>

<template>
  <input ref="picker" type="file" :accept="draftImageAccept" :aria-label="label" style="display: none" hidden :multiple="!single" @change="picked" />
  <div v-if="busy || candidates.length || error" class="image-preparation">
    <p v-if="busy" role="status">正在检查图片…</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <fieldset v-if="candidates.length" :disabled="!enabled || busy">
      <legend>检查图片大小、分辨率，再确认</legend>
      <p v-if="overCount" role="alert">已选择 {{ candidates.length }} 张，当前最多再添加 {{ slots }} 张。请移除多余图片。</p>
      <p v-if="overBytes" role="alert">
        图片选择共 {{ bytes.toLocaleString() }} 字节，当前剩余 {{ budget.remainingBytes.toLocaleString() }} 字节，单张上限 {{ budget.perImageBytes.toLocaleString() }} 字节。请调整、移除图片或取消。
      </p>
      <div v-for="(row, index) in candidates" :key="row.id" class="image-choice" role="group" :aria-label="row.source.name">
        <strong>{{ row.source.name }}</strong>
        <button class="button secondary" type="button" :aria-label="`移除图片：${row.source.name}`" @click="remove(index)">移除</button>
        <template v-if="row.image">
          <div>原图 {{ row.image.original.width }} × {{ row.image.original.height }} · {{ row.image.original.file.size.toLocaleString() }} 字节</div>
          <div v-if="selected[index] !== row.image.original">所选 {{ selected[index]!.width }} × {{ selected[index]!.height }} · {{ selected[index]!.file.size.toLocaleString() }} 字节</div>
          <p v-if="row.image.animated">动图保留原文件，不降低质量或分辨率。</p>
          <label v-else-if="row.adjusted || row.image.optimized !== row.image.original" class="checkbox-label"><input v-model="row.useSource" type="checkbox" /> 使用原图</label>
          <p v-else>没有更小的同尺寸优化结果，保留原图。</p>
          <button v-if="selected[index] !== row.image.original" class="button secondary" type="button" :aria-expanded="comparison === row.id" @click="comparison = comparison === row.id ? undefined : row.id">对比预览</button>
          <div v-if="comparison === row.id && previews" class="image-comparison">
            <figure><img :src="previews.before" alt="" /><figcaption>原图</figcaption></figure>
            <figure><img :src="previews.after" alt="" /><figcaption>所选图片</figcaption></figure>
          </div>
          <div v-if="overBytes && !row.image.animated" class="image-adjustment">
            <label>WebP 质量 (10–85) <input v-model.number="row.quality" type="number" min="10" max="85" /></label>
            <label>长边（像素，不会放大） <input v-model.number="row.edge" type="number" min="1" :max="Math.max(row.image.original.width, row.image.original.height)" /></label>
            <button class="button secondary" type="button" @click="adjust(index)">应用调整</button>
          </div>
        </template>
        <p v-if="row.error" role="alert">{{ row.error }}</p>
      </div>
      <button class="button primary" type="button" :disabled="blocked" @click="confirm">{{ confirmLabel ?? '确认插入图片' }}</button>
    </fieldset>
    <button v-if="busy || candidates.length" class="button secondary" type="button" @click="cancel">取消</button>
  </div>
</template>

<style scoped>
.image-preparation {
  padding: .75rem;
  overflow-wrap: anywhere;
}

.image-preparation fieldset {
  display: grid;
  gap: .75rem;
  min-inline-size: 0;
}

.image-preparation > button { margin-block-start: .5rem; }
.image-preparation button, .image-adjustment input { min-block-size: 44px; }

.image-choice {
  padding-block-end: .5rem;
  border-block-end: 1px solid var(--color-border);
}

.image-adjustment {
  display: flex;
  flex-wrap: wrap;
  align-items: end;
  gap: .5rem;
}

.image-adjustment label { display: grid; }
.image-adjustment input { inline-size: min(100%, 10rem); }

.image-comparison {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: .5rem;
}

.image-comparison figure { margin: .5rem 0; }

.image-comparison img {
  display: block;
  max-inline-size: 100%;
  block-size: auto;
  max-block-size: 15rem;
  object-fit: contain;
}
</style>
