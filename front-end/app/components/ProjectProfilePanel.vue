<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchProjectProfile } from '~/utils/project-profile'
import type { ProjectProfile } from '~/utils/project-profile'
import { fetchProjectAuthority } from '~/utils/projects'
import type { ProjectAuthority } from '~/utils/projects'
import { fetchOwnerProposal } from '~/utils/project-owners'
import type { OwnerProposal } from '~/utils/project-owners'
import type { EntryState } from '~/utils/entry'
import { isWorkId } from '~/utils/works'

const props = defineProps<{ projectId: string, entry: EntryState }>()
const route = useRoute()
const profile = shallowRef<ProjectProfile | null>(null)
const authority = shallowRef<ProjectAuthority | null>(null)
const proposalDetail = shallowRef<OwnerProposal | null>(null)
const proposalStates = { PENDING: '待负责人回应', APPROVED: '已通过', REJECTED: '已拒绝', CANCELLED: '已撤回', STALE: '负责人范围已变化' }
const date = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' })
const busy = ref(true)
const checkingTab = ref(false)
const error = ref('')
const settingsError = ref(false)
const proposalBusy = ref(false)
const proposalError = ref('')
const confirmingExit = ref(false)
let generation = 0, proposalGeneration = 0
const tabs = { overview: '概览', activity: '动态', progress: '进度', tasks: '任务', members: '成员', works: '作品', announcements: '公告', polls: '投票', settings: '设置', proposal: '负责人提案' } as const
type Tab = keyof typeof tabs
const content = ['works', 'announcements', 'polls'] as const
const proposal = computed(() => typeof route.query.proposal === 'string' && isWorkId(route.query.proposal.toLowerCase()) ? route.query.proposal.toLowerCase() : null)
const canManage = computed(() => authority.value?.relationship === 'OWNER' || authority.value?.relationship === 'ADMINISTRATOR')
const canLeave = computed(() => authority.value?.relationship === 'MEMBER' || authority.value?.relationship === 'ADMINISTRATOR')
const formalMember = computed(() => props.entry.relationship === 'MEMBER')
const projectMember = computed(() => canManage.value || authority.value?.relationship === 'MEMBER')
const canBrowseProgress = computed(() => formalMember.value && !!profile.value?.projectType)
const canReadRoster = computed(() => formalMember.value && authority.value?.readable === true)
const creditedPerson = computed(() => {
  const value = route.query.person
  return formalMember.value && typeof value === 'string' && isWorkId(value.toLowerCase()) ? value.toLowerCase() : undefined
})
const available = computed<Tab[]>(() => [
  'overview', 'activity', ...(canBrowseProgress.value ? ['progress' as const] : []),
  ...(canBrowseProgress.value && projectMember.value ? ['tasks' as const] : []),
  ...(canReadRoster.value ? ['members' as const] : []),
  ...content, ...(canManage.value ? ['settings' as const] : []), ...(proposal.value ? ['proposal' as const] : []),
])
const tab = computed<Tab>(() => {
  const selected = route.query.tab
  if (selected === undefined && proposal.value) return 'proposal'
  return typeof selected === 'string' && Object.hasOwn(tabs, selected) && (selected !== 'proposal' || !!proposal.value) ? selected as Tab : 'overview'
})
const returnQuery = computed(() => route.query.from === 'discover' || route.query.from === 'archived' ? { view: route.query.from } : {})
const labels = { OWNER: '负责人', ADMINISTRATOR: '项目管理员', MEMBER: '项目成员', PLATFORM_REVIEW: '平台审阅', READER: '可阅读' }
const left = () => navigateTo('/projects')
useHead({ title: computed(() => `${profile.value?.name ?? '项目详情'} · LAS LOG`) })

