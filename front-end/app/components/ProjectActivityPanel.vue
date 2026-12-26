<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import type { CsrfProof } from '~/utils/api'
import { fetchCurrentBrowserSessionRef } from '~/utils/browser-sessions'
import { contentId } from '~/utils/content-likes'
import { fetchProof } from '~/utils/csrf'
import { activityFilters, createProjectPost, fetchProjectActivity, fetchProjectPost, mutateProjectPost } from '~/utils/project-activity'
import type { ActivityFilter, ActivityItem, ActivityPage } from '~/utils/project-activity'
import { normalizeServerText } from '~/utils/servers'

type Post = Extract<ActivityItem, { type: 'POST' }>
const props = defineProps<{ projectId: string }>()
const route = useRoute()
const session = useSession()
const filter = ref<ActivityFilter>('ALL')
const page = shallowRef<ActivityPage | null>(null)
const linked = shallowRef<Post | null>(null)
const linkedUnavailable = ref(false)
const sessionRef = ref<string | null>(null)
const loading = ref(false)
const writing = ref(false)
const error = ref('')
const commandError = ref('')
const message = ref('')
const draft = ref('')
const originalCreate = shallowRef<{ key: string, body: string } | null>(null)
const editing = shallowRef<Post | null>(null)
const editBody = ref('')
const editor = ref<HTMLTextAreaElement | null>(null)
const heading = useId()
const composerLabel = useId()
const editLabel = useId()
let generation = 0
const subject = computed(() => session.state.value.status === 'authenticated' ? session.state.value.user.sub : null)
const linkedId = computed(() => filter.value === 'ALL' && contentId(route.query.post) ? route.query.post : null)
const busy = computed(() => loading.value || writing.value)
const draftLength = computed(() => [...draft.value].length)
const linkedFirst = computed(() => linked.value && !page.value?.items.some(item => item.type === 'POST' && item.id === linked.value?.id) && linked.value.id !== page.value?.pinned?.id ? linked.value : null)
const editChanged = computed(() => {
  const old = editing.value
  if (!old || !page.value) return false
  const current = [page.value.pinned, linked.value, ...page.value.items].find(item => item?.type === 'POST' && item.id === old.id)
  return current?.type !== 'POST' || !current.canEdit || current.etag !== old.etag
})

function clear() {
  generation++
  page.value = null; linked.value = null; linkedUnavailable.value = false; sessionRef.value = null
  draft.value = ''; originalCreate.value = null; editing.value = null; editBody.value = ''
  error.value = ''; commandError.value = ''; message.value = ''
  loading.value = false; writing.value = false
}

async function load(cursor: string | null = null) {
  if (!subject.value || loading.value) return
  const stamp = ++generation
  const project = props.projectId
  const currentFilter = filter.value
  const target = linkedId.value
  const existing = cursor === null ? null : page.value
  if (!existing) { page.value = null; linked.value = null; linkedUnavailable.value = false }
  loading.value = true
  error.value = ''
  try {
    const login = await fetchCurrentBrowserSessionRef().catch(() => null)
    if (stamp !== generation) return
    if (sessionRef.value && login && login !== sessionRef.value) {
      clear()
      error.value = '浏览器登录已变化。请重新读取后再操作。'
      return
    }
    const result = await fetchProjectActivity(project, currentFilter, cursor)
    if (stamp !== generation) return
    if (existing) {
      const seen = new Set(existing.items.map(item => item.type + ':' + item.id))
      result.items = [...existing.items, ...result.items.filter(item => !seen.has(item.type + ':' + item.id))]
      result.pinned = existing.pinned
    }
    if (!existing && target && !result.items.some(item => item.type === 'POST' && item.id === target) && result.pinned?.id !== target) {
      try {
        const resolved = await fetchProjectPost(project, target)
        if (stamp === generation) linked.value = resolved
      } catch {
        if (stamp === generation) linkedUnavailable.value = true
      }
    }
    if (stamp !== generation) return
    sessionRef.value = login
    page.value = result
  } catch {
    if (stamp === generation) {
      page.value = null; linked.value = null; sessionRef.value = null
      error.value = '动态当前不可访问、分页已变化或服务未确认。请重新读取。'
    }
  } finally {
    if (stamp === generation) loading.value = false
  }
}

