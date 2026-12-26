<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import type { EntryState } from '~/utils/entry'
import { fetchServerAccess } from '~/utils/server-rules'
import { fetchServerPresentation } from '~/utils/servers'

const props = defineProps<{ serverId: string, entry: EntryState, rechecking: boolean }>()
const route = useRoute()
const { resuming } = useSession()
const member = computed(() => props.entry.relationship === 'MEMBER')
const paused = computed(() => resuming.value || props.rechecking)
const { state, retry } = useActivityRead(signal => fetchServerPresentation(props.serverId, signal))
const hidden = computed(() => state.value.status === 'error' && state.value.error instanceof ApiFailure
  && [403, 404].includes(state.value.error.status ?? 0))
const { state: access } = useActivityRead(() => state.value.status === 'ready' ? fetchServerAccess() : undefined)
const ownAccess = computed(() => access.value.status === 'ready' ? access.value.data.items.find(item => item.serverId === props.serverId) : undefined)
const tabs = computed(() => [
  { key: 'overview', label: '概览' },
  { key: 'rules', label: '服务器规则' },
  { key: 'announcements', label: '公告' },
  { key: 'polls', label: '投票' },
  { key: 'activity', label: '活动统计' },
  ...(member.value ? [{ key: 'ranking', label: '排行榜' }] : []),
  { key: 'access', label: '我的准入' },
])
const tab = computed(() => tabs.value.find(entry => entry.key === route.query.tab)?.key ?? 'overview')
const scopes = computed(() => state.value.status === 'ready' ? [{ value: props.serverId, label: state.value.data.name }] : [])
const scopeKey = computed(() => `${props.serverId}:${props.entry.principalId}:${props.entry.relationship}:${props.entry.revision}`)
const copyMessage = ref('')
let live = true
watch(() => props.rechecking, (checking, before) => {
  if (before && !checking && state.value.status === 'ready') retry()
})
onBeforeUnmount(() => { live = false })

function tabPath(key: string) {
  return { path: route.path, query: key === 'overview' ? {} : { tab: key } }
}

async function copyAddress() {
  if (state.value.status !== 'ready' || state.value.data.connectionAddress === null) return
  const address = state.value.data.connectionAddress
  copyMessage.value = ''
  try {
    await navigator.clipboard.writeText(address)
    if (live) copyMessage.value = '连接地址已复制。'
  } catch {
    if (live) copyMessage.value = '无法访问剪贴板，请手动选中并复制地址。'
  }
}
</script>

