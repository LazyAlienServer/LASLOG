<script setup lang="ts">
import { broadcastInboxInvalidation, listenForInboxInvalidation } from '~/utils/inbox-invalidation'
import { fetchCurrentBrowserSessionRef } from '~/utils/browser-sessions'
import { contextLabels, fetchNotificationContext, fetchNotifications, notificationLabel, notificationLocation, readAllNotifications, targetLabels } from '~/utils/notifications'
import type { Notification, NotificationDestination } from '~/utils/notifications'
import type { LikeNoticeKind } from '~/utils/content-likes'

const inbox = shallowRef<Notification[] | null>(null)
const busy = ref(false)
const page = ref(1)
const hasMore = ref(false)
const read = ref('ALL')
const topic = ref('')
const confirming = ref(false)
const badgeRefresh = useState('inbox-refresh', () => 0)
const error = ref('')
const session = useSession()
const { state: overview } = useOverview()
const { pending, markOpened } = useInboxRead()
const login = ref<string | null>(null)
const selected = shallowRef<NotificationDestination | null>(null)
const selectedLike = shallowRef<{ kind: LikeNoticeKind, eventId: string, login: string } | null>(null)
const opening = ref<string | null>(null)
const currentUser = computed(() => session.state.value.status === 'authenticated' && !session.resuming.value ? session.state.value.user.sub : null)
const displayed = computed(() => inbox.value?.filter(row => read.value !== 'UNREAD' || !isRead(row)) ?? [])
let generation = 0
let stopCrossTab: (() => void) | undefined
let listening = false
let reload = false

function isRead(row: Notification) {
  return !!row.readAt || (!!pending.value && pending.value.login === login.value && pending.value.ids.includes(row.id))
}

function clear() {
  generation++
  login.value = null
  inbox.value = null
  selected.value = null
  selectedLike.value = null
  opening.value = null
  confirming.value = false
  hasMore.value = false
  reload = false
  busy.value = false
  error.value = ''
}

async function refresh(target = 1, silent = false) {
  if (!currentUser.value) return
  if (busy.value) { reload = true; return }
  const ticket = ++generation
  const previous = login.value
  confirming.value = false
  busy.value = true
  error.value = ''
  if (!silent) inbox.value = null
  try {
    const ref = await fetchCurrentBrowserSessionRef()
    if (ticket !== generation) return
    if (!ref) throw new Error('No current browser login')
    if (previous && previous !== ref) { inbox.value = null; selected.value = null; selectedLike.value = null; target = 1 }
    login.value = ref
    const result = await fetchNotifications(target, read.value, topic.value, ref)
    if (ticket !== generation) return
    const verified = await fetchCurrentBrowserSessionRef()
    if (ticket !== generation) return
    if (verified !== ref) {
      clear()
      void refresh()
      return
    }
    page.value = target
    inbox.value = result.items
    hasMore.value = result.hasMore
  } catch {
    if (ticket === generation) {
      login.value = null
      inbox.value = null
      selected.value = null
      selectedLike.value = null
      hasMore.value = false
      error.value = '通知暂时无法读取，请检查当前登录和服务后重试。'
    }
  } finally {
    if (ticket === generation) {
      busy.value = false
      if (reload) { reload = false; void refresh(page.value, true) }
    }
  }
}

function mark(row: Notification) {
  const ref = login.value
  if (!ref || isRead(row)) return
  void markOpened(row.id, ref, (success) => {
    if (!listening || login.value !== ref) return
    if (success) {
      inbox.value = inbox.value?.map(item => item.id === row.id ? { ...item, readAt: new Date().toISOString() } : item) ?? null
      if (read.value === 'UNREAD') void refresh(page.value, true)
    }
    else error.value = '已读状态尚未确认；仍可前往原事项，或重新标记已读。'
  })
}

function linkClick(event: MouseEvent, row: Notification) {
  if (!event.defaultPrevented && event.button === 0 && !event.metaKey && !event.ctrlKey && !event.altKey && !event.shiftKey)
    mark(row)
}

