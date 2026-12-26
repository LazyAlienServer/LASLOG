<script setup lang="ts">
import ProjectCoverCrop from './ProjectCoverCrop.vue'
import ProjectCoverImage from './ProjectCoverImage.vue'
import { ApiFailure, onSessionInvalidated } from '~/utils/api'
import { cloudDraftImageMarkdown, referencedDraftImages } from '~/utils/draft-images'
import { fetchDocumentBudget, fetchProjectDescriptionBody, fetchProjectMedia, fetchProjectMediaAuthority, projectDescriptionText, projectImagePath, stageProjectImage, updateProjectMedia } from '~/utils/project-media'
import { scopedReferenceAuthoring } from '~/utils/reference-authoring'
import type { ProjectMedia, ProjectMediaPurpose } from '~/utils/project-media'

const props = defineProps<{ projectId: string, principal: string }>()
const server = shallowRef<ProjectMedia | null>(null)
const projection = shallowRef<Awaited<ReturnType<typeof fetchProjectDescriptionBody>>>()
const projectionPending = ref(false)
const referenceAuthoring = computed(() => scopedReferenceAuthoring({ kind: 'description', projectId: props.projectId }))
watch([() => server.value?.version, () => props.principal], async (_, __, cleanup) => {
  projection.value = undefined
  projectionPending.value = false
  if (!server.value?.referenceContent || !props.principal) return
  const request = new AbortController()
  cleanup(() => request.abort())
  projectionPending.value = true
  try {
    const value = await fetchProjectDescriptionBody(server.value, false, request.signal)
    if (!request.signal.aborted) projection.value = value
  } catch {
    // Leave the stable project metadata intact, never recover prose from the authoring endpoint.
  } finally {
    if (!request.signal.aborted) projectionPending.value = false
  }
}, { flush: 'sync' })
const body = ref('')
const mode = ref<'description' | 'cover' | null>(null)
const permitted = shallowRef<{ description: boolean, cover: boolean } | null>(null)
const busy = ref(false)
const error = ref('')
const notice = ref('')
const capacity = shallowRef<Awaited<ReturnType<typeof fetchDocumentBudget>> | null>(null)
const budget = computed(() => capacity.value && ({
  perImageBytes: capacity.value.perImageBytes,
  remainingBytes: capacity.value.totalBytes - capacity.value.usedBytes,
  remainingImages: capacity.value.maxImages == null ? undefined : capacity.value.maxImages - capacity.value.usedImages,
}))
let generation = 0
let readVersion: ProjectMedia | null = null
let coverAttempt: { key: string, blob: Blob } | undefined
let command: { key: string, purpose: ProjectMediaPurpose, version: string, value: string | null } | undefined

function remote(value: ProjectMedia, markdown: string | null) { return { version: value.version, fields: { body: markdown ?? '' } } }
async function readEditable() {
  const stamp = generation
  const authority = await fetchProjectMediaAuthority(props.projectId)
  if (stamp !== generation) return null
  permitted.value = authority
  if (!authority.description) return null
  const [value, usage] = await Promise.all([
    fetchProjectMedia(props.projectId),
    fetchDocumentBudget({ projectId: props.projectId, purpose: 'description' }),
  ])
  if (stamp !== generation) return null
  const markdown = value.referenceContent ? (await fetchProjectDescriptionBody(value, true)).markdown : value.description
  if (stamp !== generation) return null
  capacity.value = usage
  server.value = value
  readVersion = value
  return remote(value, markdown)
}
const draft = useContentDraft({
  key: () => props.principal ? [props.principal, 'project-description', props.projectId] : null,
  fields: () => ({ body: body.value }), apply: fields => { body.value = fields.body ?? '' }, readRemote: readEditable,
})
const { ready, writing, unsynced, images, conflict, error: draftError } = draft
const marks = useContentDraftMarks(() => props.principal, 'project-description')
function revoke() {
  generation++
  draft.hide()
  mode.value = null; readVersion = null; permitted.value = null; server.value = null; capacity.value = null
  busy.value = false; notice.value = ''; error.value = ''; coverAttempt = undefined; command = undefined
}
watch([() => props.principal, () => props.projectId], revoke, { flush: 'sync' })
const stopRevocation = onSessionInvalidated(revoke)
onBeforeUnmount(() => { stopRevocation(); revoke() })
watch(ready, (allowed, wasAllowed) => { if (!allowed && wasAllowed && mode.value === 'description') mode.value = null })

