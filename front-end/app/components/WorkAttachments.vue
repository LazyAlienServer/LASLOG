<script setup lang="ts">
import { describeWorkError, fetchWorkFile, fetchWorkFiles, fetchWorkFileSummary, submitWorkOperation, uploadWorkFile, validWorkFileName, workFileContent } from '~/utils/works'
import type { Work, WorkFile } from '~/utils/works'
import { useWorkOperation } from '~/utils/works-operation'
import { draftImageLimit } from '~/utils/draft-images'
import type { InterventionContext } from '~/utils/project-owners'

const props = defineProps<{ work: Work, management: boolean, editable: boolean, blocked: boolean, platformConsole?: boolean }>()
const context = ref<InterventionContext>('VIOLATION')
const reason = ref('')
const intervention = useId()
const canChange = computed(() => props.editable || props.platformConsole && props.management)
const reasonsReady = computed(() => !props.platformConsole || !!reason.value.trim())
const evidence = () => props.platformConsole ? { context: context.value, reason: reason.value.trim() } : {}
const writePath = (id: string) => props.platformConsole ? `/api/v1/platform/works/${id}/interventions` : `/api/v1/works/${id}`
const emit = defineEmits<{ image: [markdown: string], changed: [version: string], working: [value: boolean] }>()
const inventoryView = ref(false)
const rows = shallowRef<WorkFile[] | null>(null)
const next = ref<string | null>(null)
const inventory = shallowRef<{ fileBytes: string, maxTotalBytes: string } | null>(null)
const readError = ref('')
const fileError = ref('')
const loading = ref(false)
const candidate = shallowRef<File | null>(null)
const fileInput = ref<HTMLInputElement | null>(null)
const imagePicker = useTemplateRef('imagePicker')
const approved = ref(false)
const purposeSelection = ref('')
const currentSelection = computed(() => rows.value?.find(file => file.fileId === purposeSelection.value))
let generation = 0
onBeforeUnmount(() => { generation++; emit('working', false) })

const { busy, blocked: operationBlocked, message, problem, unresolved, run, lookup, dismiss } = useWorkOperation(async (receipt, intent) => {
  if (intent.action === 'WORK_FILE_UPLOADED') {
    candidate.value = null; approved.value = false
    if (fileInput.value) fileInput.value.value = ''
  }
  if (props.platformConsole) reason.value = ''
  if (receipt.workVersion !== null) emit('changed', receipt.workVersion)
  await load()
})
watch(operationBlocked, value => emit('working', value), { flush: 'sync' })
const unavailable = computed(() => props.blocked || operationBlocked.value || loading.value)
const imageBudget = computed(() => {
  const current = inventory.value
  if (!current) return { perImageBytes: 0, remainingBytes: 0 }
  const maximum = Number(current.maxTotalBytes)
  return { perImageBytes: Math.min(maximum, draftImageLimit), remainingBytes: Math.max(0, maximum - Number(current.fileBytes)) }
})
const bytes = (value: string) => `${BigInt(value).toLocaleString()} 字节`
const purposeLabels = { INLINE_IMAGE: '正文图片', COVER: '封面', DOWNLOAD_ATTACHMENT: '读者附件' }
async function load(cursor: string | null = null) {
  const stamp = ++generation
  const managed = inventoryView.value && props.management
  loading.value = true; rows.value = null; next.value = null; inventory.value = null; purposeSelection.value = ''; readError.value = ''
  try {
    const result = await fetchWorkFiles(props.work.workId, managed, cursor)
    if (stamp !== generation) return
    rows.value = result.items; next.value = result.nextCursor
    if (managed) {
      const data = await fetchWorkFileSummary(props.work.workId)
      if (stamp === generation) inventory.value = data
    }
  }
  catch (error) { if (stamp === generation) readError.value = describeWorkError(error) }
  finally { if (stamp === generation) loading.value = false }
}
onMounted(() => { void load() })
watch(() => props.management, (allowed) => {
  if (!allowed && inventoryView.value) { inventoryView.value = false; void load() }
})
function pick(event: Event) {
  candidate.value = (event.target as HTMLInputElement).files?.[0] ?? null
  approved.value = false; fileError.value = ''
}
function chooseImage(files: File[]) {
  candidate.value = files[0] ?? null
  approved.value = false; fileError.value = ''
  if (fileInput.value) fileInput.value.value = ''
}

