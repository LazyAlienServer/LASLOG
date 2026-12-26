<script setup lang="ts">
import type { Section, SummaryCard } from '~/utils/overview'
import { projectRelationships, projectUpdateLabel } from '~/utils/person-overview'

definePageMeta({ middleware: ['session'] })
useHead({ title: '工作台 · LAS LOG' })
const session = useSession()
const state = session.state
const { state: overview, busy, refresh, serversBusy, refreshServers } = useOverview()
const entry = computed(() => overview.value?.entry)
const profile = computed(() => overview.value?.sections.PROFILE?.items[0])
const announcements = computed(() => overview.value?.sections.ANNOUNCEMENTS)
const totals = computed(() => overview.value?.sections.PROFILE?.summary)
const number = new Intl.NumberFormat('zh-CN')
const displayTotal = (count?: number | null) => count == null ? '—' : number.format(count)
const myWorks = { path: '/works', query: { relationship: 'MINE' } }
const accountName = computed(() => profile.value?.title || (state.value.status === 'authenticated' ? state.value.user.username : ''))
const ready = computed(() => entry.value?.initialization.state === 'READY')
const server = ref<SummaryCard | null>(null)
const accessNotice = ref('')
const announcement = ref<SummaryCard | null>(null)
const date = new Intl.DateTimeFormat('zh-CN', { year: 'numeric', month: '2-digit', day: '2-digit' })
const titles: Record<string, string> = { ACTIVE: '进行中', DRAFT: '草稿', ARCHIVED: '已归档', PUBLISHED: '已发布', URGENT: '紧急', IMPORTANT: '重要', NORMAL: '公告' }
const lists = {
  primary: [
    { section: 'SERVERS', title: '服务器', icon: 'server', path: '/servers', empty: '当前没有可以预览的服务器。' },
  ],
  secondary: [
    { section: 'IDENTITIES', title: 'Minecraft 账号', icon: 'cube', path: '/me/security', empty: '还没有绑定游戏账号。' },
    { section: 'PROJECTS', title: '我的项目', icon: 'cube', path: '/projects', empty: '还没有参与项目。' },
    { section: 'WORKS', title: '我的作品', icon: 'file', path: '/works?relationship=MINE', empty: '还没有创建作品。' },
  ],
} satisfies Record<string, { section: Section, title: string, icon: string, path: string, empty: string }[]>
const copied = ref('')
async function copyHandle() {
  const handle = profile.value?.detail
  if (!handle) return
  try { await navigator.clipboard.writeText('@' + handle); copied.value = '已复制' }
  catch { copied.value = '请手动复制' }
}
function applicationSubmitted(kind: 'INITIAL' | 'RENEWAL', repeated: boolean) {
  if (!server.value || session.resuming.value) return
  server.value = null
  const label = kind === 'RENEWAL' ? '续期申请' : '白名单申请'
  accessNotice.value = `${label}${repeated ? '原始提交已确认' : '已提交'}。提交不授予白名单或入服许可，也不延长现有权益。`
  void refreshServers()
}

watch(overview, () => { server.value = null; announcement.value = null; copied.value = '' })
watch([
  () => state.value.status === 'authenticated' ? state.value.user.sub : null,
  () => session.resumeRevision.value,
  () => entry.value?.principalId,
  () => entry.value?.relationship,
  () => entry.value?.initialization.state,
], () => { accessNotice.value = ''; server.value = null }, { flush: 'sync' })
watch(() => overview.value?.sections.SERVERS?.status, (status) => {
  if (status === 'RESTRICTED') { accessNotice.value = ''; server.value = null }
})
</script>