function message(failure: unknown) {
  if (failure instanceof ApiFailure) {
    if (failure.code === 'FILE_LIMIT_EXCEEDED') return '图片容量不足：每张 10 MB，每篇 50 MB（含等待清理的图片）。'
    if (failure.code === 'IMAGE_NOT_DISPLAYABLE') return '服务端无法识别这张图片。请使用 JPEG、PNG、WebP 或 GIF。'
    if (failure.code === 'PRECONDITION_FAILED' || failure.status === 412) return '云端版本已更新，请核对后再同步。'
    if (failure.status === 401 || failure.status === 403 || failure.status === 404) return '当前授权或图片引用无法确认。没有覆盖云端内容。'
  }
  return '未确认云端保存。保留你的修改；请核对权限、连接和云端版本后重试。'
}
async function inspect() {
  if (busy.value) return
  const stamp = ++generation
  busy.value = true; error.value = ''; notice.value = ''; server.value = null; permitted.value = null
  try {
    const value = await fetchProjectMedia(props.projectId)
    if (stamp !== generation) return
    server.value = value
    // A qualified edit check failing must not replace a valid ordinary cloud read.
    const authority = await fetchProjectMediaAuthority(props.projectId)
    if (stamp === generation) permitted.value = authority
  } catch (cause) { if (stamp === generation) error.value = message(cause) }
  finally { if (stamp === generation) busy.value = false }
}
async function openDescription() {
  if (busy.value) return
  const stamp = generation
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const checked = await readEditable()
    if (stamp !== generation) return
    if (!checked) { error.value = '当前可以阅读，但无法编辑或查看本地草稿。'; return }
    if (await draft.open(checked) && stamp === generation) mode.value = 'description'
  } catch (cause) { if (stamp === generation) error.value = message(cause) }
  finally { if (stamp === generation) busy.value = false }
}
async function close() {
  if (busy.value) return
  if (mode.value === 'description') {
    await draft.close()
    if (ready.value) return
    capacity.value = null
  }
  mode.value = null; coverAttempt = undefined; error.value = ''
}
function operationKey(purpose: ProjectMediaPurpose, version: string, value: string | null) {
  if (command?.purpose === purpose && command.version === version && command.value === value) return command.key
  command = { key: crypto.randomUUID(), purpose, version, value }
  return command.key
}
async function saveDescription() {
  if (busy.value || !draft.base.value || !window.confirm('将当前项目长说明同步到云端？项目当前可读受众可以查看保存后的内容。')) return
  const stamp = generation
  busy.value = true; error.value = ''; notice.value = ''
  try {
    if (!await draft.refreshRemote() || stamp !== generation || !draft.authorized() || conflict.value || !await draft.prepareCommit()) return
    const checked = readVersion
    if (!checked || checked.version !== draft.base.value?.version) return
    const draftText = projectDescriptionText(body.value)
    const paths = new Map<string, string>()
    if (draftText) for (const image of referencedDraftImages({ body: draftText }, images.value)) {
      if (stamp !== generation || !draft.authorized()) return
      const staged = await stageProjectImage(props.projectId, 'description', image.id, image.blob)
      paths.set(image.id, projectImagePath(props.projectId, 'description', staged))
    }
    if (stamp !== generation || !draft.authorized()) return
    const value = draftText === null ? null : cloudDraftImageMarkdown(draftText, paths)
    await updateProjectMedia(checked, 'description', value, operationKey('description', checked.version, value))
    if (stamp !== generation || !draft.authorized()) return
    await draft.markSynced({ body: value ?? '' }, null)
    mode.value = null
    notice.value = '项目长说明已同步云端。'
    command = undefined
    server.value = null
    try {
      const latest = await fetchProjectMedia(props.projectId)
      if (stamp === generation) server.value = latest
    } catch { if (stamp === generation) error.value = '云端已确认保存；请重新读取当前资料。' }
  } catch (cause) {
    if (stamp === generation) {
      error.value = message(cause)
      if (cause instanceof ApiFailure && [401, 403, 404, 409, 412].includes(cause.status ?? 0)) await draft.refreshRemote()
    }
  } finally {
    draft.finishSubmission()
    if (stamp === generation) busy.value = false
  }
}