function location(row: Notification) {
  if (row.reminder) return '/server-rules'
  if (row.context?.destination) return notificationLocation(row.context.destination)
  if (row.kind === 'PROJECT_TASK_DELETED' || row.kind.startsWith('PROJECT_TASK_DUE_') || row.kind === 'PROJECT_TASK_OVERDUE'
    || (row.kind.startsWith('PROJECT_TASK_') && row.context?.state === 'NOT_ACCESSIBLE')) return '/me/tasks'
  return null
}

async function open(row: Notification) {
  const scoped = login.value
  if (!scoped) return
  mark(row)
  if (row.kind === 'PROJECT_POST_LIKES' || row.kind === 'WORK_LIKES') {
    selectedLike.value = { kind: row.kind, eventId: row.eventId, login: scoped }
    return
  }
  if (row.context?.destination) { selected.value = row.context.destination; return }
  if (opening.value || row.context) return
  opening.value = row.id
  try {
    const result = await fetchNotificationContext(row.id, scoped)
    if (!listening || login.value !== scoped || await fetchCurrentBrowserSessionRef() !== scoped || login.value !== scoped) return
    const target = result.destination
    if (!target) {
      if (row.kind.startsWith('PROJECT_TASK_') && result.state === 'NOT_ACCESSIBLE') {
        await navigateTo('/me/tasks')
        return
      }
      error.value = result.state === 'UNKNOWN' ? '当前状态暂无法确认，请明确重试。' : '当前无法查看这条通知的原事项。'
      return
    }
    const to = notificationLocation(target)
    if (to) await navigateTo(to)
    else selected.value = target
  } catch {
    if (listening && login.value === scoped) error.value = '暂时无法打开此通知的原事项。'
  } finally {
    if (opening.value === row.id) opening.value = null
  }
}

async function acknowledgeAll() {
  const ref = login.value
  const ticket = generation
  if (!ref || !confirming.value || busy.value) return
  busy.value = true
  try {
    await readAllNotifications(ref)
    if (await fetchCurrentBrowserSessionRef() !== ref || ticket !== generation) return
    badgeRefresh.value++
    broadcastInboxInvalidation()
    busy.value = false
    await refresh()
  } catch {
    if (ticket === generation) error.value = '全部已读尚未确认，请重新读取通知。'
  } finally {
    if (ticket === generation) busy.value = false
  }
}

onMounted(() => {
  listening = true
  stopCrossTab = listenForInboxInvalidation(() => { void refresh(page.value, true) })
  void refresh()
})
watch([currentUser, () => session.resumeRevision.value], () => {
  clear()
  if (listening) void refresh()
}, { flush: 'sync' })
onBeforeUnmount(() => { listening = false; stopCrossTab?.(); clear() })
</script>