function changeFilter(value: ActivityFilter) {
  if (busy.value || filter.value === value) return
  filter.value = value
  void load()
}

async function run(command: (csrf: CsrfProof) => Promise<unknown>) {
  if (busy.value || !sessionRef.value) return
  const expected = sessionRef.value
  const stamp = generation
  writing.value = true
  commandError.value = ''; message.value = ''
  try {
    const csrf = await fetchProof()
    if (await fetchCurrentBrowserSessionRef() !== expected) {
      if (stamp === generation) { clear(); error.value = '浏览器登录已变化。请重新读取后再操作。' }
      return
    }
    if (stamp !== generation) return
    await command(csrf)
    if (stamp === generation) {
      message.value = '操作已保存。'
      writing.value = false
      await load()
    }
  } catch (failure) {
    if (stamp === generation) {
      commandError.value = failure instanceof ApiFailure && failure.status === 412
        ? '这条动态已变化。请重新读取，不会覆盖新版本。'
        : '未能确认操作结果，请重新读取；不会自动重试。'
      if (failure instanceof ApiFailure && [403, 404, 412].includes(failure.status ?? 0)) {
        writing.value = false
        await load()
      }
    }
  } finally {
    if (stamp === generation) writing.value = false
  }
}

function publish() {
  if (!page.value?.canPost || busy.value) return
  let body: string | null
  try { body = normalizeServerText(draft.value, 2000, true, true) }
  catch { commandError.value = '请填写 1–2000 字的正文。'; return }
  if (!body) return
  if (originalCreate.value && originalCreate.value.body !== body) {
    commandError.value = '原发布结果尚未确认。请重试原正文，或先确认动态中是否已有该内容。'
    return
  }
  const op = originalCreate.value ?? { body, key: crypto.randomUUID() }
  originalCreate.value = op
  void run(async csrf => {
    await createProjectPost(props.projectId, op.body, op.key, csrf)
    originalCreate.value = null; draft.value = ''
  })
}

function startEdit(item: Post) {
  if (editing.value && editBody.value !== editing.value.body && !window.confirm('放弃尚未保存的编辑？')) return
  editing.value = item
  editBody.value = item.body
  nextTick(() => editor.value?.focus())
}

function save() {
  const item = editing.value
  if (!item || editChanged.value) return
  let body: string | null
  try { body = normalizeServerText(editBody.value, 2000, true, true) }
  catch { commandError.value = '请填写 1–2000 字的正文。'; return }
  if (!body) return
  void run(async csrf => {
    await mutateProjectPost(props.projectId, item, { body }, csrf)
    editing.value = null
  })
}

function remove(item: Post) {
  if (!window.confirm('确认删除该条动态？动态、置顶与点赞将移除。')) return
  void run(async csrf => {
    await mutateProjectPost(props.projectId, item, { confirmed: true }, csrf)
    if (editing.value?.id === item.id) editing.value = null
  })
}

function pin(item: Post, pinned: boolean) {
  void run(csrf => mutateProjectPost(props.projectId, item, { pinned }, csrf))
}

function invalidate() {
  clear()
  void load()
}

watch(() => [props.projectId, subject.value], invalidate, { flush: 'sync' })
watch(() => route.query.post, () => { if (!busy.value) void load() })
onMounted(() => { void load() })
onBeforeUnmount(() => { generation++ })
</script>