function upload() {
  const selected = candidate.value
  if (props.platformConsole || !selected || !approved.value || !props.editable || unavailable.value) return
  const current = inventory.value
  if (!current || BigInt(selected.size) + BigInt(current.fileBytes) > BigInt(current.maxTotalBytes)) { fileError.value = '此文件超出当前显示的容量，请重新读取库存。'; return }
  if (!validWorkFileName(selected.name)) { fileError.value = '文件名含不支持的字符、末尾空格/点，或超过 255 字。'; return }
  fileError.value = ''; approved.value = false
  return run({ action: 'WORK_FILE_UPLOADED', work: props.work.workId, inventoryOnly: true }, operation => uploadWorkFile(props.work.workId, selected, operation))
}
function applyUse(kind: 'add' | 'remove' | 'cover' | 'uncover') {
  const item = currentSelection.value, work = props.work
  if (!inventoryView.value || !canChange.value || !reasonsReady.value || unavailable.value || (kind !== 'uncover' && !item)) return
  const label = { add: '向当前读者提供下载', remove: '从读者附件撤下', cover: '设为封面', uncover: '撤下封面' }
  if (!window.confirm(`确认${label[kind]}${kind === 'uncover' ? '？' : `「${item!.name}」？`}`)) return
  const coverFileId = kind === 'cover' ? item!.fileId : kind === 'uncover' ? null : work.coverFileId
  const reasons = evidence()
  return run({ action: props.platformConsole ? 'PLATFORM_WORK_FILE_USES_CHANGED' : 'WORK_FILE_USES_CHANGED', work: work.workId, target: work.workId, version: String(BigInt(work.version) + 1n) }, operation => submitWorkOperation(`${writePath(work.workId)}/file-uses`, 'POST', operation, { ...reasons, version: work.version, coverFileId, addDownloadFileIds: kind === 'add' ? [item!.fileId] : [], removeDownloadFileIds: kind === 'remove' ? [item!.fileId] : [] }, work.version))
}
async function deleteUnused() {
  const item = currentSelection.value, work = props.work
  if (!inventoryView.value || !canChange.value || !reasonsReady.value || unavailable.value || item?.usageState !== 'UNUSED') return
  const reasons = evidence()
  const stamp = generation
  loading.value = true; fileError.value = ''
  try {
    const checked = await fetchWorkFile(work.workId, item.fileId)
    if (stamp !== generation) return
    loading.value = false
    if (checked.usageState !== 'UNUSED') { fileError.value = '文件已被引用，不能删除。请刷新库存。'; return }
    if (unavailable.value || !window.confirm(`删除未引用文件「${checked.name}」？此操作不可撤销。`)) return
    return run({ action: props.platformConsole ? 'PLATFORM_WORK_FILE_DELETED' : 'WORK_FILE_DELETED', work: work.workId, target: checked.fileId, inventoryOnly: true, fileVersion: String(BigInt(checked.version) + 1n) }, operation => submitWorkOperation(`${writePath(work.workId)}/files/${checked.fileId}`, 'DELETE', operation, { ...reasons, filesVersion: checked.version }, checked.version))
  }
  catch (error) { if (stamp === generation) fileError.value = describeWorkError(error) }
  finally { if (stamp === generation) loading.value = false }
}
function insertImage() {
  if (!currentSelection.value || !props.editable || unavailable.value) return
  emit('image', `![图片说明](${workFileContent(props.work.workId, currentSelection.value.fileId, true)})`)
}
</script>

