<script setup lang="ts">
import { adminReference } from '~/utils/admin-history'
import { ApiFailure } from '~/utils/api'
import { personName } from '~/utils/known-principals'
import { fetchGovernancePeople, fetchManagedPerson } from '~/utils/people'
import type { GovernancePeopleState, GovernancePerson, PeopleRelationship } from '~/utils/people'

const props = defineProps<{ viewer: string }>()
const route = useRoute()
const router = useRouter()
const session = useSession()
const history = useState<{ viewer: string; signature: string; cursors: (string | null)[]; index: number } | null>('managed-people-window', () => null)
const filters = reactive({ q: '', relationship: '' as PeopleRelationship | '', state: '' as GovernancePeopleState | '' })
const exact = ref('')
const page = shallowRef<Awaited<ReturnType<typeof fetchGovernancePeople>> | null>(null)
const index = ref(0)
const busy = ref(false)
const error = ref('')
const drawer = ref('')
const quick = shallowRef<GovernancePerson | null>(null)
const drawerError = ref(false)
let generation = 0
let drawerGeneration = 0

function readFilters(): { q: string; relationship: PeopleRelationship | ''; state: GovernancePeopleState | '' } {
  const q = route.query.q
  const relation = route.query.relationship
  const state = route.query.state
  return {
    q: typeof q === 'string' ? Array.from(q).slice(0, 64).join('') : '',
    relationship: relation === 'MEMBER' || relation === 'VISITOR' ? relation : '',
    state: state === 'NORMAL' || state === 'SUSPENDED' || state === 'PENDING_INITIALIZATION' ? state : '',
  }
}

function signature() { return JSON.stringify(readFilters()) }

async function load(direction: number | null = null) {
  const selected = readFilters()
  const key = signature()
  const saved = history.value
  const same = saved?.viewer === props.viewer && saved.signature === key
  const cursors = same ? [...saved.cursors] : [null]
  const next = direction === null ? (same ? saved.index : 0) : index.value + direction
  if (direction === 1 && page.value?.nextCursor) cursors[next] = page.value.nextCursor
  if (next < 0 || next >= cursors.length) return
  const request = ++generation
  page.value = null
  error.value = ''
  busy.value = true
  try {
    const result = await fetchGovernancePeople(selected.q, selected.relationship, selected.state, '', cursors[next] ?? null)
    if (request !== generation) return
    index.value = next
    history.value = { viewer: props.viewer, signature: key, cursors, index: next }
    page.value = result
  } catch (failure) {
    if (request !== generation) return
    const status = failure instanceof ApiFailure ? failure.status : 0
    error.value = (status === 400 || status === 422) && next > 0
      ? '续页已失效，请从第一页重新查询。'
      : '无法读取治理目录。请确认当前管理员权限后重试。'
    history.value = null
    index.value = 0
  } finally {
    if (request === generation) busy.value = false
  }
}

async function search() {
  const query = Object.fromEntries(Object.entries(filters).map(([key, value]) => [key, value.trim()]).filter(([, value]) => value))
  if (JSON.stringify(query) === JSON.stringify(Object.fromEntries(Object.entries(readFilters()).filter(([, value]) => value)))) {
    history.value = null
    await load()
  } else await router.push({ path: '/admin/members', query })
}

function detailPath(principalId: string) {
  return { path: `/admin/members/${principalId}`, query: Object.fromEntries(Object.entries(readFilters()).filter(([, value]) => value)) }
}

function closeDrawer() {
  drawerGeneration++
  drawer.value = ''
  quick.value = null
  drawerError.value = false
}

async function readQuick(id: string) {
  closeDrawer()
  drawer.value = id
  const request = drawerGeneration
  try {
    const result = await fetchManagedPerson(id, props.viewer)
    if (request === drawerGeneration) quick.value = result
  } catch {
    if (request === drawerGeneration) drawerError.value = true
  }
}

