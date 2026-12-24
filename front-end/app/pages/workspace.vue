<script setup lang="ts">
import type { Section, SummaryCard } from '~/utils/overview'

definePageMeta({ middleware: ['session'] })
useHead({ title: '工作台 · LAS LOG' })
const session = useSession()
const state = session.state
const { state: overview, busy, refresh } = useOverview()
const entry = computed(() => overview.value?.entry)
const profile = computed(() => overview.value?.sections.PROFILE?.items[0])
const accountName = computed(() => profile.value?.title || (state.value.status === 'authenticated' ? state.value.user.username : ''))
const ready = computed(() => entry.value?.initialization.state === 'READY')
const server = ref<SummaryCard | null>(null)
const announcement = ref<SummaryCard | null>(null)
const date = new Intl.DateTimeFormat('zh-CN', { year: 'numeric', month: '2-digit', day: '2-digit' })
const titles: Record<string, string> = { ACTIVE: '进行中', DRAFT: '草稿', ARCHIVED: '已归档', PUBLISHED: '已发布', URGENT: '紧急', IMPORTANT: '重要', NORMAL: '公告' }
const lists: { section: Section, title: string, icon: string, path: string, empty: string }[] = [
  { section: 'SERVERS', title: '服务器', icon: 'server', path: '/servers', empty: '当前没有可以预览的服务器。' },
  { section: 'ANNOUNCEMENTS', title: '社区公告', icon: 'bell', path: '/announcements', empty: '暂无已发布的平台公告。' },
  { section: 'IDENTITIES', title: 'Minecraft 账号', icon: 'cube', path: '/me/security', empty: '还没有绑定游戏账号。' },
  { section: 'PROJECTS', title: '我的项目', icon: 'cube', path: '/projects', empty: '还没有参与项目。' },
  { section: 'WORKS', title: '我的作品', icon: 'file', path: '/works', empty: '还没有创建作品。' },
]
const copied = ref('')
async function copyHandle() {
  const handle = profile.value?.detail
  if (!handle) return
  try { await navigator.clipboard.writeText('@' + handle); copied.value = '已复制' }
  catch { copied.value = '请手动复制' }
}
watch(overview, () => { server.value = null; announcement.value = null; copied.value = '' })
</script>