async function saveCover(blob?: Blob) {
  if (busy.value || !server.value || (!blob && !window.confirm('移除当前项目封面？'))) return
  const stamp = generation
  const checked = server.value
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const authority = await fetchProjectMediaAuthority(props.projectId)
    if (stamp !== generation) return
    permitted.value = authority
    if (!authority.cover) { mode.value = null; error.value = '当前封面编辑权限已失效。'; return }
    if (blob && coverAttempt?.blob !== blob) coverAttempt = { blob, key: crypto.randomUUID() }
    const image = blob ? await stageProjectImage(props.projectId, 'cover', coverAttempt!.key, blob) : null
    if (stamp !== generation) return
    await updateProjectMedia(checked, 'cover', image, operationKey('cover', checked.version, image))
    if (stamp !== generation) return
    coverAttempt = undefined; command = undefined; mode.value = null
    notice.value = blob ? '项目封面已同步云端。' : '项目封面已移除。'
    server.value = null
    const latest = await fetchProjectMedia(props.projectId)
    if (stamp === generation) server.value = latest
  } catch (cause) {
    if (stamp === generation) {
      error.value = message(cause)
      if (cause instanceof ApiFailure && (cause.code === 'PRECONDITION_FAILED' || cause.status === 412)) {
        try {
          const latest = await fetchProjectMedia(props.projectId)
          if (stamp === generation) server.value = latest
        } catch { if (stamp === generation) server.value = null }
      }
    }
  } finally { if (stamp === generation) busy.value = false }
}
</script>

<template>
  <section class="entry-panel project-media" aria-labelledby="project-media-heading" :aria-busy="busy">
    <h3 id="project-media-heading">项目长说明与封面</h3>
    <p>阅读始终显示云端内容。长说明可用 Markdown；它与手动填写的纯文本项目简介分开保存。</p>
    <div v-if="!mode" class="actions">
      <button type="button" class="button secondary" :disabled="busy" @click="inspect">{{ server ? '重新读取云端内容' : '读取长说明与封面' }}</button>
      <span v-if="marks.has(projectId)" class="status-tag">长说明未同步云端</span>
    </div>
    <div v-if="server" class="entry-confirm">
      <ProjectCoverImage v-if="server.coverId" :project-id="projectId" :image-id="server.coverId" :principal="principal" />
      <ContentMarkdown
        v-if="server.description || projection?.markdown" :source="projection?.markdown ?? server.description ?? ''"
        :resources="projection?.resources" :project-id="projectId" />
      <p v-else-if="server.referenceContent" role="status">{{ projectionPending ? '正在读取项目长说明…' : '当前无法读取项目长说明。' }}</p>
      <p v-else>尚未添加项目长说明。</p>
      <div v-if="!mode" class="actions">
        <button v-if="permitted?.description" type="button" class="button secondary" :disabled="busy" @click="openDescription">编辑项目长说明</button>
        <button v-if="permitted?.cover" type="button" class="button secondary" :disabled="busy" @click="mode = 'cover'">{{ server.coverId ? '更换封面' : '设置封面' }}</button>
        <button v-if="permitted?.cover && server.coverId" type="button" class="button secondary" :disabled="busy" @click="saveCover()">移除封面</button>
      </div>
    </div>
    <div v-if="mode === 'description' && ready" class="entry-confirm">
      <p>自动保存仅限此设备。点击「同步长说明」才会上传图片和更新云端。</p>
      <ProjectMediaCapacity :capacity="capacity" />
      <ContentEditor
        v-model="body" label="编辑项目长说明" :project-id="projectId" :disabled="busy || !!conflict"
        :local-images="images" :image-budget="budget" :reference-authoring="referenceAuthoring" @images="images = $event" />
      <ContentDraftStatus :unsynced="unsynced" :writing="writing" :error="draftError" :conflict="conflict" :labels="{ body: '长说明' }" :disabled="busy" @discard="draft.discard" @review="draft.refreshRemote" @resolve="draft.resolve" />
      <div class="actions">
        <button class="button primary" type="button" :disabled="busy || !unsynced || !!conflict" @click="saveDescription">同步长说明</button>
        <button class="button secondary" type="button" :disabled="busy" @click="close">关闭编辑器</button>
      </div>
    </div>
    <ProjectCoverCrop v-if="mode === 'cover'" :disabled="busy" @apply="saveCover" @cancel="close" />
    <p v-if="error || (!mode && draftError)" role="alert">{{ error || draftError }}</p>
    <p v-if="notice" role="status">{{ notice }}</p>
  </section>
</template>

<style scoped>
.project-media {
  margin-block-start: 1.25rem;
  min-inline-size: 0;
}
</style>