<template>
  <div class="workspace">
    <h1 class="home-title">工作台</h1>
    <SessionPanel v-if="state.status !== 'authenticated'" return-to="/workspace" />
    <template v-else>
      <div class="home-grid">
        <div v-for="(groups, column) in lists" :key="column" class="home-column">
          <template v-if="column === 'primary'">
            <WorkspaceCard class="home-profile" title="个人信息" icon="user">
              <template #action><NuxtLink class="more" to="/me/profile">我的资料 <AppIcon name="arrow" :size="16" /></NuxtLink></template>
              <div class="identity-summary">
                <NuxtLink
                  class="profile-monogram"
                  :to="entry?.relationship === 'MEMBER' && entry.principalId && ready ? '/profiles/' + entry.principalId : '/me/profile'"
                  aria-label="个人主页"
                >
                  <ProfileAvatar v-if="ready && profile?.hasAvatar" :key="profile.id" saved compact />
                  <template v-else>{{ accountName.slice(0, 1).toUpperCase() }}</template>
                </NuxtLink>
                <div class="account-name">
                  <h2>欢迎，{{ accountName }}</h2>
                  <div class="inline-tags">
                    <button v-if="profile?.detail" class="handle" type="button" title="复制社区标识" @click="copyHandle">@{{ profile.detail }}</button>
                    <small v-if="copied" role="status">{{ copied }}</small>
                    <NuxtLink v-if="entry && entry.relationship !== 'UNENTERED'" class="status-tag positive" to="/me/access">{{ entry.relationship === 'MEMBER' ? '平台成员' : '平台访客' }}</NuxtLink>
                    <span v-if="entry?.administrator" class="status-tag">平台管理员</span>
                  </div>
                </div>
              </div>
              <template v-if="ready">
                <p v-if="totals?.bio" class="workspace-bio">{{ totals.bio }}</p>
                <div class="workspace-totals" aria-label="本人的当前参与统计">
                  <NuxtLink to="/projects"><strong>{{ displayTotal(totals?.projects) }}</strong> 项目</NuxtLink>
                  <NuxtLink :to="myWorks"><strong>{{ displayTotal(totals?.works) }}</strong> 作品</NuxtLink>
                  <NuxtLink :to="myWorks"><strong>{{ displayTotal(totals?.likes) }}</strong> 获赞</NuxtLink>
                </div>
              </template>
              <p v-if="busy" role="status">正在读取工作台…</p>
              <p v-else-if="!entry" role="alert">入站状态尚未确认。请重新检查后查看个人数据。</p>
              <NuxtLink v-else-if="entry.relationship === 'UNENTERED'" class="button primary" to="/onboarding">接受入站邀请</NuxtLink>
              <NuxtLink v-else-if="!ready" class="button primary" to="/me/profile">前往本人资料初始化</NuxtLink>
              <div v-else class="profile-actions">
                <NuxtLink to="/me/access">访问资格</NuxtLink>
                <NuxtLink to="/me/projects">项目邀请</NuxtLink>

                <NuxtLink to="/me/security">会话与安全</NuxtLink>
              </div>
            </WorkspaceCard>
            <PersonalActions v-if="entry?.principalId" :key="`${state.user.sub}:${entry.principalId}`" :entry="entry" compact />
          </template>
          <template v-else>
            <WorkspaceCard v-if="ready && overview" title="社区公告" icon="bell">
              <template #action><NuxtLink class="more" to="/announcements">查看全部 <AppIcon name="arrow" :size="16" /></NuxtLink></template>
              <p v-if="announcements?.status === 'EMPTY'">暂无已发布的平台公告。</p>
              <p v-else-if="announcements?.status === 'RESTRICTED'">当前账号无权查看。</p>
              <p v-else-if="announcements?.status !== 'DATA'">暂时无法读取，请稍后刷新。</p>
              <ul v-else class="home-list">
                <li v-for="row in announcements.items" :key="row.id">
                  <button class="notice-link" @click="announcement = row"><span :class="['status-tag', { warning: row.detail !== 'NORMAL' }]">{{ titles[row.detail ?? ''] }}</span>{{ row.title }}</button>
                  <time v-if="row.at" :datetime="row.at">{{ date.format(new Date(row.at)) }}</time>
                </li>
              </ul>
            </WorkspaceCard>
            <ActivityOnlineOverview
              v-if="ready && entry?.principalId && entry.relationship !== 'UNENTERED'"
              :key="`${state.user.sub}:${entry.principalId}:${entry.relationship}`"
              :entry="entry"
              :rechecking="busy"
              compact
            />
            <WorkspaceCard title="社区入口" icon="globe">
              <div class="quick-links">
                <NuxtLink to="/activity"><AppIcon name="activity" /><span>Minecraft <span class="word">活动</span></span></NuxtLink>
                <NuxtLink to="/people"><AppIcon name="users" />人员目录</NuxtLink>
                <NuxtLink to="/polls"><AppIcon name="check" />投票中心</NuxtLink>
                <NuxtLink to="/minecraft-confirm"><AppIcon name="network" />连接确认</NuxtLink>
              </div>
            </WorkspaceCard>
          </template>
          <template v-if="ready && overview">
            <WorkspaceCard v-for="group in groups" :key="group.section" :title="group.title" :icon="group.icon">
              <template #action><NuxtLink class="more" :to="group.path">查看全部 <AppIcon name="arrow" :size="16" /></NuxtLink></template>
              <template v-if="group.section === 'SERVERS'">
                <p v-if="accessNotice" class="notice" role="status">{{ accessNotice }}</p>
                <p v-if="serversBusy" role="status">正在核对服务器资格…</p>
              </template>
              <p v-if="overview.sections[group.section]?.status === 'EMPTY'">{{ group.empty }}</p>
              <p v-else-if="overview.sections[group.section]?.status === 'RESTRICTED'">当前账号无权查看。</p>
              <p v-else-if="overview.sections[group.section]?.status !== 'DATA'">
                暂时无法读取，请稍后刷新。
                <button v-if="group.section === 'SERVERS'" type="button" class="button secondary" :disabled="serversBusy" @click="refreshServers">重读服务器资格</button>
              </p>
              <ul v-else class="home-list" :class="{ 'own-projects': group.section === 'PROJECTS' }">
                <li v-for="row in overview.sections[group.section]?.items" :key="row.id">
                  <template v-if="group.section === 'SERVERS'">
                    <NuxtLink :to="'/servers/' + row.id">{{ row.title }}</NuxtLink>
                    <button type="button" class="access-action" :aria-label="row.title + ' · 查看规则与申请'" @click="server = row">
                      <ServerAccessBadge :status="row.detail" :deadline="row.at" />
                    </button>
                  </template>
                  <template v-else-if="group.section === 'IDENTITIES'">
                    <NuxtLink class="identity-link" to="/me/security">
                      <span>{{ row.gameName ?? '未记录游戏名称' }}</span>
                      <small>{{ row.title === 'PREMIUM' ? '正版身份' : '离线身份' }}</small>
                    </NuxtLink>
                    <span v-if="row.defaultDisplay" class="status-tag">默认</span>
                  </template>
                  <article v-else-if="group.section === 'PROJECTS'">
                    <div class="project-summary-head">
                      <NuxtLink :to="`/projects/${row.id}`">{{ row.title }}</NuxtLink>
                      <span v-if="row.project" class="status-tag">{{ projectRelationships[row.project.relationship] }}</span>
                    </div>
                    <template v-if="row.project">
                      <ProjectCoverImage
                        v-if="row.project.coverId && entry?.principalId"
                        :key="`${entry.principalId}:${row.id}:${row.project.coverId}`"
                        class="workspace-project-cover"
                        :project-id="row.id"
                        :image-id="row.project.coverId"
                        :principal="entry.principalId"
                        thumbnail
                      />
                      <ProjectBadges :state="row.project" :archived="row.detail === 'ARCHIVED'" />
                      <p v-if="row.project.progress?.primary">
                        {{ row.project.projectType === 'LONG_TERM' ? '主要里程碑' : '当前阶段' }}：{{ row.project.progress.primary.title }}
                      </p>
                      <p v-if="row.project.ongoingTasks !== null">进行中的任务：{{ number.format(row.project.ongoingTasks) }}</p>
                      <template v-if="row.project.progress?.engineeringTasks">
                        <p v-if="row.project.progress.engineeringTasks.total === 0">尚未设置任务</p>
                        <template v-else>
                          <p>已完成 {{ row.project.progress.engineeringTasks.completed }} / {{ row.project.progress.engineeringTasks.total }} 项任务</p>
                          <progress v-if="row.project.progress.overallPercent !== null" :value="row.project.progress.overallPercent" max="100" :aria-label="`${row.title} 总体任务进度`" />
                          <span v-if="row.project.progress.overallPercent !== null">{{ row.project.progress.overallPercent }}%</span>
                        </template>
                      </template>
                      <p v-if="row.at"><time :datetime="row.at">最近更新：{{ projectUpdateLabel(row.at) }}</time></p>
                    </template>
                    <span v-else class="status-tag">{{ titles[row.detail ?? ''] }}</span>
                  </article>
                  <template v-else>
                    <NuxtLink :to="{ path: '/works', query: { work: row.id } }">{{ row.title }}</NuxtLink>
                    <span class="status-tag">{{ titles[row.detail ?? ''] }}</span>
                  </template>
                </li>
              </ul>
            </WorkspaceCard>
          </template>
        </div>
      </div>
      <div class="home-tools">
        <button :disabled="busy" @click="refresh()">重新检查入站状态</button>
        <button @click="session.check()">重新检查会话</button>
      </div>
      <CommunityDialog v-if="server" :title="server.title || '服务器访问'" @close="server = null">
        <ServerRulesPanel
          :initial-server="server.id"
          :initial-status="server.detail"
          @application-submitted="applicationSubmitted"
          @access-changed="refreshServers"
        />
      </CommunityDialog>
      <CommunityDialog v-if="announcement && entry?.principalId" title="社区公告" @close="announcement = null">
        <NuxtLink class="more" :to="{ path: '/announcements', query: { id: announcement.id } }">在公告中心查看</NuxtLink>
        <AnnouncementDetail :id="announcement.id" :principal-id="entry.principalId" />
      </CommunityDialog>
    </template>
  </div>
