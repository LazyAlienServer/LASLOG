<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchCurrentBrowserSessionRef } from '~/utils/browser-sessions'
import { contentId } from '~/utils/content-likes'
import { fetchProof } from '~/utils/csrf'
import { fetchEntry } from '~/utils/entry'
import { createProjectPost, fetchProjectActivity, fetchProjectPost, mutateProjectPost } from '~/utils/project-activity'
import type { ActivityItem } from '~/utils/project-activity'
import { postImageBytes, postImageCapacity, postImageLimit, postImageOwner, reservePostImages, stagePostImage } from '~/utils/project-post-media'
import { normalizeServerText } from '~/utils/servers'

type Post = Extract<ActivityItem, { type: 'POST' }>
const props = defineProps<{ projectId: string, sessionRef: string, post?: Post, disabled?: boolean, receiptOnly?: boolean }>()
const recovery = useNuxtApp().$projectPostRecovery
const emit = defineEmits<{ saved: [], canceled: [], blocked: [], saving: [active: boolean] }>()
const label = computed(() => props.post ? '编辑成员动态' : '发布成员动态')
const fieldId = useId()
const body = ref('')
const order = ref<string[]>([])
const draftImagePrefix = 'laslog-draft-image:'
const picker = useTemplateRef('picker')
const principal = ref<string | null>(null)
const error = ref('')
const saving = ref(false)
const initialized = ref(false)
const attempt = ref<string | null>(null)
const capacity = shallowRef<Awaited<ReturnType<typeof postImageCapacity>> | null>(null)
const owner = computed(() => props.post ? postImageOwner(props.projectId, props.post.id) : undefined)
const pending = computed(() => props.post ? undefined : recovery.get(props.sessionRef, props.projectId))
let generation = 0
const length = computed(() => [...body.value].length)

async function currentLogin() {
  const expected = props.sessionRef, stamp = generation
  const reference = await fetchCurrentBrowserSessionRef()
  if (stamp === generation) recovery.observe(reference)
  if (stamp !== generation || reference !== expected || props.sessionRef !== expected) throw new Error('Browser login changed')
}

async function editable() {
  await currentLogin()
  if (props.post) {
    const exact = await fetchProjectPost(props.projectId, props.post.id)
    if (!exact.canEdit) return null
    return { version: exact.etag, fields: { body: exact.body, attachments: exact.imageIds.join(',') } }
  }
  const activity = await fetchProjectActivity(props.projectId, 'POST', null)
  return activity.canPost ? { version: 'new', fields: { body: '', attachments: '' } } : null
}

const draft = useContentDraft({
  key: () => principal.value ? [principal.value, 'project-post', `${props.projectId}:${props.post?.id ?? 'new'}`] : null,
  fields: () => ({ body: body.value, attachments: order.value.join(',') }),
  apply(fields) {
    body.value = fields.body ?? ''
    const ids = fields.attachments ? fields.attachments.split(',') : []
    order.value = ids.length <= postImageLimit && new Set(ids).size === ids.length
      && ids.every(id => contentId(id.startsWith(draftImagePrefix) ? id.slice(draftImagePrefix.length) : id)) ? ids : []
  },
  readRemote: editable,
})

const localImages = computed(() => new Map(draft.images.value.map(image => [draftImagePrefix + image.id, image])))
const locked = computed(() => props.disabled || saving.value || !!pending.value || !!draft.conflict.value)
const budget = computed(() => {
  const used = capacity.value
  if (props.post && (!used || used.maxImages !== postImageLimit || used.totalBytes !== postImageBytes)) return null
  let remainingBytes = postImageBytes - (used?.usedBytes ?? 0)
  let remainingImages = postImageLimit - (used?.usedImages ?? 0)
  for (const id of order.value) {
    const local = localImages.value.get(id)
    if (!local) continue
    remainingBytes -= local.blob.size
    remainingImages--
  }
  return { perImageBytes: postImageBytes, remainingBytes: Math.max(0, remainingBytes), remainingImages: Math.max(0, remainingImages) }
})

function addImages(files: File[]) {
  if (locked.value || !budget.value) return
  const next = files.map(file => ({ id: crypto.randomUUID(), name: file.name, blob: file }))
  draft.images.value = [...draft.images.value, ...next]
  order.value = [...order.value, ...next.map(image => draftImagePrefix + image.id)]
}

function move(index: number, offset: number) {
  const target = index + offset
  if (locked.value || target < 0 || target >= order.value.length) return
  const next = [...order.value]
  next.splice(target, 0, ...next.splice(index, 1))
  order.value = next
}

function remove(index: number) {
  if (locked.value) return
  const local = localImages.value.get(order.value[index] ?? '')
  if (local) draft.images.value = draft.images.value.filter(image => image.id !== local.id)
  order.value = order.value.filter((_, position) => position !== index)
}