<template>
  <WorkspaceCard title="作品附件" icon="cube">
    <template #action><button class="button secondary" :disabled="props.blocked || loading || busy" @click="load()">刷新附件</button></template>
    <div v-if="props.management" class="actions" aria-label="附件视图">
      <button class="button secondary" :aria-pressed="!inventoryView" :disabled="unavailable" @click="inventoryView = false; load()">读者下载</button>
      <button class="button secondary" :aria-pressed="inventoryView" :disabled="unavailable" @click="inventoryView = true; load()">全部库存</button>
    </div>
    <p v-if="loading" role="status">正在读取附件…</p>
    <p v-if="busy" role="status">正在处理附件，等待服务端确认…</p>
    <p v-if="message" role="status">{{ message }}</p>
    <p v-if="problem || fileError || readError" role="alert">{{ problem || fileError || readError }}</p>
    <div v-if="unresolved" class="actions"><button class="button secondary" :disabled="busy" @click="lookup">查询原操作</button><button class="button secondary" :disabled="busy" @click="dismiss">结束查证</button></div>
    <p v-if="inventory">库存占用 {{ bytes(inventory.fileBytes) }}，容量 {{ bytes(inventory.maxTotalBytes) }}。</p>
    <p v-if="!loading && rows?.length === 0">{{ inventoryView ? '当前没有库存文件。' : '当前没有向读者提供的附件。' }}</p>
    <ProtectedFileList
      v-if="rows?.length"
      :files="rows.map(file => ({
        id: file.fileId, name: file.name, size: file.size, href: workFileContent(work.workId, file.fileId),
        usage: inventoryView ? (file.uses.length ? file.uses.map(use => purposeLabels[use]).join('、') : '未引用') : undefined,
      }))"
    />
    <button v-if="next" class="button secondary" :disabled="unavailable" @click="load(next)">下一页附件</button>
    <template v-if="props.management && inventoryView && canChange">
      <form v-if="editable && !platformConsole" class="file-form" @submit.prevent="upload">
        <h3>上传到库存</h3>
        <p>选择普通文件时保留原始字节；选择图片时可先比较优化结果。上传不会自动向读者提供文件。</p>
        <label>选择文件 <input ref="fileInput" type="file" :disabled="unavailable" @change="pick"/></label>
        <button class="button secondary" type="button" :disabled="unavailable || !inventory" @click="imagePicker?.open()">选择并优化图片</button>
        <ContentImagePicker ref="imagePicker" label="库存图片" :enabled="!unavailable && !!inventory" :budget="imageBudget" single confirm-label="选择此图片" @confirm="chooseImage" />
        <p v-if="candidate" class="file-meta">{{ candidate.name }} · {{ bytes(String(candidate.size)) }}</p>
        <label><input v-model="approved" type="checkbox" :disabled="unavailable || !candidate"/> 确认上传所选文件</label>
        <div class="actions"><button class="button primary" :disabled="unavailable || !candidate || !approved || !inventory">上传</button></div>
      </form>
      <div class="file-form">
        <h3>文件用途</h3>
        <label>从本页库存选择文件 <select v-model="purposeSelection" :disabled="unavailable"><option value="">选择文件</option><option v-for="file in rows" :key="file.fileId" :value="file.fileId">{{ file.name }} · {{ bytes(file.size) }}</option></select></label>
        <p>下载、封面和正文图片用途相互独立。正文图片引用随正文保存；先移除所有用途才能删除文件。</p>
        <ProjectInterventionFields v-if="platformConsole" v-model:context="context" v-model:reason="reason" :id-prefix="intervention" :disabled="unavailable" />
        <div class="actions">
          <button v-if="currentSelection && !currentSelection.uses.includes('DOWNLOAD_ATTACHMENT')" class="button secondary" :disabled="unavailable || !reasonsReady" @click="applyUse('add')">提供读者下载</button>
          <button v-if="currentSelection?.uses.includes('DOWNLOAD_ATTACHMENT')" class="button secondary" :disabled="unavailable || !reasonsReady" @click="applyUse('remove')">撤下读者下载</button>
          <button v-if="currentSelection && currentSelection.fileId !== work.coverFileId" class="button secondary" :disabled="unavailable || !reasonsReady" @click="applyUse('cover')">设为封面</button>
          <button v-if="work.coverFileId" class="button secondary" :disabled="unavailable || !reasonsReady" @click="applyUse('uncover')">撤下当前封面</button>
          <button v-if="currentSelection && !platformConsole" class="button secondary" :disabled="unavailable" @click="insertImage">将图片引用插入正文草稿</button>
          <button v-if="currentSelection?.usageState === 'UNUSED'" class="button secondary" :disabled="unavailable || !reasonsReady" @click="deleteUnused">永久删除未引用文件</button>
        </div>
      </div>
    </template>
  </WorkspaceCard>
</template>

<style scoped>
.file-meta {
  display: block;
  overflow-wrap: anywhere;
}

.file-form {
  display: grid;
  gap: .65rem;
  margin-block-start: 1.5rem;
}

.file-form :is(select, input[type="file"]:not([hidden])) {
  display: block;
  min-height: 2.75rem;
  max-width: 100%;
}
</style>
