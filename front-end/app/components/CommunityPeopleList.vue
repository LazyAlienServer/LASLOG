<script setup lang="ts">
import { onBeforeRouteLeave } from 'vue-router'
import { ApiFailure } from '~/utils/api'
import { lastPage, pageNumber } from '~/utils/numbered-page'
import type { ListPageSize } from '~/utils/numbered-page'
import { fetchPeoplePage } from '~/utils/people'
import type { PeopleRelationship, PeopleSort } from '~/utils/people'
import { gameDuration, profileActivityTime } from '~/utils/profile-activity'

const router = useRouter()
const session = useSession()
const revisit = usePeopleDirectoryReturn()
const previous = revisit.restore()
const { size, set: setSize } = useListPageSize()
const initial = router.currentRoute.value.query
const selection = shallowRef<{ page: number; sort: PeopleSort; relationship: PeopleRelationship | ''; q: string }>(previous?.selection ?? {
  page: pageNumber(initial.page) ?? 1,
  sort: initial.sort === 'NAME_ASC' ? 'NAME_ASC' : 'HANDLE_ASC',
  relationship: initial.relationship === 'MEMBER' || initial.relationship === 'VISITOR' ? initial.relationship : '',
  q: '',
})
const search = ref(selection.value.q)
const total = ref<number>()
let composition = false
let timer: ReturnType<typeof setTimeout> | undefined
const results = useTemplateRef<HTMLUListElement>('results')
let returnTo = previous
const { state, refresh } = useListQuery((signal) => {
  const { page, sort, q, relationship } = selection.value
  return fetchPeoplePage(page, size.value, sort, q, relationship, signal)
}, () => session.state.value.status === 'authenticated' ? session.state.value.user.sub : null)
const data = computed(() => state.value.status === 'idle' ? undefined : state.value.data)
const error = computed(() => {
  if (state.value.status !== 'error') return ''
  const failure = state.value.error
  if (failure instanceof ApiFailure) {
    if (failure.status === 401 || failure.status === 403 || failure.status === 404) return '当前账号没有查看人员目录的权限。'
    if (failure.status === 400 || failure.status === 422) return '搜索条件无效，请检查后重试。'
  }
  return '人员目录暂不可用，请稍后重试。'
})

function writeLocation() {
  const { page, sort, relationship } = selection.value
  const query = {
    ...(sort !== 'HANDLE_ASC' ? { sort } : {}),
    ...(relationship ? { relationship } : {}),
    ...(page > 1 ? { page: String(page) } : {}),
  }
  const location = { path: '/people', query }
  if (router.resolve(location).fullPath !== router.currentRoute.value.fullPath) void router.replace(location)
}

function apply(next: typeof selection.value, resetTotal = false) {
  if (resetTotal) {
    clearTimeout(timer)
    total.value = undefined
    if (!composition) next = { ...next, q: search.value.trim() }
  }
  selection.value = next
  writeLocation()
}

function submitSearch() {
  if (composition) return
  clearTimeout(timer)
  const q = search.value.trim()
  if (q !== selection.value.q) apply({ ...selection.value, page: 1, q }, true)
}

function inputSearch(event: Event) {
  if (!(event.target instanceof HTMLInputElement)) return
  search.value = event.target.value
  clearTimeout(timer)
  if (!composition) timer = setTimeout(submitSearch, 300)
}

function startComposition() {
  composition = true
  clearTimeout(timer)
}

function endComposition(event: CompositionEvent) {
  composition = false
  inputSearch(event)
}

function preventComposedSubmit(event: KeyboardEvent) {
  if (event.isComposing || composition) event.preventDefault()
}

function filterRelationship(event: Event) {
  if (!(event.target instanceof HTMLSelectElement)) return
  const value = event.target.value
  if (value === '' || value === 'MEMBER' || value === 'VISITOR') apply({ ...selection.value, page: 1, relationship: value }, true)
}

function changeSort(event: Event) {
  if (!(event.target instanceof HTMLSelectElement)) return
  const value = event.target.value
  if (value === 'HANDLE_ASC' || value === 'NAME_ASC') apply({ ...selection.value, page: 1, sort: value }, true)
}

function changeSize(limit: ListPageSize) {
  setSize(limit)
  apply({ ...selection.value, page: 1 }, true)
}

watch(state, async (current) => {
  if (current.status === 'error' && current.error instanceof ApiFailure
    && [401, 403, 404].includes(current.error.status ?? 0)) total.value = undefined
  if (current.status !== 'ready') return
  const last = lastPage(current.data.total, size.value)
  if (selection.value.page > last) {
    apply({ ...selection.value, page: last })
    return
  }
  total.value = current.data.total
  if (returnTo) {
    const { scroll, detail } = returnTo
    returnTo = undefined
    await nextTick()
    if (state.value !== current) return
    const link = Array.from(results.value?.getElementsByTagName('a') ?? []).find(anchor => anchor.pathname === detail)
    link?.focus({ preventScroll: true })
    window.scrollTo({ top: scroll })
  }
})

onBeforeRouteLeave((to, from) => {
  if (to.path.startsWith('/profiles/@')) revisit.remember(selection.value, to.path, from.fullPath)
})
onMounted(writeLocation)
onBeforeUnmount(() => clearTimeout(timer))
</script>

