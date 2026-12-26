<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import type { CsrfProof } from '~/utils/api'
import { fetchCurrentBrowserSessionRef } from '~/utils/browser-sessions'
import { contentId } from '~/utils/content-likes'
import { fetchProof } from '~/utils/csrf'
import { activityFilters, fetchProjectActivity, fetchProjectPost, mutateProjectPost } from '~/utils/project-activity'
import type { ActivityFilter, ActivityItem, ActivityPage } from '~/utils/project-activity'

type Post = Extract<ActivityItem, { type: 'POST' }>
const props = defineProps<{ projectId: string }>()
const route = useRoute()
const session = useSession()
const recovery = useNuxtApp().$projectPostRecovery
const newPost = useTemplateRef('newPost')
const filter = ref<ActivityFilter>('ALL')
const page = shallowRef<ActivityPage | null>(null)
const linked = shallowRef<Post | null>(null)
const linkedUnavailable = ref(false)
const sessionRef = ref<string | null>(null)
const loading = ref(false)
const writing = ref(false)
const composerWriting = ref(false)
const error = ref('')
const commandError = ref('')
const message = ref('')
const editing = shallowRef<Post | null>(null)
const heading = useId()
let generation = 0
const subject = computed(() => session.state.value.status === 'authenticated' ? session.state.value.user.sub : null)
const linkedId = computed(() => filter.value === 'ALL' && contentId(route.query.post) ? route.query.post : null)
const busy = computed(() => loading.value || writing.value || composerWriting.value)
const linkedFirst = computed(() => linked.value && !page.value?.items.some(item => item.type === 'POST' && item.id === linked.value?.id) && linked.value.id !== page.value?.pinned?.id ? linked.value : null)

function clear() {
  generation++
  page.value = null; linked.value = null; linkedUnavailable.value = false; sessionRef.value = null
  editing.value = null
  error.value = ''; commandError.value = ''; message.value = ''
  loading.value = false; writing.value = false; composerWriting.value = false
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
    recovery.observe(login)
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

async function refresh() {
  if (busy.value || !await (newPost.value?.confirmLeave() ?? true)) return
  await load()
}
async function changeFilter(value: ActivityFilter) {
  if (busy.value || filter.value === value || !await (newPost.value?.confirmLeave() ?? true)) return
  filter.value = value
  await load()
}

async function run(command: (csrf: CsrfProof) => Promise<unknown>) {
  if (busy.value || !sessionRef.value) return
  const expected = sessionRef.value
  const stamp = generation
  writing.value = true
  commandError.value = ''; message.value = ''
  try {
    const csrf = await fetchProof()
    const reference = await fetchCurrentBrowserSessionRef()
    if (stamp !== generation) return
    recovery.observe(reference)
    if (reference !== expected) {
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

function startEdit(item: Post) {
  if (!editing.value) editing.value = item
}

function saved() {
  editing.value = null
  message.value = '操作已保存。'
  void load()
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
      <button class="button secondary" type="button" :disabled="busy" @click="refresh">重新读取</button>
    </header>
    <p v-if="page?.readOnly" class="caption">项目当前只读。</p>
    <p v-if="page?.canPost && !sessionRef" class="caption">未确认当前登录的发布权限；可重新读取。</p>
    <ProjectPostComposer
      v-if="page && sessionRef && (page.canPost || recovery.get(sessionRef, projectId))" :key="sessionRef" ref="newPost"
      :project-id="projectId" :session-ref="sessionRef" :disabled="!!editing || loading || writing" :receipt-only="!page.canPost"
      @saving="composerWriting = $event" @saved="saved" @blocked="invalidate"
    />
    <nav class="actions" aria-label="动态分类">
      <button v-for="(label, value) in activityFilters" :key="value" type="button" class="button secondary" :aria-pressed="filter === value" :disabled="busy" @click="changeFilter(value)">{{ label }}</button>
    </nav>
    <p v-if="loading" role="status">正在读取项目动态…</p>
    <p v-if="writing || composerWriting" role="status">正在提交操作…</p>
    <p v-if="error || commandError" role="alert">{{ error || commandError }}</p>
    <p v-if="message" role="status">{{ message }}</p>
    <p v-if="linkedUnavailable" role="status">链接的动态当前不可用。</p>
    <ProjectPostComposer
      v-if="editing && sessionRef" :key="editing.id" :post="editing" :project-id="projectId" :session-ref="sessionRef"
      :disabled="loading || writing" @saving="composerWriting = $event" @saved="saved" @canceled="editing = null" @blocked="invalidate"
    />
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

.project-feed button { min-height: 44px; }

.project-feed button[aria-pressed='true'] {
  color: var(--color-primary-hover);
  border-color: currentcolor;
}
</style>
