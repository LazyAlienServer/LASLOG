<script setup lang="ts">
import { actionLocation, actionTypes, fetchActions } from '~/utils/action-items'
import { activityDateTime } from '~/utils/activity-display'
import type { ActionGroup, ActionItem, ActionKind } from '~/utils/action-items'
import type { EntryState } from '~/utils/entry'
import { fetchActionPreview } from '~/utils/overview'
import { taskStates } from '~/utils/project-work'
import { taskLocation } from '~/utils/workspace-actions'
import type { WorkspaceActions } from '~/utils/workspace-actions'

const props = defineProps<{ entry: EntryState, compact?: boolean }>()
const principal = computed(() => props.entry.principalId)
const dates = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' })
const detailGroups = shallowRef<ActionGroup[]>([])
const selected = shallowRef<{ kind: ActionKind, item: ActionItem } | null>(null)
const detailBusy = ref(false)
const detailFailed = ref(false)
const tab = ref<'pending' | 'participate' | 'reminders'>('pending')
const session = useSession()
const { state: overview, busy: overviewBusy } = useOverview()
const account = computed(() => session.state.value.status === 'authenticated' ? session.state.value.user.sub : null)
const scope = computed(() => props.compact && account.value && principal.value
  ? `${account.value}:${principal.value}:${props.entry.relationship}:${props.entry.revision}`
  : null)
let consumed: WorkspaceActions | null = null
const poll = useVisibleRefresh({
  key: () => scope.value,
  paused: () => session.resuming.value || overviewBusy.value,
  policy: 'regular',
  async read(signal) {
    const id = principal.value!
    const seed = overview.value?.actions
    if (overview.value?.entry.principalId === id && seed && seed !== consumed) {
      consumed = seed
      if (seed.expiresOn === null || seed.expiresOn > Date.now()) return seed
    }
    return fetchActionPreview(id, signal)
  },
})
const preview = computed(() => poll.active.value ? poll.data.value : null)
const groups = computed(() => props.compact ? preview.value?.groups ?? [] : detailGroups.value)
const busy = computed(() => props.compact ? poll.pending.value : detailBusy.value)
const failed = computed(() => props.compact ? poll.active.value && poll.failure.value !== null : detailFailed.value)
const showRetry = computed(() => props.compact && poll.stale.value && poll.active.value)
let generation = 0
const view = computed(() => groups.value.filter(g => (g.kind === 'POLL_VOTE') === (tab.value === 'participate')))
const displayed = computed(() => view.value.flatMap(g => g.items.map(item => ({ kind: g.kind, item, to: actionLocation(g.kind, item) }))))
const unavailable = computed(() => view.value.filter(g => g.status === 'UNAVAILABLE' || g.status === 'RESTRICTED'))
const more = computed(() => view.value.filter(g => g.nextCursor))
function count(vote: boolean) {
  if (!groups.value.length) return ''
  const chosen = groups.value.filter(g => (g.kind === 'POLL_VOTE') === vote)
  const n = chosen.reduce((total, group) => total + group.items.length, 0)
  if (chosen.some(g => g.nextCursor || g.status === 'RESTRICTED' || g.status === 'UNAVAILABLE')) return n ? n + '+' : '—'
  return String(n)
}
function clear() {
  generation++
  selected.value = null
  detailGroups.value = []
  detailFailed.value = detailBusy.value = false
}
async function refresh(group?: ActionGroup) {
  if (props.compact) {
    await poll.refresh()
    return
  }
  if (detailBusy.value || !principal.value || !account.value) return
  const ticket = ++generation
  detailBusy.value = true
  detailFailed.value = false
  if (!group) detailGroups.value = []
  try {
    const response = await fetchActions(principal.value, group?.nextCursor ? { kind: group.kind, cursor: group.nextCursor } : undefined)
    if (ticket !== generation) return
    if (!group) detailGroups.value = response
    else {
      const page = response[0]!
      const previous = group.items.at(-1)
      if (previous && page.items[0] && previous.resourceId >= page.items[0].resourceId) throw new Error('Invalid action order')
      const combined = page.status === 'RESTRICTED' || page.status === 'UNAVAILABLE' ? page : { ...page, items: [...group.items, ...page.items] }
      detailGroups.value = detailGroups.value.map(row => row.kind === group.kind ? combined : row)
    }
  } catch {
    if (ticket === generation) { detailGroups.value = []; detailFailed.value = true }
  } finally { if (ticket === generation) detailBusy.value = false }
}
function close() {
  selected.value = null
  if (props.compact) poll.invalidate()
  else void refresh()
}
watch([principal, account], ([, sub]) => {
  clear()
  if (sub && !props.compact) void refresh()
}, { immediate: true, flush: 'sync' })
watch(session.resuming, paused => {
  if (paused && props.compact) {
    selected.value = null
    poll.invalidate()
  }
}, { flush: 'sync' })
watch(poll.failure, error => { if (error) selected.value = null })
watch(preview, (value, _, cleanup) => {
  const deadline = value?.expiresOn
  if (deadline === null || deadline === undefined) return
  let timer: number
  const scheduleExpiry = () => {
    const remaining = deadline - Date.now()
    if (remaining <= 0) poll.invalidate()
    else timer = window.setTimeout(scheduleExpiry, Math.min(remaining, 2_147_483_647))
  }
  scheduleExpiry()
  cleanup(() => window.clearTimeout(timer))
})
onBeforeUnmount(clear)
</script>

