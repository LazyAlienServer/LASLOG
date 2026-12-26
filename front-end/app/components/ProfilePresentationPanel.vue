<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchProfilePresentation } from '~/utils/people'
import { fetchPersonSummary, projectRelationships } from '~/utils/person-overview'
import { personName } from '~/utils/known-principals'
import { gameDuration, profileActivityTime } from '~/utils/profile-activity'

const props = defineProps<{ target: string }>()
const route = useRoute()
const tabs = { overview: '概览', works: '作品', projects: '项目' } as const
type Tab = keyof typeof tabs
const tab = computed<Tab>(() => route.query.tab === 'works' || route.query.tab === 'projects' ? route.query.tab : 'overview')
const session = useSession()
const principal = computed(() => session.state.value.status === 'authenticated' ? session.state.value.user.sub : null)
const login = () => principal.value && !session.resuming.value ? `${principal.value}:${session.resumeRevision.value}` : null
const lost = ref(false)
const { state: profileRead, refresh: readProfile } = useListQuery(async signal => fetchProfilePresentation(props.target, signal), login)
const profile = computed(() => !lost.value && profileRead.value.status === 'ready' ? profileRead.value.data : null)
const needsPreview = ref(tab.value === 'overview')
watch(tab, (value) => { if (value === 'overview') needsPreview.value = true })
const { state: summaryRead, refresh: readSummary } = useListQuery(signal => {
  if (profile.value) return fetchPersonSummary(profile.value.principalId, needsPreview.value, signal)
}, login)
const summary = computed(() => summaryRead.value.status === 'ready' ? summaryRead.value.data : undefined)
const number = new Intl.NumberFormat('zh-CN')
const busy = computed(() => profileRead.value.status === 'loading')
const shareStatus = ref('')
async function copyLink() {
  if (!profile.value) return
  const target = new URL(`/profiles/@${profile.value.handle}`, window.location.origin)
  try {
    await navigator.clipboard.writeText(target.href)
    shareStatus.value = '已复制分享链接'
  } catch {
    shareStatus.value = '无法复制；可打开分享链接后手动复制地址。'
  }
}
const error = computed(() => {
  if (lost.value) return '资料或查看权限已变化，请重新检查资料。'
  if (profileRead.value.status !== 'error') return ''
  const failure = profileRead.value.error
  const status = failure instanceof ApiFailure ? failure.status : null
  if (status === 404) return '此资料不可查看，或链接已失效。'
  if (status === 403) return '当前账号没有查看社区资料的权限。'
  if (status === 401) return '请重新登录后查看资料。'
  return '资料服务暂时不可用，请稍后重试。'
})
function tabLink(selected: Tab) {
  return { path: route.path, query: { ...route.query, tab: selected === 'overview' ? undefined : selected } }
}
function accessLost() { lost.value = true }
function load() { lost.value = false; readProfile() }
watch(summaryRead, (state) => {
  if (state.status === 'error' && state.error instanceof ApiFailure && (state.error.status === 403 || state.error.status === 404))
    accessLost()
})
</script>

