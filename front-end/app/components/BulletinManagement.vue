<script setup lang="ts">
import { announcementId } from '~/utils/announcements'
import type { BulletinDomain } from '~/utils/bulletins'
import type { EntryState } from '~/utils/entry'

const props = defineProps<{ domain: BulletinDomain }>()
const route = useRoute()
const overview = useOverview()
const viewKey = useKeptSessionViewKey()
const retainedSession = useProjectViewSession()
watch(() => retainedSession.value.revision, () => {
  if (retainedSession.value.path === route.path) void overview.refresh()
})
const announcements = computed(() => props.domain === 'announcements')
const name = computed(() => announcements.value ? '公告' : '投票')
const selected = computed(() => announcementId(route.query.id) ? route.query.id.toLowerCase() : null)
const checkAvailable = computed(() => {
  const status = overview.state.value?.sections.MANAGEMENT?.status
  return status !== undefined && status !== 'UNAVAILABLE'
})

function consoleAccess(entry: EntryState) {
  return entry.relationship === 'MEMBER' && overview.state.value?.entry.principalId === entry.principalId
    && (overview.canManage('PLATFORM') || overview.canManage('SERVER'))
}
</script>

<template>
  <ManagementArea :title="`${name}管理`" :description="`筛选你在平台、服务器与项目中可直接管理的${name}。`" :administrator="false">
    <EntryAccess v-slot="{ entry }" :key="viewKey" initialized refresh-on-resume>
      <template v-if="entry.principalId && consoleAccess(entry)">
        <template v-if="announcements">
          <AnnouncementBrowse :key="entry.principalId" :principal-id="entry.principalId" :selected="selected" :platform-allowed="entry.administrator" member management-console />
          <p v-if="route.query.id !== undefined && !selected" class="state-message" role="alert">公告链接无效。请选择列表中的公告。</p>
        </template>
        <PollWorkspace v-else :key="entry.principalId" :entry="entry" management-console />
      </template>
      <p v-else-if="overview.busy.value" class="state-message" role="status">正在核验管理空间权限…</p>
      <div v-else class="state-message">
        <h2>{{ checkAvailable ? '当前账号没有此管理空间权限' : '暂无法核验管理空间权限' }}</h2>
        <p v-if="checkAvailable">只有当前平台管理员或服务器管理员可使用此管理入口。项目管理员仍可在{{ name }}中心管理获委派的内容。</p>
        <p v-else>请重新核验，或前往业务页面按当前权限查看。</p>
        <NuxtLink :to="{ path: `/${domain}`, query: { view: 'manage' } }" class="button secondary">去{{ name }}中心</NuxtLink>
        <button v-if="!checkAvailable" type="button" class="button secondary" @click="overview.refresh()">重新核验</button>
      </div>
    </EntryAccess>
  </ManagementArea>
</template>