async function open() {
  if (props.receiptOnly) return
  const stamp = ++generation
  initialized.value = false
  principal.value = null
  capacity.value = null
  attempt.value = null
  error.value = ''
  draft.hide()
  try {
    const remote = await editable()
    const entry = await fetchEntry()
    const scope = owner.value
    const quota = remote && scope ? await postImageCapacity(scope).catch(() => null) : null
    await currentLogin()
    if (stamp !== generation) return
    if (!entry.principalId || !remote) throw new Error('Post editor unavailable')
    principal.value = entry.principalId
    capacity.value = quota
    const opened = await draft.open(remote)
    if (stamp === generation) initialized.value = opened
  } catch {
    if (stamp === generation) error.value = '尚未确认当前编辑权限。未读取本地草稿。'
  }
}

async function close() {
  await draft.close()
  if (!draft.ready.value) emit('canceled')
}

async function reconcile() {
  const command = pending.value, stamp = generation
  if (!command || props.disabled || saving.value) return
  saving.value = true
  emit('saving', true)
  error.value = ''
  try {
    await currentLogin()
    if (pending.value !== command) return
    await recovery.lookup(props.projectId, command)
    if (stamp !== generation) return
    await currentLogin()
    if (pending.value !== command || !recovery.remove(props.sessionRef, props.projectId, command)) return
    await command.clearDraft()
    if (stamp === generation) emit('saved')
  } catch {
    if (stamp === generation) error.value = pending.value === command
      ? '未取得原发布回执。这不代表未发布，也没有重新发布。'
      : '此浏览器登录已变化，或发布已确认但无法清理此设备的草稿。请重新读取。'
  } finally {
    saving.value = false
    if (stamp === generation) emit('saving', false)
  }
}

function forget() {
  const command = pending.value
  if (!command || saving.value || !window.confirm('停止核对这次发布？原发布可能已生效，停止核对不会撤销它。')) return
  if (recovery.remove(props.sessionRef, props.projectId, command)) error.value = ''
}

async function save() {
  if (props.receiptOnly || props.disabled || saving.value || pending.value || !draft.authorized() || draft.conflict.value) return
  const stamp = generation
  const initialVersion = draft.base.value?.version
  saving.value = true
  emit('saving', true)
  error.value = ''
  let sentKey: string | undefined
  let acknowledged = false
  try {
    if (!await draft.refreshRemote() || stamp !== generation || !draft.authorized() || draft.conflict.value) return
    if (draft.base.value?.version !== initialVersion) throw new Error('Post changed')
    if (!await draft.prepareCommit()) return
    const csrf = await fetchProof()
    await currentLogin()
    if (stamp !== generation || !draft.authorized()) return
    const text = normalizeServerText(body.value, 2000, true, true)
    if (!text) { error.value = '请输入动态正文。'; return }
    const local = localImages.value
    const ordered = [...order.value]
    let bytes = 0
    for (const id of ordered) {
      if (contentId(id)) continue
      const image = local.get(id)
      if (!image) throw new Error('Missing local attachment')
      bytes += image.blob.size
    }
    if (ordered.length > postImageLimit || bytes > postImageBytes) {
      error.value = '每条动态最多 9 张图片，合计不超过 10 MB。'
      return
    }
    let document = owner.value
    let stagedPostId: string | undefined
    if (!document && bytes) {
      stagedPostId = attempt.value ?? await reservePostImages(props.projectId, csrf)
      if (stamp !== generation || !draft.authorized()) return
      attempt.value = stagedPostId
      document = postImageOwner(props.projectId, stagedPostId)
    }
    const imageIds: string[] = []
    for (const id of ordered) {
      if (contentId(id)) { imageIds.push(id); continue }
      if (!document) throw new Error('Missing upload scope')
      await currentLogin()
      if (stamp !== generation || !draft.authorized()) return
      imageIds.push(await stagePostImage(document, local.get(id)!, csrf, props.post ? initialVersion : undefined))
    }
    await currentLogin()
    if (stamp !== generation || !draft.authorized()) return
    if (props.post) {
      if (!initialVersion) return
      await mutateProjectPost(props.projectId, { ...props.post, etag: initialVersion }, { body: text, imageIds }, csrf)
      if (stamp !== generation) return
      await currentLogin()
      if (!draft.authorized()) return
      await draft.markSynced({ body: text, attachments: imageIds.join(',') }, null)
    } else {
      const command = { key: crypto.randomUUID(), body: text, imageIds, stagedPostId, clearDraft: draft.captureSubmission() }
      if (!recovery.retain(props.sessionRef, props.projectId, command)) return
      sentKey = command.key
      await createProjectPost(props.projectId, command.body, command.imageIds, command.key, csrf, command.stagedPostId)
      acknowledged = true
      if (stamp !== generation) return
      await currentLogin()
      if (!recovery.remove(props.sessionRef, props.projectId, command)) return
      await command.clearDraft()
    }
    if (stamp !== generation) return
    attempt.value = null
    emit('saved')
  } catch (failure) {
    if (stamp !== generation) return
    const command = sentKey ? recovery.get(props.sessionRef, props.projectId) : undefined
    if (!acknowledged && command && command.key === sentKey && failure instanceof ApiFailure
      && (failure.kind === 'csrf-required' || failure.kind === 'http' && !!failure.code
        && [400, 401, 403, 404, 409, 412, 422, 429].includes(failure.status ?? 0))) {
      recovery.remove(props.sessionRef, props.projectId, command)
    }
    if (failure instanceof ApiFailure && failure.code === 'FILE_LIMIT_EXCEEDED') {
      error.value = '此动态的服务器图片空间不足：最多 9 张，合计 10 MB（含暂存图片）。'
    } else {
      error.value = '未确认提交结果。请检查当前权限、版本及正文（最多 2000 字）。本地草稿保留，操作不会自动重试。'
    }
    if (failure instanceof ApiFailure && [401, 403, 404, 412].includes(failure.status ?? 0)) {
      if (!await draft.refreshRemote()) emit('blocked')
    }
    const document = owner.value
    if (document) {
      const quota = await postImageCapacity(document).catch(() => null)
      if (stamp === generation) capacity.value = quota
    }
  } finally {
    draft.finishSubmission()
    saving.value = false
    if (stamp === generation) emit('saving', false)
  }
}