<template>
  <WorkspaceCard title="我的待办" icon="check" class="personal-actions">
    <template #action>
      <NuxtLink v-if="compact" class="action-link" to="/notifications">消息中心 <AppIcon name="arrow" :size="16" /></NuxtLink>
      <button v-else-if="tab !== 'reminders'" class="action-link" type="button" :disabled="busy" @click="refresh()">刷新待办</button>
    </template>
    <section v-if="compact && preview && preview.taskStatus !== 'RESTRICTED'" class="task-preview" aria-labelledby="task-preview-heading">
      <div class="task-preview-heading">
        <h3 id="task-preview-heading">项目任务</h3>
        <NuxtLink class="action-link" to="/me/tasks">我的任务 <AppIcon name="arrow" :size="16" /></NuxtLink>
      </div>
      <template v-if="preview.tasks">
        <p class="task-counts">
          <span>待完成 <strong>{{ preview.tasks.total }}</strong></span>
          <span>即将到期 <strong>{{ preview.tasks.dueSoon }}</strong></span>
          <span>已逾期 <strong>{{ preview.tasks.overdue }}</strong></span>
        </p>
        <ul v-if="preview.tasks.items.length" class="action-list task-list">
          <li v-for="item in preview.tasks.items" :key="item.projectId + item.taskId">
            <div>
              <NuxtLink class="action-link" :to="taskLocation(item)">{{ item.title }}</NuxtLink>
              <small>
                {{ item.projectName }} · <span class="status-tag">{{ taskStates[item.state] }}</span>
                <template v-if="item.deadline">
                  · {{ item.bucket === 'OVERDUE' ? '已逾期' : item.bucket === 'TODAY' ? '今日截止' : '截止' }}
                  <time :datetime="item.deadline">{{ activityDateTime(item.deadline) }}</time>
                </template>
                <template v-else> · 无截止时间</template>
              </small>
              <small v-if="item.hasUnfinishedPrerequisite">有未完成的前置任务</small>
            </div>
          </li>
        </ul>
        <p v-else class="task-empty">暂无待完成的项目任务。</p>
      </template>
      <p v-else role="status">
        项目任务暂不可用。<button class="action-link" type="button" :disabled="busy" @click="refresh()">重新读取任务</button>
      </p>
    </section>
    <RefreshStaleNote v-if="showRetry && poll.lastSuccess.value !== null" :at="poll.lastSuccess.value" />
    <button v-if="showRetry" type="button" class="action-link" :disabled="busy" @click="refresh()">重新读取待办</button>
    <div class="action-tabs" role="group" aria-label="待办分类">
      <button type="button" :aria-pressed="tab === 'pending'" @click="tab = 'pending'">待处理 <strong>{{ count(false) }}</strong></button>
      <button type="button" :aria-pressed="tab === 'participate'" @click="tab = 'participate'">待参与 <strong>{{ count(true) }}</strong></button>
      <button type="button" :aria-pressed="tab === 'reminders'" @click="tab = 'reminders'">提醒</button>
    </div>
    <PersonalReminders v-if="tab === 'reminders'" :entry="entry" />
    <template v-else>
      <p v-if="failed" role="alert">暂时无法确认待办。<button type="button" class="action-link" @click="refresh()">重新读取</button></p>
      <p v-else-if="busy && !groups.length" role="status">正在核对待办…</p>
      <p v-else-if="groups.length && !displayed.length && !more.length && !unavailable.length">{{ tab === 'participate' ? '暂无可参与的投票。' : '暂无需要处理的事项。' }}</p>
      <ul v-if="displayed.length" class="action-list">
        <li v-for="{ kind, item, to } in compact ? displayed.slice(0, 3) : displayed" :key="kind + item.resourceId">
          <div>
            <span>{{ item.title || actionTypes[kind].label }}</span>
            <small>{{ item.title ? actionTypes[kind].label + ' · ' : '' }}{{ item.expiresAt ? '截止 ' : '收到 ' }}<time :datetime="item.expiresAt || item.createdAt">{{ dates.format(new Date(item.expiresAt || item.createdAt)) }}</time></small>
          </div>
          <NuxtLink v-if="to" class="action-link" :to="to">{{ actionTypes[kind].action }}</NuxtLink>
          <button v-else type="button" class="action-link" @click="selected = { kind, item }">{{ actionTypes[kind].action }}</button>
        </li>
      </ul>
      <p v-for="group in unavailable" :key="group.kind" role="status">{{ actionTypes[group.kind].label }}{{ group.status === 'RESTRICTED' ? '当前受限' : '暂不可用' }}</p>
      <NuxtLink v-if="compact && (displayed.length > 3 || more.length)" class="action-link" to="/notifications">
        查看更多待办<span v-if="displayed.length > 3">（{{ displayed.length - 3 }}{{ more.length ? '+' : '' }}）</span>
      </NuxtLink>
      <template v-if="!compact">
        <button v-for="group in more" :key="group.kind" class="action-link" type="button" :disabled="busy" @click="refresh(group)">继续读取{{ actionTypes[group.kind].label }}</button>
      </template>
      <CommunityDialog v-if="selected" :title="actionTypes[selected.kind].label" @close="close">
        <ProjectInvitationPanel v-if="selected.kind === 'PROJECT_INVITATION'" :target-invitation="selected.item.resourceId" />
        <WorkCreditInbox v-else-if="selected.kind === 'WORK_CREDIT' && selected.item.contextId && principal" :principal="principal" :target="{ workId: selected.item.contextId, requestId: selected.item.resourceId }" @changed="refresh()" />
        <InvitationReceiptPanel v-else-if="selected.kind === 'BUNDLE_CONSENT'" :latest-reference="selected.item.resourceId" inspect-on-open />
      </CommunityDialog>
    </template>
  </WorkspaceCard>
