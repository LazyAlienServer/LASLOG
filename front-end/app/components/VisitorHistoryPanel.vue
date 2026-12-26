<script setup lang="ts">
import { adminReference, assignmentStates, fetchAdminAssignments } from '~/utils/admin-history'
import type { AdminAssignment, HistoryPage } from '~/utils/admin-history'
import { protectedLocalTime } from '~/utils/protected-page'
import { visitorLabel, visitorScopes } from '~/utils/visitor-assignments'

const emit = defineEmits<{ selected: [row: AdminAssignment] }>()
const route = useRoute()
const scopeOptions = { SERVER: '服务器', PROJECT: '项目', WORK: '作品', ANNOUNCEMENT: '公告', POLL: '投票' }
const initialScope = typeof route.query.scopeType === 'string' && Object.hasOwn(scopeOptions, route.query.scopeType) ? route.query.scopeType : ''
const filters = reactive({ principalId: adminReference(route.query.principalId) ? route.query.principalId : '', capability: '', scopeType: initialScope,
  scopeId: initialScope && adminReference(route.query.scopeId) ? route.query.scopeId : '', state: '', term: '', expiresBefore: '' })
const page = shallowRef<HistoryPage<AdminAssignment> | null>(null)
const checkedFilters = shallowRef({ ...filters })
const cursors = ref<(string | null)[]>([null])
const currentPage = ref(0)
const busy = ref(false)
const error = ref('')
let generation = 0

async function load(index = 0) {
  if (busy.value) return
  if (index === 0) {
    checkedFilters.value = { ...filters }
    cursors.value = [null]
  }
  const checked = ++generation
  const cursor = cursors.value[index] ?? null
  page.value = null
  error.value = ''
  busy.value = true
  try {
    const result = await fetchAdminAssignments(checkedFilters.value, cursor)
    if (generation !== checked) return
    page.value = result
    currentPage.value = index
    if (result.nextCursor) cursors.value[index + 1] = result.nextCursor
  } catch {
    if (generation === checked) error.value = '记录暂不可读取。请检查筛选项（时间用 UTC）、当前权限和服务后从第一页重查。'
  } finally {
    if (generation === checked) busy.value = false
  }
}

watch(filters, () => { generation++; page.value = null; busy.value = false; error.value = '' })
watch(() => filters.scopeType, (scope) => {
  if (!scope) filters.scopeId = ''
  if (scope && visitorScopes[filters.capability] !== scope) filters.capability = ''
})
onMounted(() => { void load() })
onBeforeUnmount(() => { generation++ })
defineExpose({ reload: () => load() })
</script>

<template>
  <section class="entry-panel" aria-label="访客授权记录" :aria-busy="busy">
    <form class="entry-form" @submit.prevent="load()">
      <GovernancePersonPicker label="选择授权对象（可选）" :selected-id="filters.principalId" :disabled="busy" @selected="filters.principalId = $event.principalId" />
      <button v-if="filters.principalId" type="button" class="button secondary" @click="filters.principalId = ''">清除人员筛选</button>
      <label for="assignment-scope-type">资源类型</label>
      <select id="assignment-scope-type" v-model="filters.scopeType"><option value="">不限</option><option v-for="(label, key) in scopeOptions" :key="key" :value="key">{{ label }}</option></select>
      <label v-if="filters.scopeType" for="assignment-scope-id">资源引用（可选）</label>
      <input v-if="filters.scopeType" id="assignment-scope-id" v-model="filters.scopeId" autocomplete="off" />
      <label for="assignment-key">访客能力</label>
      <select id="assignment-key" v-model="filters.capability"><option value="">不限</option><option v-for="(scope, key) in visitorScopes" :key="key" :value="key" :disabled="!!filters.scopeType && filters.scopeType !== scope">{{ visitorLabel(key) }}</option></select>
      <label for="assignment-status">授权状态</label>
      <select id="assignment-status" v-model="filters.state"><option value="">不限</option><option v-for="(label, key) in assignmentStates" :key="key" :value="key">{{ label }}</option></select>
      <label for="assignment-term">期限类型</label>
      <select id="assignment-term" v-model="filters.term"><option value="">不限</option><option value="FINITE">有截止时间</option><option value="PERMANENT">无限期</option></select>
      <label for="assignment-before">到期早于（UTC，可留空）</label>
      <input id="assignment-before" v-model="filters.expiresBefore" placeholder="2027-01-01T00:00:00Z" autocomplete="off" />
      <button class="button secondary" :disabled="busy">查询访客授权</button>
    </form>
    <p v-if="busy" role="status">正在检查访客授权记录…</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="page && !page.items.length">当前条件下没有访客授权记录。</p>
    <ul v-if="page?.items.length" class="assignment-rows">
      <li v-for="row in page.items" :key="row.assignmentId" class="entry-confirm">
        <NuxtLink class="text-link" :to="{ path: '/admin/members', query: { principalId: row.principalId } }">{{ row.handle ? `@${row.handle}` : row.principalId }}</NuxtLink>
        <p>{{ visitorLabel(row.capability) }} · {{ assignmentStates[row.state] }}</p>
        <p class="mono-value">{{ row.scopeType }} · {{ row.scopeId }}</p>
        <p>截止：{{ row.expiresAt ? protectedLocalTime(row.expiresAt) : '无限期' }}<template v-if="row.endedAt"> · 结束：{{ protectedLocalTime(row.endedAt) }}</template></p>
        <p>来源：<NuxtLink v-if="row.invitationId" class="text-link" :to="{ path: '/admin/invitations', query: { invitation: row.invitationId } }">邀请兑换</NuxtLink><template v-else>独立授予</template></p>
        <p v-if="row.otherActiveSources">当前另有 {{ row.otherActiveSources }} 条同主体、能力与范围的有效记录。</p>
        <button v-if="row.state === 'ACTIVE'" type="button" class="button secondary" @click="emit('selected', row)">检查此记录并管理</button>
      </li>
    </ul>
    <div v-if="page && (currentPage || page.nextCursor)" class="button-row">
      <button type="button" class="button secondary" :disabled="!currentPage || busy" @click="load(currentPage - 1)">上一页</button>
      <span>第 {{ currentPage + 1 }} 页</span>
      <button type="button" class="button secondary" :disabled="!page.nextCursor || busy" @click="load(currentPage + 1)">下一页</button>
    </div>
  </section>
</template>

<style scoped>
.assignment-rows {
  display: grid;
  gap: 1rem;
  padding: 0;
  list-style: none;
}
</style>