<template>
  <section class="project-feed" :aria-labelledby="heading" :aria-busy="busy">
    <header class="activity-heading">
      <div>
        <h3 :id="heading">项目动态</h3>
        <p>按时间浏览成员动态、作品发布与项目事件。</p>
      </div>
      <button class="button secondary" type="button" :disabled="busy" @click="load()">重新读取</button>
    </header>
    <p v-if="page?.readOnly" class="caption">项目当前只读。</p>
    <p v-if="page?.canPost && !sessionRef" class="caption">未确认当前登录的发布权限；可重新读取。</p>
    <form v-if="page?.canPost && sessionRef" class="entry-form activity-composer" @submit.prevent="publish">
      <label :for="composerLabel">发布成员动态</label>
      <textarea :id="composerLabel" v-model="draft" rows="3" :readonly="busy || originalCreate !== null" required />
      <div class="actions">
        <button class="button primary" :disabled="busy || !draft.trim() || draftLength > 2000">{{ originalCreate ? '重试原发布' : '发布动态' }}</button>
        <button v-if="originalCreate && !busy" class="button secondary" type="button" @click="invalidate()">结束查证，重新读取</button>
        <span class="caption">{{ draftLength }} / 2000 字</span>
      </div>
    </form>
    <nav class="actions" aria-label="动态分类">
      <button v-for="(label, value) in activityFilters" :key="value" type="button" class="button secondary" :aria-pressed="filter === value" :disabled="busy" @click="changeFilter(value)">{{ label }}</button>
    </nav>
    <p v-if="loading" role="status">正在读取项目动态…</p>
    <p v-if="writing" role="status">正在提交操作…</p>
    <p v-if="error || commandError" role="alert">{{ error || commandError }}</p>
    <p v-if="message" role="status">{{ message }}</p>
    <p v-if="linkedUnavailable" role="status">链接的动态当前不可用。</p>
    <form v-if="editing" class="entry-form activity-composer" @submit.prevent="save">
      <label :for="editLabel">编辑成员动态</label>
      <textarea :id="editLabel" ref="editor" v-model="editBody" rows="4" :readonly="busy" required />
      <p v-if="editChanged" role="alert">动态状态已变化；可复制草稿，但不能覆盖更新。</p>
      <div class="actions">
        <button class="button primary" :disabled="busy || editChanged">保存编辑</button>
        <button class="button secondary" type="button" :disabled="busy" @click="editing = null">取消编辑</button>
      </div>
    </form>
    <ProjectActivityEntry v-if="page?.pinned" :key="page.pinned.id" :item="page.pinned" :project-id="projectId" :session-ref="sessionRef" :busy="busy" pinned @edit="startEdit" @remove="remove" @pin="pin" @invalidated="invalidate" />
    <ProjectActivityEntry v-if="linkedFirst" :key="linkedFirst.id" :item="linkedFirst" :project-id="projectId" :session-ref="sessionRef" :busy="busy" linked @edit="startEdit" @remove="remove" @pin="pin" @invalidated="invalidate" />
    <p v-if="page && !page.items.length && !page.pinned && !linkedFirst">当前分类还没有可见动态。</p>
    <ol v-if="page?.items.length" class="activity-list">
      <li v-for="item in page.items" :key="item.type + ':' + item.id">
        <ProjectActivityEntry :item="item" :project-id="projectId" :session-ref="sessionRef" :busy="busy" @edit="startEdit" @remove="remove" @pin="pin" @invalidated="invalidate" />
      </li>
    </ol>
    <div v-if="page?.nextCursor" class="actions">
      <button class="button secondary" type="button" :disabled="busy" @click="load(page.nextCursor)">加载更多动态</button>
    </div>
  </section>
</template>

<style scoped>
.project-feed, .activity-list {
  display: grid;
  gap: 16px;
  min-width: 0;
}

.activity-list {
  padding: 0;
  margin: 0;
  list-style: none;
}

.activity-heading {
  display: flex;
  flex-wrap: wrap;
  align-items: start;
  justify-content: space-between;
  gap: 12px;
}

.activity-heading h3, .activity-heading p { margin: 0; }

.activity-composer textarea {
  font-size: 1rem;
  resize: vertical;
}

.project-feed button { min-height: 44px; }

.project-feed button[aria-pressed='true'] {
  color: var(--color-primary-hover);
  border-color: currentcolor;
}
</style>