</template>

<style scoped>
.workspace-totals, .project-summary-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: .35rem .9rem;
}

.workspace-totals a, .project-summary-head a {
  display: inline-flex;
  align-items: center;
  gap: .3rem;
  min-block-size: 44px;
}

.workspace-bio {
  display: -webkit-box;
  overflow: hidden;
  overflow-wrap: anywhere;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.own-projects li > article { inline-size: 100%; }
.own-projects article p { margin-block: .25rem; }

.workspace-project-cover {
  max-inline-size: 8rem;
}

.workspace-project-cover:has(img) { margin-block: .3rem; }

.own-projects progress {
  inline-size: min(70%, 19rem);
  margin-inline-end: .55rem;
  accent-color: var(--color-primary);
}

.workspace h1 {
  margin-block: 0 1rem;
  font-size: 1.5rem;
}

.home-grid {
  --card-padding: clamp(1rem, 1.25vw, 1.5rem);

  display: grid;
  grid-template-columns: minmax(0, 1.85fr) minmax(290px, 1fr);
  align-items: start;
  gap: var(--content-gap);
}

.home-column {
  display: grid;
  min-width: 0;
  gap: var(--content-gap);
}

.home-profile .profile-monogram {
  width: clamp(56px, 5vw, 72px);
  height: clamp(56px, 5vw, 72px);
}

.more, .handle, .notice-link, .home-tools button {
  color: var(--color-primary-hover);
  border: 0;
  background: none;
  padding: 0;
  font-size: 0.875rem;
}

.more, .notice-link {
  display: inline-flex;
  gap: 8px;
  align-items: center;
  min-height: 44px;
  text-align: left;
}

.account-name {
  min-width: 0;
  overflow-wrap: anywhere;
}

.account-name h2 {
  margin-bottom: 6px;
  font-size: clamp(1.2rem, 1.6vw, 1.6rem);
}

.profile-actions, .home-tools {
  display: flex;
  gap: 8px 24px;
  flex-wrap: wrap;
  margin-top: 16px;
}

.profile-actions a, .home-tools button {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  font-size: 0.875rem;
}
.home-tools { justify-content: end; }

.word { white-space: nowrap; }

.quick-links {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}

.quick-links a {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 12px;
  min-height: 44px;
  border-radius: 10px;
  color: var(--color-primary-hover);
  background: var(--color-soft);
  font-size: 0.875rem;
  overflow-wrap: anywhere;
}

.home-list {
  list-style: none;
  padding: 0;
  margin: 0;
}

.home-list li {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding-block: 9px;
  overflow-wrap: anywhere;
  font-size: 0.92rem;
}
.home-list li + li { border-top: 1px solid var(--color-border); }

.access-action {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  flex-shrink: 0;
  background: none;
  border: 0;
  padding: 0;
  cursor: pointer;
}
.access-action:hover { text-decoration: underline; }
.home-list .status-tag, .home-list time { flex-shrink: 0; }

.home-list time, .identity-link small {
  color: var(--color-muted);
  font-size: 0.8125rem;
}

.identity-link {
  display: grid;
  align-content: center;
  min-block-size: 44px;
}

.home-list a:hover, .profile-actions a:hover, .home-tools button:hover, .notice-link:hover {
  color: var(--color-primary-hover);
  text-decoration: underline;
}
.quick-links a:hover { background: var(--color-soft-hover); }

@media (width <= 400px) {
  .quick-links a {
    padding: 8px;
    gap: 5px;
    font-size: 0.8125rem;
  }
}

@media (width <= 840px) {
  .home-grid {
    grid-template-columns: minmax(0, 1fr);
    gap: 16px;
  }
  .home-grid :deep(.surface-card) { padding: 16px; }
  .home-list li { flex-wrap: wrap; }
  .home-tools { justify-content: center; }
}
</style>
