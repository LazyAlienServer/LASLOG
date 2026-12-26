<script setup lang="ts">
import { announcementFailure, announcementScope, readAnnouncements } from '~/utils/announcements'
import type { Scope, ScopeKind } from '~/utils/announcements'
import { fetchProjects } from '~/utils/projects'
import { fetchAvailableServers } from '~/utils/server-rules'
import { fetchManagedServers } from '~/utils/servers'

const props = defineProps<{ principalId: string, selected: string | null, serverId?: string, overview?: boolean }>()
const localMarks = useContentDraftMarks(() => props.principalId, 'announcement')
const scopeKind = ref<ScopeKind>('PLATFORM')
const scopeId = ref('')
const archived = ref(false)
const page = shallowRef<Awaited<ReturnType<typeof readAnnouncements>> | null>(null)
const visibleItems = computed(() => [...(page.value?.items ?? [])].sort((a, b) => (a.pinPosition ?? 4) - (b.pinPosition ?? 4)))
const current = shallowRef<{ scope: Scope, archived: boolean } | null>(null)
const busy = ref(false)
const error = ref('')
const options = shallowRef<{ id: string, name: string }[]>([])
const optionsState = ref('')
const choosing = ref(false)
const projectCursor = ref<string | null>(null)
let generation = 0
let pickerGeneration = 0
const detailRef = ref<HTMLElement | null>(null)

async function browse(next: string | null = null) {
  let checked
  try {
    checked = next && current.value ? current.value : {
      scope: props.serverId ? announcementScope('SERVER', props.serverId) : announcementScope(scopeKind.value, scopeId.value.trim()),
      archived: archived.value,
    }
  }
  catch { error.value = '请选择作用域，服务器和项目必须提供有效标识。'; return }
  const request = ++generation
  busy.value = true; error.value = ''; page.value = null
  try {
    const result = await readAnnouncements(checked.scope, checked.archived, next, props.overview)
    if (request !== generation) return
    current.value = checked; page.value = result
  }
  catch (cause) { if (request === generation) error.value = announcementFailure(cause) }
  finally { if (request === generation) busy.value = false }
}
async function discover(next: string | null = null) {
  const kind = scopeKind.value
  const request = ++pickerGeneration
  choosing.value = true; options.value = []; optionsState.value = ''; projectCursor.value = null
  try {
    if (kind === 'PROJECT') {
      const result = await fetchProjects('READABLE', next)
      if (request !== pickerGeneration) return
      options.value = result.items.map(item => ({ id: item.projectId, name: item.name }))
      projectCursor.value = result.nextCursor
    }
    else if (kind === 'SERVER') {
      const [available, managed] = await Promise.allSettled([fetchAvailableServers(), fetchManagedServers()])
      if (request !== pickerGeneration) return
      const entries = new Map<string, string>()
      if (available.status === 'fulfilled') for (const item of available.value.items) entries.set(item.serverId, item.name)
      if (managed.status === 'fulfilled') for (const item of managed.value.items) entries.set(item.serverId, item.name)
      if (available.status === 'rejected' && managed.status === 'rejected') throw available.reason
      options.value = [...entries].map(([id, name]) => ({ id, name }))
      if (available.status === 'rejected' || managed.status === 'rejected') optionsState.value = '部分服务器来源不可用。也可输入已知服务器标识。'
    }
    if (!options.value.length && !optionsState.value) optionsState.value = '本页无可选作用域。也可输入已知作用域标识。'
  }
  catch (cause) { if (request === pickerGeneration) optionsState.value = announcementFailure(cause) }
  finally { if (request === pickerGeneration) choosing.value = false }
}
watch(scopeKind, () => {
  pickerGeneration++; choosing.value = false; options.value = []; optionsState.value = ''; projectCursor.value = null; scopeId.value = ''
}, { flush: 'sync' })
watch(() => props.selected, async (id) => { if (id) { await nextTick(); detailRef.value?.focus() } })
onMounted(() => { void browse() })
onBeforeUnmount(() => { generation++; pickerGeneration++ })
</script>

