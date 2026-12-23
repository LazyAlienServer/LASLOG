<script setup lang="ts">
import { actionLocation, actionTypes, fetchActions } from '~/utils/action-items'
import type { ActionGroup, ActionItem, ActionKind } from '~/utils/action-items'
import type { EntryState } from '~/utils/entry'

const props = defineProps<{ entry: EntryState, compact?: boolean }>()
const principal = computed(() => props.entry.principalId)
const dates = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' })
const groups = shallowRef<ActionGroup[]>([])
const selected = shallowRef<{ kind: ActionKind, item: ActionItem } | null>(null)
const busy = ref(false)
const failed = ref(false)
const tab = ref<'pending' | 'participate' | 'reminders'>('pending')
const session = useSession()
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
  groups.value = []
  failed.value = busy.value = false
}
async function refresh(group?: ActionGroup) {
  if (busy.value || !principal.value) return
  const ticket = ++generation
  busy.value = true
  failed.value = false
  if (!group) groups.value = []
  try {
    const response = await fetchActions(principal.value, group?.nextCursor ? { kind: group.kind, cursor: group.nextCursor } : undefined)
    if (ticket !== generation) return
    if (!group) groups.value = response
    else {
      const page = response[0]!
      const previous = group.items.at(-1)
      if (previous && page.items[0] && previous.resourceId >= page.items[0].resourceId) throw new Error('Invalid action order')
      const combined = page.status === 'RESTRICTED' || page.status === 'UNAVAILABLE' ? page : { ...page, items: [...group.items, ...page.items] }
      groups.value = groups.value.map(row => row.kind === group.kind ? combined : row)
    }
  } catch {
    if (ticket === generation) { groups.value = []; failed.value = true }
  } finally { if (ticket === generation) busy.value = false }
}
function close() {
  selected.value = null
  void refresh()
}
watch([principal, () => session.state.value.status === 'authenticated' ? session.state.value.user.sub : null], ([, sub]) => {
  clear()
  if (sub) void refresh()
}, { immediate: true, flush: 'sync' })
onBeforeUnmount(clear)
</script>

<template>
  <WorkspaceCard title="我的待办" icon="check" class="personal-actions">
    <template #action>
      <NuxtLink v-if="compact" class="action-link" to="/notifications">消息中心 <AppIcon name="arrow" :size="16" /></NuxtLink>
      <button v-else-if="tab !== 'reminders'" class="action-link" type="button" :disabled="busy" @click="refresh()">刷新待办</button>
    </template>
    <div class="action-tabs" role="group" aria-label="待办分类">
      <button type="button" :aria-pressed="tab === 'pending'" @click="tab = 'pending'">待处理 <strong>{{ count(false) }}</strong></button>
      <button type="button" :aria-pressed="tab === 'participate'" @click="tab = 'participate'">待参与 <strong>{{ count(true) }}</strong></button>
      <button type="button" :aria-pressed="tab === 'reminders'" @click="tab = 'reminders'">提醒</button>
    </div>
    <PersonalReminders v-if="tab === 'reminders'" :entry="entry" />
    <template v-else>
      <p v-if="failed" role="alert">暂时无法确认待办。<button type="button" class="action-link" @click="refresh()">重新读取</button></p>
      <p v-else-if="busy" role="status">正在核对待办…</p>
      <p v-else-if="!displayed.length && !more.length && !unavailable.length">{{ tab === 'participate' ? '暂无可参与的投票。' : '暂无需要处理的事项。' }}</p>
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
      <NuxtLink v-if="compact && (displayed.length > 3 || more.length)" class="action-link" to="/notifications">查看更多待办</NuxtLink>
      <template v-if="!compact">
        <button v-for="group in more" :key="group.kind" class="action-link" type="button" :disabled="busy" @click="refresh(group)">继续读取{{ actionTypes[group.kind].label }}</button>
      </template>
      <CommunityDialog v-if="selected" :title="actionTypes[selected.kind].label" @close="close">
        <ProjectInvitationPanel v-if="selected.kind === 'PROJECT_INVITATION'" :target-invitation="selected.item.resourceId" />
        <WorkCreditInbox v-else-if="selected.kind === 'WORK_CREDIT' && selected.item.contextId && principal" :principal="principal" :target="{ workId: selected.item.contextId, requestId: selected.item.resourceId }" />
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

.personal-actions > p {
  margin: 12px 0 0;
  font-size: .875rem;
  color: var(--color-muted);
}
</style>