<template>
  <div class="workspace">
    <h1 class="home-title">工作台</h1>
    <SessionPanel v-if="state.status !== 'authenticated'" return-to="/workspace" />
    <template v-else>
      <div class="home-grid">
        <WorkspaceCard class="home-profile" title="个人信息" icon="user">
          <template #action><NuxtLink class="more" to="/me/profile">我的资料 <AppIcon name="arrow" :size="16" /></NuxtLink></template>
          <div class="identity-summary">
            <NuxtLink class="profile-monogram" :to="entry?.principalId && ready ? '/profiles/' + entry.principalId : '/me/profile'" aria-label="个人主页">{{ accountName.slice(0, 1).toUpperCase() }}</NuxtLink>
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
        <WorkspaceCard class="quick-menu" title="社区入口" icon="globe">
          <div class="quick-links">
            <NuxtLink to="/activity"><AppIcon name="activity" /><span>Minecraft <span class="word">活动</span></span></NuxtLink>
            <NuxtLink to="/people"><AppIcon name="users" />人员目录</NuxtLink>
            <NuxtLink to="/polls"><AppIcon name="check" />投票中心</NuxtLink>
            <NuxtLink to="/minecraft-confirm"><AppIcon name="network" />连接确认</NuxtLink>
          </div>
        </WorkspaceCard>
        <PersonalActions v-if="entry?.principalId" :key="entry.principalId" :entry="entry" compact />
        <ActivityOnlineOverview
          v-if="ready && entry?.principalId && entry.relationship !== 'UNENTERED'"
          :key="`${state.user.sub}:${entry.principalId}:${entry.relationship}`"
          class="home-server-status"
          :entry="entry"
          :rechecking="busy"
          compact
        />
        <template v-if="ready && overview">
          <WorkspaceCard v-for="group in lists" :key="group.section" :title="group.title" :icon="group.icon" :class="'block-' + group.section.toLowerCase()">
            <template #action><NuxtLink class="more" :to="group.path">查看全部 <AppIcon name="arrow" :size="16" /></NuxtLink></template>
            <p v-if="overview.sections[group.section]?.status === 'EMPTY'">{{ group.empty }}</p>
            <p v-else-if="overview.sections[group.section]?.status === 'RESTRICTED'">当前账号无权查看。</p>
            <p v-else-if="overview.sections[group.section]?.status !== 'DATA'">暂时无法读取，请稍后刷新。</p>
            <ul v-else class="home-list">
              <li v-for="row in overview.sections[group.section]?.items" :key="row.id">
                <template v-if="group.section === 'SERVERS'">
                  <NuxtLink :to="'/servers/' + row.id">{{ row.title }}</NuxtLink>
                  <button type="button" class="access-action" :aria-label="row.title + ' · 查看规则与申请'" @click="server = row">
                    <ServerAccessBadge :status="row.detail" :deadline="row.at" />
                  </button>
                </template>
                <template v-else-if="group.section === 'ANNOUNCEMENTS'">
                  <button class="notice-link" @click="announcement = row"><span :class="['status-tag', { warning: row.detail !== 'NORMAL' }]">{{ titles[row.detail ?? ''] }}</span>{{ row.title }}</button>
                  <time v-if="row.at" :datetime="row.at">{{ date.format(new Date(row.at)) }}</time>
                </template>
                <NuxtLink v-else-if="group.section === 'IDENTITIES'" to="/me/security">{{ row.title }} <span class="account-ref">{{ row.id }}</span></NuxtLink>
                <template v-else>
                  <NuxtLink :to="group.section === 'PROJECTS' ? '/projects/' + row.id : { path: '/works', query: { work: row.id } }">{{ row.title }}</NuxtLink>
                  <span class="status-tag">{{ titles[row.detail ?? ''] }}</span>
                </template>
              </li>
            </ul>
          </WorkspaceCard>
        </template>
      </div>
      <div class="home-tools">
        <button :disabled="busy" @click="refresh()">重新检查入站状态</button>
        <button @click="session.check()">重新检查会话</button>
      </div>
      <CommunityDialog v-if="server" :title="server.title || '服务器访问'" @close="server = null; refresh()">
        <ServerRulesPanel :initial-server="server.id" :initial-status="server.detail" />
      </CommunityDialog>
      <CommunityDialog v-if="announcement && entry?.principalId" title="社区公告" @close="announcement = null">
        <NuxtLink class="more" :to="{ path: '/announcements', query: { id: announcement.id } }">在公告中心查看</NuxtLink>
        <AnnouncementDetail :id="announcement.id" :principal-id="entry.principalId" />
      </CommunityDialog>
    </template>
  </div>
</template>

<style scoped>
.workspace h1 {
  margin-block: 0 1rem;
  font-size: 1.5rem;
}

.workspace {
  max-width: 1216px;
  margin-inline: auto;
}

.home-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.85fr) minmax(290px, 1fr);
  gap: 22px;
}

.home-grid :deep(.surface-card) {
  padding: 22px 26px;
  border-radius: 16px;
  box-shadow: 0 7px 30px #4e418008;
}

.home-grid :deep(.card-heading) {
  padding-bottom: 10px;
  margin-bottom: 14px;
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
  min-height: 36px;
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
  min-height: 40px;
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
  min-height: 58px;
  border-radius: 12px;
  color: var(--color-primary-hover);
  background: #f6f5ff;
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

.home-list time, .account-ref {
  color: var(--color-muted);
  font-size: 0.8125rem;
}
.account-ref { display: block; }

.home-list a:hover, .profile-actions a:hover, .home-tools button:hover, .notice-link:hover {
  color: var(--color-primary-hover);
  text-decoration: underline;
}
.quick-links a:hover { background: #ebe7ff; }

@media (width <= 400px) {
  .quick-links a {
    padding: 8px;
    gap: 5px;
    font-size: 0.8125rem;
  }
}

@media (width > 840px) {
  .personal-actions {
    grid-column: 1;
    grid-row: 2;
  }

  .home-server-status {
    grid-column: 2;
    grid-row: 2 / 4;
    align-self: start;
  }

  .block-servers {
    grid-column: 1;
    grid-row: 3;
  }

  .block-announcements {
    grid-column: 1;
    grid-row: 4;
  }
  .block-identities, .block-projects, .block-works { grid-column: 2; }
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