<template>
  <div class="stack-cards announcement-browse">
    <WorkspaceCard :title="overview ? '近期公告' : serverId ? '服务器公告' : '公告列表'" icon="bell">
      <form v-if="!overview" class="announcement-filter" @submit.prevent="browse()">
        <template v-if="!serverId">
        <label>作用域 <select v-model="scopeKind" :disabled="busy"><option value="PLATFORM">平台</option><option value="SERVER">服务器</option><option value="PROJECT">项目</option></select></label>
        <template v-if="scopeKind !== 'PLATFORM'">
          <label>作用域标识 <input v-model.trim="scopeId" required maxlength="36" :disabled="busy" autocomplete="off" spellcheck="false"/></label>
          <div class="actions">
            <button type="button" class="button secondary" :disabled="choosing || busy" @click="discover()">查看可选作用域</button>
            <button v-if="projectCursor" type="button" class="button secondary" :disabled="choosing || busy" @click="discover(projectCursor)">下一页项目</button>
          </div>
          <p v-if="choosing" role="status">正在读取可选作用域…</p>
          <p v-else-if="optionsState" role="status">{{ optionsState }}</p>
          <label v-if="options.length">快速选择 <select :value="options.some(option => option.id === scopeId) ? scopeId : ''" :disabled="busy" @change="scopeId = ($event.target as HTMLSelectElement).value"><option value="">请选择</option><option v-for="option in options" :key="option.id" :value="option.id">{{ option.name }}</option></select></label>
        </template>
        </template>
        <label><input v-model="archived" type="checkbox" :disabled="busy"/> 包含归档公告</label>
        <div class="actions"><button class="button primary" :disabled="busy">读取公告</button></div>
      </form>
      <p v-if="busy" class="state-message" role="status">正在读取当前可见公告…</p>
      <div v-else-if="error" class="state-message">
        <p role="alert">{{ error }}</p>
        <button v-if="overview" class="button secondary" type="button" @click="browse()">重新读取公告</button>
      </div>
      <template v-else-if="page && current">
        <p v-if="!serverId" class="caption">当前结果：{{ { PLATFORM: '平台', SERVER: '服务器', PROJECT: '项目' }[current.scope.scopeKind] }}<span v-if="current.scope.scopeId"> · {{ current.scope.scopeId }}</span> · {{ current.archived ? '含归档' : '不含归档' }}</p>
        <ul v-if="page.items.length" class="announcement-items">
          <li v-for="item in visibleItems" :key="item.announcementId">
            <NuxtLink class="text-link" :to="{ path: '/announcements', query: { id: item.announcementId } }" :aria-current="item.announcementId === selected ? 'true' : undefined">{{ item.title ?? '已撤回公告' }}</NuxtLink>
            <span v-if="item.pinPosition" class="status-tag">置顶 {{ item.pinPosition }}</span>
            <span v-if="localMarks.has(item.announcementId)" class="status-tag">未同步云端</span>
            <span class="status-tag">{{ { DRAFT: '草稿', PUBLISHED: '已发布', ARCHIVED: '已归档', WITHDRAWN: '已撤回' }[item.state] }}</span>
            <span v-if="item.priority !== 'NORMAL'" class="status-tag">{{ item.priority === 'URGENT' ? '紧急' : '重要' }}</span>
          </li>
        </ul>
        <p v-else role="status">{{ overview ? '暂无可展示的近期公告。' : page.nextCursor ? '本页无可读公告，仍可继续查询。' : '本页没有可读公告。' }}</p>
        <div v-if="page.nextCursor" class="actions"><button class="button secondary" @click="browse(page.nextCursor)">下一页公告</button></div>
        <slot name="more" />
      </template>
    </WorkspaceCard>
    <section v-if="selected" ref="detailRef" tabindex="-1" aria-label="公告详情">
      <AnnouncementDetail :id="selected" :key="selected" :principal-id="principalId" @changed="browse()" />
    </section>
    <AnnouncementCompose v-if="!serverId" :selected="selected" @created="browse()" />
  </div>
</template>

<style scoped>
.announcement-filter {
  display: grid;
  gap: .75rem;
}
.announcement-filter label { display: block; }

.announcement-filter input:not([type="checkbox"]), .announcement-filter select {
  max-width: 100%;
  min-height: 44px;
}

.announcement-items {
  margin: 0;
  padding: 0;
  list-style: none;
  overflow-wrap: anywhere;
}
.announcement-items li + li { border-top: 1px solid var(--color-border); }
.announcement-items .text-link { margin-block-start: 0; }
.announcement-items .status-tag { margin-inline-start: 0.5rem; }
.announcement-browse { overflow-wrap: anywhere; }
</style>