function tabLink(selected: Tab) {
  const query = { ...route.query }
  if (selected !== 'tasks') {
    delete query.task
    delete query.grouping
    delete query.completion
    delete query.assignment
    delete query.assignee
    delete query.completedBy
    delete query.completion
  }
  if (selected !== 'works') delete query.person
  if (selected !== 'activity') delete query.post
  if (selected !== 'overview') delete query.completionId
  if (selected === 'tasks' && query.stage === undefined && query.milestone !== undefined) query.stage = query.milestone
  if (selected !== 'progress') delete query.milestone
  if (selected !== 'tasks' && selected !== 'progress') delete query.stage
  if (selected === 'overview' && !proposal.value) delete query.tab
  else query.tab = selected
  return { path: route.path, query }
}
async function inspect(retain = false, changingTab = false) {
  const stamp = ++generation
  if (!retain) profile.value = null
  if (!retain || changingTab) authority.value = null
  checkingTab.value = changingTab
  busy.value = true
  error.value = ''; settingsError.value = false
  try {
    const result = await fetchProjectProfile(props.projectId)
    if (stamp !== generation) return
    let access: ProjectAuthority | null = null
    try {
      access = await fetchProjectAuthority(props.projectId)
    } catch (failure) {
      // A denied authority read may be newer than the successful profile response.
      if (failure instanceof ApiFailure && (failure.status === 401 || failure.status === 403 || failure.status === 404)) throw failure
    }
    if (stamp !== generation) return
    if (access?.readable === false) throw new Error('Project read revoked')
    authority.value = access?.managementVersion === result.revision ? access : null
    settingsError.value = authority.value === null
    profile.value = result
  } catch {
    if (stamp === generation) {
      profile.value = null; authority.value = null
      error.value = '项目当前不可访问，或暂时无法确认。请重试，或返回项目目录。'
    }
  } finally {
    if (stamp === generation) {
      busy.value = false
      checkingTab.value = false
    }
  }
}
async function inspectProposal() {
  const stamp = ++proposalGeneration
  proposalDetail.value = null
  proposalBusy.value = false; proposalError.value = ''
  if (tab.value !== 'proposal' || !proposal.value || authority.value?.owner !== true) return
  proposalBusy.value = true
  try {
    const result = await fetchOwnerProposal(props.projectId, proposal.value)
    if (stamp === proposalGeneration) proposalDetail.value = result.proposal
  } catch {
    if (stamp === proposalGeneration) proposalError.value = '暂时无法读取此负责人提案。'
  } finally {
    if (stamp === proposalGeneration) proposalBusy.value = false
  }
}
watch(tab, () => { if (profile.value) void inspect(true, true) }, { flush: 'sync' })
watch([tab, proposal, () => authority.value?.owner], () => { void inspectProposal() })
onMounted(() => { void inspect() })
onBeforeUnmount(() => { generation++; proposalGeneration++ })
</script>

