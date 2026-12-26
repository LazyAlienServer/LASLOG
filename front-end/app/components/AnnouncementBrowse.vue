<script setup lang="ts">
import { announcementFailure, announcementId, readAnnouncements } from '~/utils/announcements'
import { fixedBulletinScope } from '~/utils/bulletins'

const props = defineProps<{
  principalId: string, selected: string | null, serverId?: string, projectId?: string, projectCompose?: boolean,
  overview?: boolean, member?: boolean, platformAllowed?: boolean, managementConsole?: boolean,
}>()
const fixed = computed(() => fixedBulletinScope(props.serverId, props.projectId))
const serverOverview = computed(() => props.overview && fixed.value?.kind === 'SERVER')
const manages = computed(() => props.member || props.projectCompose === true)
const localMarks = useContentDraftMarks(() => props.principalId, 'announcement')
const route = useRoute()
const selected = computed(() => {
  if (fixed.value === undefined) return props.selected
  return !props.overview && fixed.value?.kind === 'SERVER' && announcementId(route.query.id) ? route.query.id.toLowerCase() : null
})
const refresh = ref(0)
const preview = shallowRef<Awaited<ReturnType<typeof readAnnouncements>> | null>(null)
const previewError = ref('')
const { detail: detailRef, location } = useBulletinDetail('announcements')
let generation = 0

async function loadPreview() {
  const scope = fixed.value
  if (!serverOverview.value || !scope) return
  const request = ++generation
  preview.value = null; previewError.value = ''
  try {
    const data = await readAnnouncements({ scopeKind: scope.kind, scopeId: scope.id }, false, null, true)
    if (request === generation) preview.value = data
  }
  catch (cause) { if (request === generation) previewError.value = announcementFailure(cause) }
}
watch(fixed, () => { generation++; void loadPreview() })
onMounted(() => { void loadPreview() })
onBeforeUnmount(() => { generation++ })
</script>

<template>
  <div class="stack-cards announcement-browse">
    <WorkspaceCard v-if="serverOverview" title="近期公告" icon="bell">
      <div v-if="previewError" class="state-message">
        <p role="alert">{{ previewError }}</p>
        <button class="button secondary" type="button" @click="loadPreview">重新读取公告</button>
      </div>
      <p v-else-if="!preview" role="status">正在读取近期公告…</p>
      <template v-else>
        <ul v-if="preview.items.length" class="announcement-items">
          <li v-for="item in preview.items" :key="item.announcementId">
            <NuxtLink class="text-link" :to="{ path: '/announcements', query: { id: item.announcementId } }">{{ item.title }}</NuxtLink>
            <span v-if="item.pinPosition" class="status-tag">置顶 {{ item.pinPosition }}</span>
            <span v-if="localMarks.has(item.announcementId)" class="status-tag">未同步云端</span>
          </li>
        </ul>
        <p v-else>暂无可展示的近期公告。</p>
        <slot name="more" />
      </template>
    </WorkspaceCard>
    <BulletinIndex v-else domain="announcements" :principal-id="principalId" :locally-edited="localMarks" :fixed="fixed" :selected="selected" :manage-allowed="!!manages" :management-console="managementConsole" :refresh="refresh" />
    <section v-if="selected" ref="detailRef" tabindex="-1" aria-label="公告详情">
      <AnnouncementDetail :id="selected" :key="`${fixed?.id ?? 'global'}:${selected}`" :principal-id="principalId" :scope="fixed ?? undefined" :return-to="location()" @changed="refresh++" />
    </section>
    <AnnouncementCompose v-if="!overview && fixed !== null && manages && (!projectId || projectCompose)" :selected="selected" :server-id="serverId" :project-id="projectId" :platform-allowed="platformAllowed" :management-console="managementConsole" @created="refresh++" />
  </div>
</template>

<style scoped>
.announcement-items {
  margin: 0;
  padding: 0;
  list-style: none;
  overflow-wrap: anywhere;
}
.announcement-items li { padding-block: .5rem; }
.announcement-items li + li { border-top: 1px solid var(--color-border); }
.announcement-items .text-link { margin-block-start: 0; }
.announcement-items .status-tag { margin-inline-start: 0.5rem; }
.announcement-browse { overflow-wrap: anywhere; }
</style>