</template>

<style scoped>
.action-link, .action-tabs button {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-height: 44px;
  background: none;
  border: 0;
  padding: 0;
  font-size: .875rem;
  color: var(--color-primary-hover);
}
.action-link { flex-shrink: 0; }
.action-link:hover { text-decoration: underline; }

.action-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.action-tabs button {
  padding-inline: 10px;
  border-radius: 10px;
  color: var(--color-muted);
}

.action-tabs [aria-pressed='true'] {
  color: var(--color-primary-hover);
  background: var(--color-soft);
}

.action-list {
  margin-block: 8px 0;
  padding: 0;
  list-style: none;
}

.action-list li {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding-block: 8px;
  font-size: .9375rem;
  overflow-wrap: anywhere;
}
.action-list li + li { border-top: 1px solid var(--color-border); }

.action-list small {
  display: block;
  margin-top: 3px;
  color: var(--color-muted);
}

.task-preview {
  padding-block: 4px 12px;
  border-bottom: 1px solid var(--color-border);
  margin-bottom: 8px;
}

.task-preview-heading, .task-counts {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px 14px;
  margin: 0;
}

.task-preview-heading { justify-content: space-between; }

.task-preview-heading h3 {
  margin: 0;
  font-size: 1rem;
}

.task-counts {
  font-size: .875rem;
  color: var(--color-muted);
}
.task-counts strong { font-variant-numeric: tabular-nums; }

.task-empty {
  margin: 8px 0 0;
  font-size: .875rem;
  color: var(--color-muted);
}
.task-list li > div { min-width: 0; }
.task-list .action-link { white-space: normal; }

.personal-actions > p {
  margin: 12px 0 0;
  font-size: .875rem;
  color: var(--color-muted);
}
</style>