<template>
  <div class="entry-panel" :aria-busy="busy">
    <p v-if="busy" role="status">正在检查展示范围…</p>
    <template v-else-if="profile">
      <ProfileAvatar :target="profile.principalId" :saved="profile.hasAvatar" @access-lost="accessLost" />
      <h3 class="profile-text">{{ personName(profile) }}</h3>
      <p>
        <template v-if="profile.displayName">@{{ profile.handle }} · </template>{{ profile.relationship === 'MEMBER' ? '成员' : '访客' }}<template v-if="profile.administrator"> · 平台管理员</template>
      </p>
      <p v-if="profile.bio" class="profile-text">{{ profile.bio }}</p>
      <p v-if="profile.qq">QQ：{{ profile.qq }}</p>
      <nav class="profile-links" aria-label="个人资料链接">
        <NuxtLink class="text-link" :to="`/profiles/@${profile.handle}`">分享 @{{ profile.handle }} 链接</NuxtLink>
        <NuxtLink class="text-link" :to="`/profiles/${profile.principalId}`">固定资料链接</NuxtLink>
        <button type="button" class="button secondary" @click="copyLink">复制分享链接</button>
      </nav>
      <p v-if="shareStatus" role="status">{{ shareStatus }}</p>
      <dl v-if="profile.activity" class="profile-facts">
        <div v-if="profile.activity.defaultGameName"><dt>默认 Minecraft 账号</dt><dd>{{ profile.activity.defaultGameName }}</dd></div>
        <div v-if="profile.activity.playtimeSeconds !== undefined"><dt>累计游玩时长</dt><dd>{{ gameDuration(profile.activity.playtimeSeconds) }}</dd></div>
        <div v-if="profile.activity.lastActive"><dt>最近活跃</dt><dd>{{ profileActivityTime(profile.activity.lastActive) }}</dd></div>
      </dl>
      <dl v-if="summary" class="profile-facts" aria-label="当前可见的社区参与统计">
        <div><dt>个人作品</dt><dd>{{ number.format(summary.totals.personalWorks) }}</dd></div>
        <div><dt>参与创作</dt><dd>{{ number.format(summary.totals.participatingWorks) }}</dd></div>
        <div><dt>获得点赞</dt><dd>{{ number.format(summary.totals.receivedLikes) }}</dd></div>
        <div><dt>参与项目</dt><dd>{{ number.format(summary.totals.projects) }}</dd></div>
      </dl>
      <p v-if="summaryRead.status === 'loading' && !summary" role="status">正在读取当前可见的社区参与统计…</p>
      <p v-else-if="summaryRead.status === 'error'" role="alert">
        暂时无法核对社区参与统计。<button class="button secondary" @click="readSummary">重新读取统计</button>
      </p>
      <nav class="profile-tabs" aria-label="个人主页导航">
        <NuxtLink v-for="(label, id) in tabs" :key="id" :to="tabLink(id)" :aria-current="tab === id ? 'page' : undefined">{{ label }}</NuxtLink>
      </nav>
      <div v-if="tab === 'overview'" class="profile-columns">
        <section v-if="summary?.works.length" aria-labelledby="profile-recent-works" class="profile-overview">
          <h3 id="profile-recent-works">近期作品</h3>
          <ul>
            <li v-for="work in summary.works" :key="work.workId">
              <NuxtLink class="text-link" :to="`/works/${work.workId}`" :prefetch="false">{{ work.title }}</NuxtLink>
              <p>{{ work.projectName ?? '个人作品' }}</p>
            </li>
          </ul>
          <NuxtLink class="text-link" :to="tabLink('works')">查看全部作品</NuxtLink>
        </section>
        <div v-if="profile.minecraftAccounts?.length || summary?.projects.length" class="profile-side">
          <section v-if="profile.minecraftAccounts?.length" class="profile-overview" aria-labelledby="profile-minecraft">
            <h3 id="profile-minecraft">概览 · Minecraft</h3>
            <ul>
              <li v-for="(account, index) in profile.minecraftAccounts" :key="index">
                <strong>{{ account.gameName ?? (account.mode === 'PREMIUM' ? '正版身份' : '离线身份') }}</strong>
                <span v-if="account.gameName"> · {{ account.mode === 'PREMIUM' ? '正版' : '离线' }}</span>
                <span v-if="account.defaultDisplay"> · 默认</span>
                <dl class="profile-facts">
                  <div v-if="account.playtimeSeconds !== undefined"><dt>本次绑定游玩时长</dt><dd>{{ gameDuration(account.playtimeSeconds) }}</dd></div>
                  <div v-if="account.lastObserved"><dt>最后游戏观测</dt><dd>{{ profileActivityTime(account.lastObserved) }}</dd></div>
                  <div v-if="account.playtimeSeconds === undefined && !account.lastObserved"><dt>游戏活动</dt><dd>暂无记录</dd></div>
                </dl>
              </li>
            </ul>
          </section>
          <section v-if="summary?.projects.length" class="profile-overview" aria-labelledby="profile-recent-projects">
            <h3 id="profile-recent-projects">参与项目</h3>
            <ul>
              <li v-for="project in summary.projects" :key="project.projectId">
                <NuxtLink class="text-link" :to="`/projects/${project.projectId}`" :prefetch="false">{{ project.name }}</NuxtLink>
                <span> · {{ projectRelationships[project.relationship] }}</span>
                <ProjectBadges :state="project" :archived="project.lifecycle === 'ARCHIVED'" />
              </li>
            </ul>
            <NuxtLink class="text-link" :to="tabLink('projects')">查看全部项目</NuxtLink>
          </section>
        </div>
      </div>
      <LazyWorkLibrary v-else-if="tab === 'works'" :person="profile.principalId" :principal="principal" member />
      <LazyProfileProjects v-else :person="profile.principalId" @access-lost="accessLost" />
      <LazyResourceBacklinks :id="profile.principalId" kind="user" :revision="profile.handle ?? profile.principalId" />
    </template>
    <p v-else-if="error" role="alert">{{ error }}</p>
    <button class="button secondary" :disabled="busy" @click="load">重新检查资料</button>
  </div>
</template>

<style scoped>
.profile-text {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.profile-links,
.profile-facts {
  display: flex;
  flex-wrap: wrap;
  gap: .6rem 1.4rem;
}

.profile-facts dd {
  margin: 0;
  font-weight: 600;
}

.profile-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: .25rem .75rem;
  margin-block: 1rem;
  border-block-end: 1px solid var(--color-border);
}

.profile-tabs a {
  display: grid;
  align-items: center;
  min-block-size: 44px;
  padding-inline: .75rem;
  color: var(--color-muted);
}

.profile-tabs a[aria-current] {
  border-block-end: 2px solid currentcolor;
  color: var(--color-primary-hover);
  font-weight: 700;
}

.profile-columns, .profile-side {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  align-content: start;
  gap: .8rem;
}

.profile-overview {
  padding: 1rem;
  border: 1px solid var(--color-border);
  border-radius: .75rem;
  overflow-wrap: anywhere;
}

.profile-overview ul {
  display: grid;
  padding: 0;
  gap: .75rem;
  list-style: none;
}

@media (width >= 760px) {
  .profile-columns:has(> :nth-child(2)) { grid-template-columns: minmax(0, 1.5fr) minmax(0, 1fr); }
}
</style>