<template>
  <section class="project-detail" aria-label="项目空间">
    <NuxtLink class="detail-back" :to="{ path: '/projects', query: returnQuery }"><AppIcon name="arrow" :size="16" />返回项目</NuxtLink>
    <div v-if="!profile" class="detail-block detail-message" :aria-busy="busy">
      <h1>项目详情</h1>
      <p v-if="busy" role="status">正在读取当前可见的项目资料…</p>
      <template v-else-if="error">
        <p role="alert">{{ error }}</p>
        <button class="button secondary" @click="inspect()">重新读取项目</button>
      </template>
    </div>
    <template v-else>
      <header class="detail-header">
        <div class="detail-heading">
          <span class="project-mark"><AppIcon name="cube" :size="26" /></span>
          <div>
            <p class="eyebrow">项目空间</p>
            <h1>{{ profile.name }}</h1>
            <ProjectBadges :state="profile" />
          </div>
        </div>
        <nav class="detail-nav" aria-label="项目详情导航">
          <NuxtLink v-for="item in available" :key="item" :to="tabLink(item)" :aria-current="tab === item ? 'page' : undefined">{{ tabs[item] }}</NuxtLink>
        </nav>
      </header>

      <p v-if="checkingTab" class="detail-block" role="status">正在核对项目访问范围…</p>
      <div v-else-if="tab === 'overview'" class="detail-grid">
        <section class="detail-block introduction">
          <h2>项目介绍</h2>
          <p v-if="profile.summary" class="project-summary">{{ profile.summary }}</p>
          <p v-else>项目暂未填写简介。</p>
          <ProjectMediaPanel v-if="entry.principalId" :key="`${profile.projectId}:${entry.principalId}`" :project-id="profile.projectId" :principal="entry.principalId" />
          <LazyResourceBacklinks :id="profile.projectId" kind="project" :revision="profile.revision" />
          <LazyProjectCompletionHistory v-if="entry.principalId" :key="`${profile.projectId}:${entry.principalId}`" :project-id="profile.projectId" />
        </section>
        <aside class="detail-secondary" aria-label="项目信息和快捷入口">
          <section v-if="authority || settingsError" class="detail-block">
            <h2>你的参与</h2>
            <template v-if="authority">
              <p>{{ labels[authority.relationship] }}</p>
              <NuxtLink v-if="canManage" class="detail-link" :to="tabLink('settings')">项目设置 <AppIcon name="arrow" :size="16" /></NuxtLink>
              <button v-else-if="canLeave" class="button secondary" @click="confirmingExit = true">退出项目…</button>
            </template>
            <template v-else>
              <p>暂时无法确认你的项目权限。</p>
              <button class="button secondary" @click="inspect(true)">重新检查</button>
            </template>
          </section>
          <section class="detail-block">
            <h2>项目协作</h2>
            <NuxtLink v-if="canBrowseProgress" class="detail-link" :to="tabLink('progress')"><AppIcon name="cube" :size="17" /> 项目进度 <AppIcon name="arrow" :size="16" /></NuxtLink>
            <NuxtLink v-if="canBrowseProgress && projectMember" class="detail-link" :to="tabLink('tasks')"><AppIcon name="check" :size="17" /> 项目任务 <AppIcon name="arrow" :size="16" /></NuxtLink>
            <NuxtLink class="detail-link" :to="tabLink('works')"><AppIcon name="file" :size="17" /> 项目作品 <AppIcon name="arrow" :size="16" /></NuxtLink>
            <NuxtLink class="detail-link" :to="tabLink('announcements')"><AppIcon name="bell" :size="17" /> 项目公告 <AppIcon name="arrow" :size="16" /></NuxtLink>
            <NuxtLink class="detail-link" :to="tabLink('polls')"><AppIcon name="check" :size="17" /> 项目投票 <AppIcon name="arrow" :size="16" /></NuxtLink>
          </section>
        </aside>
      </div>
      <section v-else-if="tab === 'settings'" class="detail-block detail-settings" :aria-busy="busy">
        <h2>项目设置</h2>
        <template v-if="canManage && authority">
          <ProjectBusinessStatePanel
            v-if="entry.principalId && (authority.classificationAvailable || authority.businessStatusManage)"
            :profile="profile" :principal-id="entry.principalId" @changed="inspect(true)"
          />
          <p v-else>当前没有可用的分类或业务状态操作。</p>
          <div class="actions">
            <NuxtLink class="detail-link" :to="{ path: '/manage/projects', query: { project: profile.projectId } }">更多治理设置 <AppIcon name="arrow" :size="16" /></NuxtLink>
            <button class="button secondary" :disabled="busy" @click="inspect(true)">刷新项目状态</button>
          </div>
          <button v-if="canLeave" class="button secondary" @click="confirmingExit = true">退出项目…</button>
        </template>
        <p v-else-if="busy" role="status">正在确认项目设置权限…</p>
        <template v-else-if="settingsError"><p role="alert">暂时无法确认项目设置权限。</p><button class="button secondary" @click="inspect(true)">重新检查</button></template>
        <p v-else>当前账号没有项目设置权限。</p>
      </section>
      <section v-else-if="tab === 'proposal'" class="detail-block" aria-labelledby="project-proposal-title" :aria-busy="busy || proposalBusy">
        <h2 id="project-proposal-title">负责人提案</h2>
        <template v-if="proposalDetail">
          <p><strong>{{ proposalStates[proposalDetail.state] }}</strong> · 提出于 {{ date.format(new Date(proposalDetail.createdAt)) }}</p>
          <NuxtLink class="button secondary" :to="{ path: '/manage/projects', query: { project: profile.projectId, proposal: proposalDetail.proposalId } }">前往治理核对提案</NuxtLink>
        </template>
        <p v-else-if="busy || proposalBusy" role="status">正在确认提案访问权限…</p>
        <template v-else-if="proposalError || settingsError"><p role="alert">{{ proposalError || '暂时无法确认这项提案的项目权限。' }}</p><button class="button secondary" @click="settingsError ? inspect(true) : inspectProposal()">重新检查提案</button></template>
        <p v-else role="alert">当前账号不能查看此负责人提案。</p>
      </section>
      <section v-else-if="entry.initialization.state === 'PENDING_INITIALIZATION'" class="detail-block">
        <h2>请先完成本人资料初始化</h2>
        <NuxtLink class="detail-link" to="/me/profile">前往本人资料 <AppIcon name="arrow" :size="16" /></NuxtLink>
      </section>
      <LazyProjectActivityPanel v-else-if="tab === 'activity'" :key="profile.projectId" :project-id="profile.projectId" />
      <LazyProjectWorkProgress v-else-if="tab === 'progress' && canBrowseProgress" :project-id="profile.projectId" :principal="entry.principalId" />
      <LazyProjectWorkTasks v-else-if="tab === 'tasks' && canBrowseProgress && projectMember" :project-id="profile.projectId" :principal="entry.principalId" />
      <LazyProjectMembersPanel v-else-if="tab === 'members' && canReadRoster" :project-id="profile.projectId" />
      <section v-else-if="tab === 'members'" class="detail-block"><p role="status">当前无法读取项目成员。</p></section>
      <section v-else-if="tab === 'progress' || tab === 'tasks'" class="detail-block">
        <p v-if="formalMember && !profile.projectType" role="status">此项目尚未分类，暂不能查看进度或任务。</p>
        <p v-else-if="formalMember && !authority" role="status">暂时无法确认查看此项目进度或任务的权限。</p>
        <p v-else role="status">当前账号没有查看此项目进度或任务的权限。</p>
      </section>
      <WorkLibrary v-else-if="tab === 'works'" :key="`${profile.projectId}:${creditedPerson ?? ''}`" :member="formalMember" :principal="entry.principalId" :project="profile.projectId" :person="creditedPerson" :project-create="formalMember && !!authority?.mutable && projectMember" />
      <AnnouncementBrowse v-else-if="tab === 'announcements' && entry.principalId" :principal-id="entry.principalId" :selected="null" :project-id="profile.projectId" :project-compose="canManage && !!authority?.mutable" />
      <PollWorkspace v-else-if="tab === 'polls'" :entry="entry" :project-id="profile.projectId" :project-compose="canManage && !!authority?.mutable" />
      <CommunityDialog v-if="confirmingExit && canLeave" title="退出项目" @close="confirmingExit = false">
        <ProjectMembershipExitPanel :project-id="profile.projectId" @left="left" />
      </CommunityDialog>
    </template>
  </section>
