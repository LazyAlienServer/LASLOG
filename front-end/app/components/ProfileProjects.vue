<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchPersonProjects, projectRelationships } from '~/utils/person-overview'
import type { PersonProjectFilters } from '~/utils/person-overview'
import { projectStatuses, projectTypes } from '~/utils/project-state'

const props = defineProps<{ person: string }>()
const emit = defineEmits<{ accessLost: [] }>()
const session = useSession()
const login = () => session.state.value.status === 'authenticated' && !session.resuming.value
  ? `${session.state.value.user.sub}:${session.resumeRevision.value}` : null
const filters = shallowRef<PersonProjectFilters>({})
const cursors = ref<(string | null)[]>([null])
const page = ref(0)
const { state, refresh } = useListQuery(signal => fetchPersonProjects(props.person, filters.value, cursors.value[page.value] ?? null, signal), login)
const data = computed(() => state.value.status === 'ready' ? state.value.data : undefined)
const busy = computed(() => state.value.status === 'loading')
const heading = useTemplateRef<HTMLHeadingElement>('heading')

function filter<K extends keyof PersonProjectFilters>(key: K, value: PersonProjectFilters[K]) {
  filters.value = { ...filters.value, [key]: value || undefined }
  cursors.value = [null]
  page.value = 0
}
function next() {
  if (data.value?.nextCursor) {
    cursors.value.splice(page.value + 1, cursors.value.length, data.value.nextCursor)
    page.value++
    heading.value?.focus()
  }
}
function previous() {
  if (page.value) { page.value--; heading.value?.focus() }
}
watch(login, () => { cursors.value = [null]; page.value = 0 }, { flush: 'sync' })
watch(state, (result) => {
  if (result.status === 'error' && result.error instanceof ApiFailure && [403, 404].includes(result.error.status ?? 0))
    emit('accessLost')
})
</script>

<template>
  <section class="profile-projects" :aria-busy="busy" aria-labelledby="person-projects-title">
    <h3 id="person-projects-title" ref="heading" tabindex="-1">参与项目</h3>
    <div class="project-filters">
      <label>归档状态<select :value="filters.lifecycle ?? ''" @change="filter('lifecycle', ($event.target as HTMLSelectElement).value as PersonProjectFilters['lifecycle'])">
        <option value="">全部</option><option value="ACTIVE">未归档</option><option value="ARCHIVED">已归档</option>
      </select></label>
      <label>项目类型<select :value="filters.projectType ?? ''" @change="filter('projectType', ($event.target as HTMLSelectElement).value as PersonProjectFilters['projectType'])">
        <option value="">全部</option><option value="UNCLASSIFIED">未分类</option>
        <option v-for="(label, key) in projectTypes" :key="key" :value="key">{{ label }}</option>
      </select></label>
      <label>业务状态<select :value="filters.businessStatus ?? ''" @change="filter('businessStatus', ($event.target as HTMLSelectElement).value as PersonProjectFilters['businessStatus'])">
        <option value="">全部</option><option value="UNCLASSIFIED">未分类</option>
        <option v-for="(label, key) in projectStatuses" :key="key" :value="key">{{ label }}</option>
      </select></label>
      <label>参与身份<select :value="filters.relationship ?? ''" @change="filter('relationship', ($event.target as HTMLSelectElement).value as PersonProjectFilters['relationship'])">
        <option value="">全部</option><option v-for="(label, key) in projectRelationships" :key="key" :value="key">{{ label }}</option>
      </select></label>
    </div>
    <p v-if="busy" role="status">正在核对可查看的参与项目…</p>
    <p v-else-if="state.status === 'error'" role="alert">暂时无法读取此范围的项目。</p>
    <p v-else-if="data && !data.items.length">此范围没有可查看的参与项目。</p>
    <ul v-else-if="data?.items.length" class="profile-project-list">
      <li v-for="project in data.items" :key="project.projectId">
        <NuxtLink class="text-link" :to="`/projects/${project.projectId}`" :prefetch="false">{{ project.name }}</NuxtLink>
        <p>{{ projectRelationships[project.relationship] }}</p>
        <ProjectBadges :state="project" :archived="project.lifecycle === 'ARCHIVED'" />
      </li>
    </ul>
    <div class="project-filters">
      <button v-if="page > 0" class="button secondary" :disabled="busy" @click="previous">上一页</button>
      <button v-if="data?.nextCursor" class="button secondary" @click="next">下一页</button>
      <button class="button secondary" :disabled="busy" @click="refresh">重新读取项目</button>
    </div>
  </section>
</template>

<style scoped>
.profile-projects { overflow-wrap: anywhere; }

.project-filters {
  display: flex;
  flex-wrap: wrap;
  align-items: end;
  gap: .6rem;
}

.project-filters label {
  display: grid;
  min-inline-size: 0;
  gap: .25rem;
}

.project-filters select {
  min-block-size: 44px;
  max-inline-size: 100%;
}

.profile-project-list {
  display: grid;
  padding-inline-start: 0;
  gap: .5rem;
  list-style: none;
}

.profile-project-list li {
  padding: .65rem;
  border: 1px solid var(--color-border);
  border-radius: .65rem;
}

.profile-project-list a {
  display: inline-flex;
  align-items: center;
  min-block-size: 44px;
}

.profile-project-list p { margin: .25rem 0; }
</style>