<template>
  <div v-if="state.status === 'ready'" v-show="!paused" class="server-space activity-dashboard">
    <header class="server-masthead">
      <section class="workspace-card server-summary" aria-labelledby="server-name-heading">
        <NuxtLink class="text-link" to="/servers">返回服务器列表</NuxtLink>
        <p class="eyebrow">SERVER / 服务器空间</p>
        <h1 id="server-name-heading">{{ state.data.name }}</h1>
        <p v-if="state.data.summary" class="summary-text">{{ state.data.summary }}</p>
        <div class="server-access-indicators">
          <span class="status-tag">{{ state.data.intake === 'OPEN' ? '开放白名单申请' : '暂不受理新申请' }}</span>
          <ServerAccessBadge v-if="ownAccess && access.status === 'ready'" :status="ownAccess.status" :deadline="ownAccess.deadline" :observed-at="access.data.observedAt" />
        </div>
        <div class="connection-details">
          <div>
            <p class="section-label">Minecraft 连接地址</p>
            <code v-if="state.data.connectionAddress">{{ state.data.connectionAddress }}</code>
            <p v-else class="section-label">暂未配置玩家连接地址</p>
          </div>
          <button v-if="state.data.connectionAddress" type="button" class="button secondary" @click="copyAddress">复制地址</button>
        </div>
        <p v-if="copyMessage" class="section-label" role="status">{{ copyMessage }}</p>
        <dl v-if="state.data.displayFields.length" class="server-display-fields">
          <div v-for="field in state.data.displayFields" :key="field.label">
            <dt>{{ field.label }}</dt>
            <dd>{{ field.value }}</dd>
          </div>
        </dl>
        <ul v-if="state.data.links.length" class="server-resources" aria-label="服务器资源链接">
          <li v-for="(link, index) in state.data.links" :key="index"><a class="text-link" :href="link.url" rel="noopener noreferrer" target="_blank">{{ link.label }} <span class="section-label">（外部）</span></a></li>
        </ul>
      </section>
      <ActivityOnlineOverview :server-id="serverId" :entry="entry" :rechecking="rechecking" />
    </header>
    <nav class="server-space-tabs" aria-label="服务器空间分区">
      <NuxtLink v-for="section in tabs" :key="section.key" :to="tabPath(section.key)" :aria-current="tab === section.key ? 'page' : undefined" :class="{ 'is-active': tab === section.key }">{{ section.label }}</NuxtLink>
    </nav>
    <div v-if="tab === 'overview'" class="server-overview">
      <LazyResourceBacklinks v-if="!paused" :id="serverId" kind="server" :revision="scopeKey" />
      <div class="stack-cards">
        <AnnouncementBrowse :principal-id="entry.principalId!" :selected="null" :server-id="serverId" overview>
          <template #more><NuxtLink class="text-link" :to="tabPath('announcements')">查看全部服务器公告</NuxtLink></template>
        </AnnouncementBrowse>
        <PollWorkspace :entry="entry" :server-id="serverId" overview>
          <template #more><NuxtLink class="text-link" :to="tabPath('polls')">查看全部服务器投票</NuxtLink></template>
        </PollWorkspace>
      </div>
      <ActivityPlaytimePanel :server-id="serverId" />
    </div>
    <AnnouncementBrowse v-else-if="tab === 'announcements'" :principal-id="entry.principalId!" :selected="null" :server-id="serverId" :member="entry.relationship === 'MEMBER'" />
    <PollWorkspace v-else-if="tab === 'polls'" :entry="entry" :server-id="serverId" />
    <div v-else-if="tab === 'activity'" class="stack-cards">
      <ActivityParticipationPanel v-if="member" :scopes="scopes" fixed-scope />
      <ActivityHistoryPanel :scopes="scopes" :scope-key="scopeKey" :paused="paused" fixed-scope />
    </div>
    <ActivityLeaderboardPanel v-else-if="tab === 'ranking' && member" :member="member" :scopes="scopes" fixed-scope />
    <WorkspaceCard v-else-if="tab === 'rules' || tab === 'access'" :title="tab === 'rules' ? '服务器规则' : '我的准入'" icon="server">
      <ServerRulesPanel :key="tab" :initial-server="serverId" :initial-status="ownAccess?.status" :section="tab" />
    </WorkspaceCard>
  </div>
  <div v-else class="stack-cards">
    <NuxtLink class="text-link" to="/servers">返回服务器列表</NuxtLink>
    <p v-if="state.status === 'loading'" class="state-message" role="status">正在读取服务器空间…</p>
    <div v-else-if="state.status === 'error'" class="state-message">
      <h1>服务器空间不可查看</h1>
      <p role="alert">{{ hidden ? '此服务器不存在或当前账号无权查看。' : '暂时无法确认当前服务器空间，请重试。' }}</p>
      <button v-if="!hidden" type="button" class="button secondary" @click="retry">重新读取服务器空间</button>
    </div>
  </div>
</template>

<style scoped>
.server-masthead,
.server-overview {
  display: grid;
  grid-template-columns: minmax(0, 2fr) minmax(0, 1fr);
  gap: var(--content-gap);
  align-items: start;
}

.server-summary,
.server-space-tabs {
  overflow-wrap: anywhere;
}

.server-summary h1 {
  margin-block: 4px 10px;
}

.server-summary .eyebrow { margin-block: 4px; }
.server-summary > .text-link { margin-block-start: 0; }
.server-resources .text-link { margin-block-start: 0; }

.summary-text {
  max-width: 76ch;
  margin-block-end: 8px;
  white-space: pre-wrap;
}

.server-access-indicators,
.connection-details,
.server-resources {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 16px;
  align-items: center;
}

.connection-details {
  margin-top: 12px;
  padding: 8px 12px;
  border: 1px solid var(--color-border);
  border-radius: 12px;
}

.section-label {
  margin: 0;
  color: var(--color-muted);
  font-size: .875em;
}

.server-display-fields {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 8rem), 1fr));
  gap: 8px 12px;
  margin-block: 12px 0;
}

.server-display-fields dt {
  color: var(--color-muted);
  font-size: .875em;
}

.server-display-fields dd {
  margin: 2px 0 0;
  font-weight: 600;
}

.server-resources {
  margin: 12px 0 0;
  list-style: none;
  padding: 0;
}

.server-space-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 8px;
  margin-block: 12px;
  border-bottom: 1px solid var(--color-border);
}

.server-space-tabs a {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  padding-inline: 12px;
  border-bottom: 2px solid transparent;
  color: var(--color-muted);
  text-decoration: none;
}

.server-space-tabs a:is(:hover, .is-active) {
  color: var(--color-primary-hover);
}

.server-space-tabs a.is-active {
  border-color: currentcolor;
  font-weight: 700;
}

@media (width <= 900px) {
  .server-masthead,
  .server-overview {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
