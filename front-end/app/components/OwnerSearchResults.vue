<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { normalizeSearchTerm, ownerSearch, searchHitKey, searchPageSize, searchTargets, searchTermValid } from '~/utils/global-search'
import type { SearchHit, SearchSection } from '~/utils/global-search'

const props = withDefaults(defineProps<{ section: SearchSection, always?: boolean }>(), { always: false })
const memory = useGlobalSearchMemory()
const route = useRoute()
const target = computed(() => searchTargets[props.section])
const draft = ref('')
const term = ref('')
const items = shallowRef<SearchHit[] | null>(null)
const busy = ref(false)
const failure = ref('')
const total = ref<number | null>(null)
const nextCursor = ref<string | null>(null)
const page = ref(1)
const cursors = ref<(string | null)[]>([null])
const heading = useTemplateRef('heading')
const label = useId()
let active: AbortController | null = null
let scope = 0

function clear() {
  active?.abort()
  active = null
  draft.value = ''
  term.value = ''
  items.value = null
  failure.value = ''
  busy.value = false
  total.value = null
  nextCursor.value = null
  page.value = 1
  cursors.value = [null]
}

const more = computed(() => total.value === null ? nextCursor.value !== null : page.value * searchPageSize < total.value)
const valid = computed(() => searchTermValid(normalizeSearchTerm(draft.value)))

async function load(targetPage: number, cursor: string | null, focus = false) {
  const q = term.value
  const login = memory.login.value
  if (!q || !login) return
  active?.abort()
  const controller = new AbortController()
  active = controller
  busy.value = true
  items.value = null
  failure.value = ''
  try {
    const result = await ownerSearch(props.section, q, targetPage, cursor, controller.signal)
    if (active !== controller || login !== memory.login.value || term.value !== q) return
    items.value = result.items
    total.value = result.total
    nextCursor.value = result.nextCursor
    page.value = targetPage
    if (target.value.pagination === 'cursor') {
      cursors.value = cursors.value.slice(0, targetPage)
      cursors.value[targetPage - 1] = cursor
    }
    if (focus) { await nextTick(); heading.value?.focus() }
  } catch (error) {
    if (active === controller && login === memory.login.value) {
      total.value = null
      nextCursor.value = null
      failure.value = error instanceof ApiFailure && error.status === 403
        ? '当前登录不能查看此分类的搜索结果。' : '暂时无法读取此分类，请重试。'
    }
  } finally { if (active === controller) { active = null; busy.value = false } }
}

async function submit() {
  const q = normalizeSearchTerm(draft.value)
  if (!searchTermValid(q)) return
  const stamp = scope
  if (!await memory.verify() || scope !== stamp) return
  draft.value = q
  term.value = q
  memory.remember(q)
  page.value = 1
  cursors.value = [null]
  await load(1, null, true)
}

watch([memory.handoff, () => route.path], async ([outgoing, path]) => {
  if (!outgoing || outgoing.section !== props.section || path !== target.value.path) return
  const stamp = scope
  if (!await memory.verify(true) || scope !== stamp || route.path !== path) return
  const q = memory.take(outgoing)
  if (!q) return
  draft.value = q
  term.value = q
  page.value = 1
  cursors.value = [null]
  await load(1, null, true)
}, { immediate: true })

// Exact links can open inside this owner route. Do not remount its normal paged list
// for query changes while search is inactive.
watch(() => route.fullPath, () => {
  if (!props.always && term.value) {
    scope++
    clear()
  }
})

watch(memory.login, (current, previous) => {
  if (previous && previous !== current) {
    scope++
    clear()
  }
}, { flush: 'sync' })
onBeforeUnmount(() => { scope++; clear() })
</script>

<template>
  <WorkspaceCard v-if="term || always" :title="target.label + '搜索结果'" :icon="target.icon">
    <template v-if="!always" #action><button class="button secondary" type="button" @click="clear">返回{{ target.label }}列表</button></template>
    <div ref="heading" tabindex="-1" class="owner-search" :aria-label="target.label + '搜索结果'">
      <form class="owner-search-form" role="search" @submit.prevent="submit">
        <label :for="label">搜索{{ target.label }}</label>
        <input :id="label" v-model="draft" type="search" autocomplete="off" :maxlength="240" />
        <button class="button primary" type="submit" :disabled="!valid || busy">搜索</button>
      </form>
      <p v-if="busy" role="status">正在读取搜索结果…</p>
      <p v-else-if="failure" role="alert">{{ failure }}</p>
      <p v-else-if="items?.length === 0" role="status"><AppIcon name="search" :size="16" /> 没有匹配结果。</p>
      <ul v-else-if="items" class="owner-search-list">
        <li v-for="hit in items" :key="searchHitKey(section, hit)"><SearchResultRow :section="section" :hit="hit" :term="term" /></li>
      </ul>
      <nav v-if="items && (page > 1 || more)" class="actions" :aria-label="target.label + '搜索分页'">
        <button type="button" class="button secondary" :disabled="page === 1" @click="load(page - 1, cursors[page - 2] ?? null, true)">上一页</button>
        <span>第 {{ page }} 页</span>
        <button type="button" class="button secondary" :disabled="!more" @click="load(page + 1, nextCursor, true)">下一页</button>
      </nav>
    </div>
  </WorkspaceCard>
  <slot v-else />
</template>

<style scoped>
.owner-search { min-width: 0; }

.owner-search-form {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  align-items: center;
  gap: 4px 8px;
  margin-bottom: 12px;
}
.owner-search-form label { grid-column: 1 / -1; }

.owner-search-form input {
  min-height: 44px;
  min-width: 0;
  padding: 8px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: var(--color-surface);
  color: var(--color-foreground);
  font: inherit;
}

.owner-search-form input:focus-visible {
  outline: 3px solid var(--color-focus);
  outline-offset: 2px;
}

.owner-search-list {
  list-style: none;
  margin: 0;
  padding: 0;
}

.owner-search-list li + li { border-top: 1px solid var(--color-border); }
</style>