</template>

<style scoped>
.project-detail {
  display: grid;
  gap: .85rem;
}

.detail-back, .detail-link {
  display: flex;
  inline-size: fit-content;
  align-items: center;
  gap: .55rem;
  min-block-size: 2.75rem;
  color: var(--color-primary-hover);
  font-size: .875rem;
  font-weight: 600;
}
.detail-back svg { transform: rotate(180deg); }
.detail-link:hover, .detail-back:hover { text-decoration: underline; }

.detail-header, .detail-block {
  min-inline-size: 0;
  border: 1px solid var(--color-border);
  border-radius: 1rem;
  background: var(--color-surface);
  overflow-wrap: anywhere;
}

.detail-heading {
  display: flex;
  align-items: center;
  gap: .85rem;
  padding: clamp(.85rem, 2vw, 1.25rem);
}

.detail-heading h1 {
  margin-block: .15rem .3rem;
  font-size: clamp(1.45rem, 3vw, 2.2rem);
}

.project-mark {
  display: grid;
  place-items: center;
  flex: none;
  inline-size: 3.1rem;
  block-size: 3.1rem;
  border-radius: .8rem;
  background: var(--color-soft);
  color: var(--color-primary-hover);
}

.detail-nav {
  display: flex;
  flex-wrap: wrap;
  gap: 0 .65rem;
  padding-inline: .85rem;
  border-block-start: 1px solid var(--color-border);
}

.detail-nav a {
  display: inline-flex;
  align-items: center;
  min-block-size: 3rem;
  padding-inline: .45rem;
  border-block-end: 3px solid transparent;
  color: var(--color-muted);
  font-weight: 600;
}

.detail-nav a[aria-current='page'] {
  border-block-end-color: var(--color-primary);
  color: var(--color-primary-hover);
}
.detail-nav a:hover { color: var(--color-primary-hover); }

.detail-grid, .detail-secondary {
  display: grid;
  gap: .85rem;
  align-items: start;
}

.detail-block {
  display: grid;
  justify-items: start;
  gap: .65rem;
  padding: clamp(.85rem, 2vw, 1.25rem);
}
.detail-block h2 { font-size: 1.05rem; }
.detail-block p { color: var(--color-muted); }
.detail-message h1 { font-size: 1.35rem; }

.detail-grid aside .detail-link {
  inline-size: 100%;
  border-block-start: 1px solid var(--color-border);
}
.detail-grid aside .detail-link svg:last-child { margin-inline-start: auto; }

.project-summary {
  max-inline-size: 64ch;
  white-space: pre-wrap;
}
.detail-settings > :deep(section) { inline-size: 100%; }

@media (width >= 48rem) {
  .detail-grid { grid-template-columns: minmax(0, 1.9fr) minmax(14rem, 1fr); }
}
</style>