defineExpose({ confirmLeave: draft.confirmLeave })
watch(() => [props.projectId, props.post?.id, props.sessionRef, props.receiptOnly], () => { void open() }, { immediate: true })
onBeforeUnmount(() => { generation++ })
</script>

<template>
  <form class="entry-form" :aria-busy="saving || draft.opening.value" @submit.prevent="save">
    <div v-if="pending" class="entry-confirm">
      <p role="status">上次发布结果未确认。请先核对原发布回执；不会自动重新发布。</p>
      <div class="actions">
        <button type="button" class="button secondary" :disabled="disabled || saving" @click="reconcile">核对原发布回执</button>
        <button type="button" class="button secondary" :disabled="disabled || saving" @click="forget">停止核对</button>
      </div>
    </div>
    <p v-if="!receiptOnly && draft.opening.value" role="status">正在核验编辑权限和本地草稿…</p>
    <template v-if="!receiptOnly && initialized && draft.ready.value">
      <label :for="fieldId">{{ label }}</label>
      <textarea :id="fieldId" v-model="body" :readonly="locked" rows="4" required />
      <p class="caption">{{ length }} / 2000 字 · 图片显示在正文下方，每条最多 9 张、合计 10 MB。</p>
      <ol v-if="order.length" aria-label="附图顺序">
        <li v-for="(id, index) in order" :key="id" class="post-draft-image">
          <span>{{ localImages.get(id)?.name ?? `已附图片 ${index + 1}` }}</span>
          <div class="actions">
            <button type="button" class="button secondary" :disabled="locked || index === 0" :aria-label="`上移图片 ${index + 1}`" @click="move(index, -1)">上移</button>
            <button type="button" class="button secondary" :disabled="locked || index === order.length - 1" :aria-label="`下移图片 ${index + 1}`" @click="move(index, 1)">下移</button>
            <button type="button" class="button secondary" :disabled="locked" :aria-label="`移除图片 ${index + 1}`" @click="remove(index)">移除</button>
          </div>
        </li>
      </ol>
      <button v-if="budget" type="button" class="button secondary" :disabled="locked || !budget.remainingImages || !budget.remainingBytes" @click="picker?.open()">添加图片</button>
      <ContentImagePicker v-if="budget" ref="picker" :label="`${label}本地图片`" :enabled="!locked" :budget="budget" confirm-label="确认添加图片" local @confirm="addImages" />
      <p v-else role="status">尚未确认图片容量，暂不能添加图片。</p>
      <ProjectMediaCapacity v-if="capacity" :capacity="capacity" />
      <p v-if="draft.conflict.value" role="alert">当前版本或另一标签页的草稿已变化，不能覆盖新内容。</p>
      <div v-if="draft.conflict.value" class="actions">
        <button type="button" class="button secondary" @click="draft.resolve(draft.conflict.value?.mine ?? {})">保留此处草稿</button>
        <button type="button" class="button secondary" @click="draft.resolve(draft.conflict.value?.latest ?? {})">使用最新内容</button>
      </div>
      <div class="actions">
        <button type="submit" class="button primary" :disabled="locked || !body.trim() || length > 2000">
          {{ post ? '保存编辑' : '发布动态' }}
        </button>
      </div>
    </template>
    <p v-if="error || draft.error.value" role="alert">{{ error || draft.error.value }}</p>
    <div class="actions">
      <button v-if="!initialized && !receiptOnly" type="button" class="button secondary" :disabled="draft.opening.value || saving" @click="open">重新核验编辑权限</button>
      <button v-if="post" type="button" class="button secondary" :disabled="saving" @click="close">取消编辑</button>
    </div>
  </form>
</template>

<style scoped>
.post-draft-image {
  overflow-wrap: anywhere;
  padding-block: 4px;
}
</style>