<template>
  <section class="entry-panel" aria-labelledby="notifications-heading" :aria-busy="busy">
    <h3 id="notifications-heading">我的站内通知</h3>
    <p>通知保留 90 天。点击未读消息或其关联操作会标记已读。浏览列表不标记已读，也不会替你接受邀请、确认公告或投票。</p>
    <div class="actions">
      <label>分类
        <select v-model="topic" :disabled="busy" @change="refresh()">
          <option value="">全部</option>
          <option value="PROJECT">项目协作</option>
          <option value="WORK">作品</option>
          <option value="SERVER">游戏与服务器</option>
          <option value="COMMUNITY">公告与投票</option>
          <option value="SYSTEM">系统与账号</option>
        </select>
      </label>
      <label>已读状态
        <select v-model="read" :disabled="busy" @change="refresh()">
          <option value="ALL">全部</option><option value="UNREAD">未读</option><option value="READ">已读</option>
        </select>
      </label>
      <button class="button secondary" :disabled="busy" @click="refresh()">检查我的通知</button>
      <button v-if="inbox && !confirming" class="button secondary" :disabled="busy" @click="confirming = true">全部已读</button>
    </div>
    <div v-if="confirming && inbox" class="entry-confirm">
      <p>将所有分类、所有分页中已投递的通知标记为已读？待办事项不受影响。</p>
      <div class="actions">
        <button class="button secondary" :disabled="busy" @click="confirming = false">取消</button>
        <button class="button primary" :disabled="busy" @click="acknowledgeAll()">确认全部已读</button>
      </div>
    </div>
    <p v-if="inbox === null && !busy">通知尚未确认。</p>
    <p v-else-if="!busy && !displayed.length">{{ read !== 'ALL' || topic || page > 1 ? '本页没有符合条件的通知。' : '当前没有已投递的通知。' }}</p>
    <ul v-if="displayed.length" class="notification-list">
      <li v-for="notice in displayed" :key="notice.id" class="entry-confirm">
        <NuxtLink v-if="location(notice)" class="notice-message" :to="location(notice)!" @click.capture="linkClick($event, notice)">
          {{ notificationLabel(notice.kind) }}
        </NuxtLink>
        <button v-else type="button" class="notice-message" @click="open(notice)">{{ notificationLabel(notice.kind) }}</button>
        <div class="notice-meta">
          <ProtectedLocalTime :instant="notice.createdAt" />
          <strong :class="{ unread: !isRead(notice) }">{{ isRead(notice) ? '已读' : '未读' }}</strong>
          <span v-if="notice.context">{{ contextLabels[notice.context.state] }}</span>
        </div>
        <p v-if="notice.context?.label">{{ notice.context.label }}</p>
        <p v-if="notice.context?.deadline">截止：<ProtectedLocalTime :instant="notice.context.deadline" /></p>
        <template v-if="notice.reminder">
          <p>历史提醒：当时进入 {{ notice.reminder.stageDays }} 天内阶段，截止 <ProtectedLocalTime :instant="notice.reminder.effectiveUntil" />。资格可能已续期或结束，不代表当前资格或游戏许可。</p>
          <NuxtLink to="/server-rules" class="button secondary" @click.capture="linkClick($event, notice)">前往明确检查当前资格</NuxtLink>
        </template>
        <template v-if="notice.context?.destination">
          <NuxtLink v-if="location(notice)" class="button secondary" :to="location(notice)!" @click.capture="linkClick($event, notice)">{{ targetLabels[notice.context.destination.kind] }}</NuxtLink>
          <button v-else class="button secondary" type="button" @click="open(notice)">{{ targetLabels[notice.context.destination.kind] }}</button>
        </template>
        <button v-if="!isRead(notice)" class="button secondary" type="button" @click="mark(notice)">标记已读</button>
      </li>
    </ul>
    <CommunityDialog v-if="selectedLike" title="点赞详情" @close="selectedLike = null">
      <LikeNoticeDetails :key="selectedLike.eventId" :kind="selectedLike.kind" :event-id="selectedLike.eventId" :login="selectedLike.login" />
    </CommunityDialog>
    <CommunityDialog v-else-if="selected" :title="targetLabels[selected.kind]" @close="selected = null">
      <ProjectInvitationPanel v-if="selected.kind === 'PROJECT_INVITATION'" :target-invitation="selected.id" />
      <WorkCreditInbox
        v-else-if="selected.kind === 'WORK_CREDIT' && selected.parentId && overview?.entry.principalId"
        :principal="overview.entry.principalId"
        :target="{ workId: selected.parentId, requestId: selected.id }"
      />
      <InvitationReceiptPanel v-else-if="selected.kind === 'BUNDLE_CONSENT'" :latest-reference="selected.id" inspect-on-open />
    </CommunityDialog>
    <nav v-if="inbox && (page > 1 || hasMore)" class="actions" aria-label="通知分页">
      <button class="button secondary" :disabled="busy || page === 1" @click="refresh(page - 1)">上一页</button>
      <span>第 {{ page }} 页</span>
      <button class="button secondary" :disabled="busy || !hasMore" @click="refresh(page + 1)">下一页</button>
    </nav>
    <NotificationPreferences />

    <p v-if="busy" role="status">正在检查或提交，请等待。</p>
    <p v-if="error" role="alert" class="caption">{{ error }}</p>
  </section>
</template>

<style scoped>
.notice-message {
  width: 100%;
  background: transparent;
  border: 0;
  color: var(--color-foreground);
  text-align: left;
  min-height: 44px;
  padding: 0;
  font-size: 0.94rem;
  overflow-wrap: anywhere;
}

.notice-message:hover { color: var(--color-primary-hover); }

a.notice-message {
  display: flex;
  align-items: center;
  text-decoration: underline;
}

.notice-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 0.25rem 0.75rem;
  font-size: 0.85rem;
}
.notice-meta .unread { color: var(--color-primary-hover); }

.notification-list {
  padding: 0;
  list-style: none;
}
</style>