const sessionSubject = session.state.value.status === 'authenticated' ? session.state.value.user.sub : null
watch(session.state, state => {
  if (state.status === 'authenticated' && state.user.sub === sessionSubject) return
  generation++
  page.value = null
  // A route navigation also rechecks the session. Keep only the opaque continuation
  // during that transient state; the server still binds it to the qualified login.
  if (state.status !== 'checking') history.value = null
  closeDrawer()
}, { flush: 'sync' })
watch(signature, () => {
  Object.assign(filters, readFilters())
  closeDrawer()
  void load()
})
onMounted(() => {
  Object.assign(filters, readFilters())
  void load()
})
onBeforeUnmount(() => { generation++; closeDrawer() })
</script>

<template>
  <section class="entry-panel" aria-label="平台治理人员查询" :aria-busy="busy">
    <form class="entry-form" @submit.prevent="search">
      <label for="member-query">按 @handle 或昵称搜索</label>
      <input id="member-query" v-model="filters.q" maxlength="64" type="search" autocomplete="off" />
      <label for="member-relationship">平台关系</label>
      <select id="member-relationship" v-model="filters.relationship"><option value="">成员和访客</option><option value="MEMBER">成员</option><option value="VISITOR">访客</option></select>
      <label for="member-state">访问状态</label>
      <select id="member-state" v-model="filters.state"><option value="">全部可读状态</option><option value="NORMAL">正常</option><option value="SUSPENDED">已暂停</option><option value="PENDING_INITIALIZATION">待初始化</option></select>
      <button class="button secondary" :disabled="busy">搜索人员</button>
    </form>
    <div v-if="busy" role="status">正在读取此页人员…</div>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="page && !page.items.length" role="status">本页没有匹配的人员。</p>
    <ul v-if="page?.items.length" class="member-list">
      <li v-for="person in page.items" :key="person.principalId" class="entry-confirm">
        <ManagedMemberSummary :person="person" compact />
        <div class="member-actions">
          <button type="button" class="button secondary" :aria-label="`快速查看 ${personName(person)}`" @click="readQuick(person.principalId)">快速查看</button>
          <NuxtLink class="text-link" :to="detailPath(person.principalId)" :aria-label="`管理详情 ${personName(person)}`" no-prefetch>管理详情</NuxtLink>
        </div>
      </li>
    </ul>
    <div v-if="page && (index > 0 || page.nextCursor)" class="member-actions">
      <button type="button" class="button secondary" :disabled="index === 0" @click="load(-1)">上一页</button>
      <button type="button" class="button secondary" :disabled="!page.nextCursor" @click="load(1)">下一页</button>
    </div>
    <details class="entry-form">
      <summary>通过主体引用打开详情</summary>
      <label for="member-reference">LAS LOG 主体引用</label>
      <input id="member-reference" v-model.trim="exact" maxlength="36" autocomplete="off" spellcheck="false" />
      <NuxtLink v-if="adminReference(exact)" class="text-link" :to="detailPath(exact)" no-prefetch>核对该人员</NuxtLink>
      <NuxtLink class="text-link" :to="detailPath('me')" no-prefetch>我的管理详情</NuxtLink>
    </details>
    <CommunityDialog v-if="drawer" title="快速查看成员" class="member-drawer" @close="closeDrawer">
      <template v-if="quick">
        <ManagedMemberSummary :person="quick" />
        <NuxtLink :to="detailPath(quick.principalId)" class="button primary" no-prefetch>打开管理详情</NuxtLink>
      </template>
      <p v-else-if="drawerError" role="alert">此人员当前不可查看。请关闭后重新选择。</p>
      <p v-else role="status">正在核对人员…</p>
    </CommunityDialog>
  </section>
</template>

<style scoped>
.member-list {
  display: grid;
  gap: .75rem;
  padding: 0;
  list-style: none;
}

.member-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: .75rem;
}

.member-actions a {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
}

dialog.member-drawer {
  position: fixed;
  inset: 0 0 0 auto;
  width: min(100%, 36rem);
  max-height: 100dvh;
  height: 100dvh;
  margin: 0;
  border-radius: 0;
}
</style>