<template>
  <section class="community-list" :aria-busy="state.status === 'loading'">
    <form class="community-list-controls" role="search" aria-label="搜索人员目录" @submit.prevent="submitSearch">
      <label class="community-list-search">按 @handle 或昵称搜索
        <input
          :value="search" maxlength="64" type="search" autocomplete="off"
          @input="inputSearch"
          @compositionstart="startComposition"
          @compositionend="endComposition"
          @keydown.enter="preventComposedSubmit"
        />
      </label>
      <button class="button secondary" type="submit">搜索人员</button>
      <label>平台关系
        <select
          :value="selection.relationship"
          @change="filterRelationship"
        >
          <option value="">成员和访客</option>
          <option value="MEMBER">成员</option>
          <option value="VISITOR">访客</option>
        </select>
      </label>
      <label>排序
        <select :value="selection.sort" @change="changeSort">
          <option value="HANDLE_ASC">按 @handle</option>
          <option value="NAME_ASC">按昵称</option>
        </select>
      </label>
    </form>

    <ListState
      :loading="state.status === 'loading'" :mode="state.status === 'loading' ? state.mode : undefined" :error="error"
      :empty="state.status === 'ready' && state.data.total === 0" empty-message="当前范围内无匹配人员。请尝试其他昵称、@handle 或平台关系。"
      @retry="refresh"
    />
    <ul v-if="data?.items.length" ref="results" class="community-rows" aria-label="人员列表">
      <li v-for="person in data.items" :key="person.principalId">
        <NuxtLink class="community-row" :to="`/profiles/@${person.handle}`" :prefetch="false">
          <span class="community-avatar" aria-hidden="true">
            <img v-if="person.hasAvatar" :src="`/api/v1/profiles/${person.principalId}/thumbnail`" alt="" width="32" height="32" loading="lazy" />
            <AppIcon v-else name="user" :size="18" />
          </span>
          <span class="community-identity">
            <strong v-if="person.displayName">{{ person.displayName }}</strong>
            <span class="community-handle">@{{ person.handle }}</span>
          </span>
          <span class="community-role">{{ person.relationship === 'MEMBER' ? '成员' : '访客' }}</span>
          <span class="community-admin"><span v-if="person.administrator" class="community-badge">平台管理员</span></span>
          <span v-if="person.activity" class="community-activity">
            <span v-if="person.activity.defaultGameName">Minecraft：{{ person.activity.defaultGameName }}</span>
            <span v-if="person.activity.playtimeSeconds !== undefined">累计游玩：{{ gameDuration(person.activity.playtimeSeconds) }}</span>
            <span v-if="person.activity.lastActive">最近活跃：{{ profileActivityTime(person.activity.lastActive) }}</span>
          </span>
        </NuxtLink>
      </li>
    </ul>
    <AppPagination v-if="total !== undefined" :page="selection.page" :size="size" :total="total" @page="apply({ ...selection, page: $event })" @size="changeSize" />
  </section>
</template>

<style scoped>
.community-list-controls {
  display: flex;
  flex-wrap: wrap;
  align-items: end;
  gap: .5rem;
}

.community-list-controls label {
  display: grid;
  gap: .25rem;
}

.community-list-search {
  flex: 1 1 13rem;
}

.community-list-controls :is(input, select, button) {
  min-height: 44px;
}

.community-list-controls :is(input, select) {
  width: 100%;
  min-width: 0;
  padding: .375rem .5rem;
  border: 1px solid var(--color-border);
  border-radius: .5rem;
  background: var(--color-surface);
  color: inherit;
  font: inherit;
}

.community-rows {
  margin: .75rem 0 0;
  padding: 0;
  list-style: none;
}

.community-row {
  display: grid;
  min-height: 48px;
  grid-template-columns: 2rem minmax(0, 1fr) 2.5rem 5.5rem;
  align-items: center;
  gap: .5rem;
  padding: .375rem .25rem;
  border-bottom: 1px solid var(--color-border);
  color: inherit;
  text-decoration: none;
}

.community-avatar {
  display: grid;
  width: 2rem;
  height: 2rem;
  overflow: hidden;
  place-items: center;
  border: 1px solid var(--color-border);
  border-radius: 50%;
  background: var(--color-surface);
}

.community-avatar img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.community-identity {
  display: flex;
  flex-wrap: wrap;
  gap: 0 .75rem;
  align-items: baseline;
  min-width: 0;
  overflow-wrap: anywhere;
}

.community-handle,
.community-role,
.community-admin,
.community-activity {
  font-size: .875rem;
}

.community-activity {
  display: flex;
  flex-wrap: wrap;
  grid-column: 2 / -1;
  gap: 0 .75rem;
  overflow-wrap: anywhere;
}

.community-row:is(:hover, :focus-visible) strong,
.community-row:is(:hover, :focus-visible) .community-handle {
  text-decoration: underline;
}

.community-badge {
  display: inline-block;
  padding: .125rem .375rem;
  border: 1px solid var(--color-border);
  border-radius: .375rem;
}

@media (width <= 480px) {
  .community-row {
    grid-template-columns: 2rem minmax(0, 1fr) auto;
    gap: .125rem .5rem;
  }

  .community-admin {
    grid-column: 2 / -1;
  }

  .community-admin:empty {
    display: none;
  }
}
</style>
