<script setup lang="ts">
import { fetchProjectRoster, projectRosterRoles } from '~/utils/project-roster'
import type { ProjectParticipant, ProjectRoster, ProjectRosterRole } from '~/utils/project-roster'

const props = defineProps<{ projectId: string }>()
const role = ref<ProjectRosterRole | ''>('')
const q = ref('')
const page = shallowRef<ProjectRoster | null>(null)
const busy = ref(false)
const error = ref(false)
let generation = 0
let submitted: { role: ProjectRosterRole | '', q: string } = { role: '', q: '' }
const date = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium' })

function link(person: ProjectParticipant, view: 'assignee' | 'completedBy' | 'person') {
  return { path: `/projects/${props.projectId}`, query: { tab: view === 'person' ? 'works' : 'tasks', [view]: person.principalId } }
}

async function read(next = false) {
  if (next && (!page.value?.nextCursor || busy.value)) return
  const cursor = next ? page.value!.nextCursor : null
  if (!next) submitted = { role: role.value, q: q.value }
  const stamp = ++generation
  page.value = null
  busy.value = true
  error.value = false
  try {
    const result = await fetchProjectRoster(props.projectId, submitted.role, submitted.q, cursor)
    if (stamp === generation) page.value = result
  } catch {
    if (stamp === generation) error.value = true
  } finally {
    if (stamp === generation) busy.value = false
  }
}
watch(() => props.projectId, () => {
  role.value = ''
  q.value = ''
  void read()
}, { immediate: true, flush: 'sync' })
onBeforeUnmount(() => { generation++ })
</script>

<template>
  <section class="entry-panel project-roster" aria-labelledby="project-roster-heading" :aria-busy="busy">
    <h2 id="project-roster-heading">项目成员</h2>
    <form class="roster-search" @submit.prevent="read()">
      <label>搜索成员 <input v-model="q" maxlength="64" autocomplete="off" placeholder="昵称或 @用户标识" /></label>
      <label>项目身份
        <select v-model="role">
          <option value="">所有身份</option>
          <option v-for="(label, key) in projectRosterRoles" :key="key" :value="key">{{ label }}</option>
        </select>
      </label>
      <button class="button secondary">搜索</button>
    </form>
    <p v-if="busy" role="status">正在核对权限并读取成员…</p>
    <p v-if="error" role="alert">暂时无法读取成员名单。请重新搜索或检查当前项目访问权限。</p>
    <template v-if="page">
      <p role="status">共 {{ page.counts.total }} 人 · 负责人 {{ page.counts.owners }} · 管理员 {{ page.counts.administrators }} · 普通成员 {{ page.counts.members }}</p>
      <p v-if="!page.items.length">没有符合条件的成员。</p>
      <ul v-else class="roster-list">
        <li v-for="person in page.items" :key="person.principalId" class="roster-row">
          <div class="roster-identity">
            <img v-if="person.hasAvatar" :src="`/api/v1/profiles/${person.principalId}/thumbnail`" alt="" width="48" height="48" loading="lazy" />
            <div>
              <NuxtLink class="text-link" :to="`/profiles/${person.principalId}`">{{ person.displayName || `@${person.handle}` }}</NuxtLink>
              <span v-if="person.displayName" class="roster-handle">@{{ person.handle }}</span>
              <span class="roster-role">{{ projectRosterRoles[person.role] }}</span>
              <time :datetime="person.joinedAt">加入于 {{ date.format(new Date(person.joinedAt)) }}</time>
            </div>
          </div>
          <dl class="roster-stats">
            <div v-if="person.assignedTasks !== null"><dt>负责中</dt><dd><NuxtLink class="text-link" :to="link(person, 'assignee')" :aria-label="`${person.displayName || person.handle}负责中任务 ${person.assignedTasks} 项`">{{ person.assignedTasks }}</NuxtLink></dd></div>
            <div v-if="person.completedTasks !== null"><dt>已完成</dt><dd><NuxtLink class="text-link" :to="link(person, 'completedBy')" :aria-label="`${person.displayName || person.handle}已完成任务 ${person.completedTasks} 项`">{{ person.completedTasks }}</NuxtLink></dd></div>
            <div><dt>参与作品</dt><dd><NuxtLink class="text-link" :to="link(person, 'person')" :aria-label="`${person.displayName || person.handle}参与作品 ${person.creditedWorks} 项`">{{ person.creditedWorks }}</NuxtLink></dd></div>
          </dl>
        </li>
      </ul>
      <button v-if="page.nextCursor" class="button secondary" :disabled="busy" @click="read(true)">读取下一页成员</button>
    </template>
  </section>
</template>

<style scoped>
.roster-search,
.roster-stats,
.roster-identity {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.75rem;
}

.roster-search label {
  display: grid;
  gap: 0.25rem;
}

.roster-search button {
  align-self: end;
}

.roster-list {
  display: grid;
  margin: 0;
  padding: 0;
  list-style: none;
}

.roster-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  padding-block: 0.75rem;
  border-block-start: 1px solid var(--color-border);
}

.roster-identity img {
  border-radius: 50%;
  object-fit: cover;
}

.roster-handle,
.roster-role {
  margin-inline-start: 0.5rem;
}

.roster-identity time {
  display: block;
}

.roster-stats {
  margin: 0;
}

.roster-stats dd {
  margin: 0;
  font-variant-numeric: tabular-nums;
}
</style>
