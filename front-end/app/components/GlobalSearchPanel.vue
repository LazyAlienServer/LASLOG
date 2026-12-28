<script setup lang="ts">
import { isNavigationFailure, NavigationFailureType } from 'vue-router'
import { ApiFailure, requestJson } from '~/utils/api'
import { decodeProof } from '~/utils/csrf'
import type { FormProof } from '~/utils/csrf'
import { normalizeSearchTerm, searchHitKey, searchPreview, searchSections, searchTargets, searchTermValid } from '~/utils/global-search'
import type { SearchPreview, SearchSection } from '~/utils/global-search'

const emit = defineEmits<{ close: [restore: boolean] }>()
const memory = useGlobalSearchMemory()
const session = useSession()
const router = useRouter()
const dialog = useTemplateRef('dialog')
const input = useTemplateRef('input')
const heading = useId()
const raw = ref('')
const term = computed(() => normalizeSearchTerm(raw.value))
const composing = ref(false)
const results = shallowRef<SearchPreview>({})
const recent = memory.recent
const checking = ref(true)
const login = memory.login
const busy = ref(false)
const failure = ref('')
const navigation = ref(false)
const visible = computed(() => searchSections.filter(section => {
  const block = results.value[section]
  return block?.status === 'DATA' || block?.status === 'UNAVAILABLE'
}))
const searched = computed(() => Object.keys(results.value).length > 0)
const allowed = computed(() => !checking.value && !!login.value && searchTermValid(term.value) && !composing.value)
const anyRestricted = computed(() => Object.values(results.value).some(block => block.status === 'RESTRICTED'))
let timer: ReturnType<typeof setTimeout> | undefined
let settle: ReturnType<typeof setTimeout> | undefined
let settling = false
let request: AbortController | null = null
let proof: FormProof | null = null
let live = true

function stop() {
  clearTimeout(timer)
  request?.abort()
  request = null
  busy.value = false
}

async function verify() {
  checking.value = true
  await memory.verify(true)
  if (live) checking.value = false
}

async function load(sections: readonly SearchSection[], explicit = false) {
  if (!allowed.value || settling && explicit) return
  stop()
  const q = term.value
  const exactLogin = login.value
  const controller = new AbortController()
  request = controller
  if (explicit) memory.remember(q)
  busy.value = true
  failure.value = ''
  if (sections.length === searchSections.length) results.value = {}
  try {
    if (!proof) proof = await requestJson('/api/auth/csrf', decodeProof, { signal: controller.signal })
    if (request !== controller || login.value !== exactLogin) return
    const response = await searchPreview(q, sections, proof, controller.signal)
    if (request === controller && term.value === q && login.value === exactLogin)
      results.value = { ...results.value, ...response }
  }
  catch (error) {
    if (request !== controller || login.value !== exactLogin) return
    if (error instanceof ApiFailure && ['SESSION_EXPIRED', 'AUTHENTICATION_REQUIRED', 'PLATFORM_ACCESS_SUSPENDED', 'SSO_ACCESS_DENIED'].includes(error.code ?? '')) {
      memory.clear()
      close(false)
      return
    }
    if (error instanceof ApiFailure && error.code === 'CSRF_INVALID') proof = null
    results.value = {}
    failure.value = error instanceof ApiFailure && (error.code === 'PROFILE_INITIALIZATION_REQUIRED' || error.code === 'ONBOARDING_REQUIRED')
      ? '完成社区入站与资料初始化后即可搜索。' : '暂时无法确认搜索结果，请重试。'
  }
  finally { if (request === controller) { request = null; busy.value = false } }
}

function schedule() {
  stop()
  results.value = {}
  failure.value = ''
  if (allowed.value && [...term.value].length >= 2)
    timer = setTimeout(() => { void load(searchSections) }, 300)
}

watch([term, composing, login, checking], schedule, { flush: 'sync' })
watch(session.resuming, value => { if (value) close(false) }, { flush: 'sync' })

function composeEnd(event: CompositionEvent) {
  raw.value = (event.target as HTMLInputElement).value
  composing.value = false
  settling = true
  clearTimeout(settle)
  settle = setTimeout(() => { settling = false }, 0)
}

function unmodified(event: MouseEvent) {
  return event.button === 0 && !event.ctrlKey && !event.metaKey && !event.shiftKey && !event.altKey
}

function follow(event: MouseEvent) {
  if (!unmodified(event)) return
  close(false)
  document.getElementById('main-content')?.focus()
}

async function more(section: SearchSection) {
  if (!allowed.value || navigation.value) return
  const outgoing = memory.send(section, term.value)
  if (!outgoing) return
  navigation.value = true
  stop()
  try {
    const refused = await router.push(searchTargets[section].path)
    if (refused && !isNavigationFailure(refused, NavigationFailureType.duplicated)) {
      memory.discard(outgoing)
      failure.value = '暂时无法打开此分类的搜索结果。'
      return
    }
    close(false)
    document.getElementById('main-content')?.focus()
  } catch {
    memory.discard(outgoing)
    if (live) failure.value = '暂时无法打开此分类的搜索结果。'
  } finally { if (live) navigation.value = false }
}

function chooseRecent(choice: string) {
  raw.value = choice
  void load(searchSections, true)
}

function close(restore: boolean) {
  stop()
  dialog.value?.close()
  emit('close', restore)
}

function cancel(event: Event) {
  event.preventDefault()
  if (!composing.value) close(true)
}

function escape(event: KeyboardEvent) {
  if (!event.isComposing && !composing.value) cancel(event)
}

onMounted(() => {
  dialog.value?.showModal()
  input.value?.focus()
  void verify()
})
onBeforeUnmount(() => {
  live = false
  stop()
  clearTimeout(settle)
  proof = null
  dialog.value?.close()
})
</script>

<template>
  <dialog ref="dialog" class="global-search" :aria-labelledby="heading" @cancel="cancel" @keydown.esc="escape">
    <header class="search-header">
      <div class="search-title"><h2 :id="heading"><AppIcon name="search" :size="18" /> 全站搜索</h2><button type="button" class="button secondary" @click="close(true)">关闭</button></div>
      <form class="search-form" role="search" @submit.prevent="load(searchSections, true)">
        <label for="global-search-term">搜索成员、服务器、项目、任务、作品和公告</label>
        <input id="global-search-term" ref="input" v-model="raw" type="search" autocomplete="off" spellcheck="false" :maxlength="240" enterkeyhint="search" @compositionstart="composing = true" @compositionend="composeEnd" />
        <button type="submit" class="button primary" :disabled="!allowed">搜索</button>
      </form>
      <nav class="search-categories" aria-label="完整分类结果">
        <button v-for="section in searchSections" :key="section" type="button" class="button secondary" :disabled="!allowed || navigation" @click="more(section)">{{ searchTargets[section].label }}</button>
      </nav>
    </header>
    <div class="search-body" :aria-busy="busy">
      <p v-if="checking" role="status">正在核对当前浏览器登录…</p>
      <div v-else-if="!login" class="state-message" role="status">
        <p>暂时无法确认当前浏览器登录。</p><button type="button" class="button secondary" @click="verify">重新检查</button>
      </div>
      <div v-else-if="!term">
        <div v-if="recent.length" class="search-group-heading"><h3>最近搜索</h3><button type="button" class="button secondary" @click="memory.forget()">清空</button></div>
        <ul v-if="recent.length" class="search-list">
          <li v-for="choice in recent" :key="choice" class="recent-row">
            <button type="button" class="button secondary" @click="chooseRecent(choice)">{{ choice }}</button>
            <button type="button" class="button secondary" :aria-label="'删除搜索记录：' + choice" @click="memory.forget(choice)">删除</button>
          </li>
        </ul>
        <p v-else>请输入名称、标题或摘要关键词。</p>
      </div>
      <p v-else-if="!searchTermValid(term)" role="status">请输入不超过 120 个字符的关键词。</p>
      <div v-else-if="failure" class="state-message" role="status"><p>{{ failure }}</p></div>
      <p v-else-if="busy" role="status">正在搜索…</p>
      <p v-else-if="!searched && [...term].length === 1" role="status">请继续输入，或按回车搜索这个字符。</p>
      <div v-else-if="searched && !visible.length" class="state-message" role="status">
        <AppIcon name="search" /> {{ anyRestricted ? '可查看的分类中没有匹配结果。部分分类不可查看。' : '没有匹配结果。试试更短的关键词。' }}
      </div>
      <section v-for="section in visible" :key="section" class="search-group">
        <div class="search-group-heading">
          <h3><AppIcon :name="searchTargets[section].icon" :size="16" /> {{ searchTargets[section].label }}</h3>
          <button v-if="results[section]?.hasMore" type="button" class="button secondary" :disabled="busy || navigation" @click="more(section)">查看更多{{ searchTargets[section].label }}</button>
        </div>
        <div v-if="results[section]?.status === 'UNAVAILABLE'" class="search-section-failure" role="status">
          暂时无法搜索{{ searchTargets[section].label }}。<button type="button" class="button secondary" :disabled="busy" @click="load([section])">重试{{ searchTargets[section].label }}</button>
        </div>
        <ul v-else class="search-list">
          <li v-for="hit in results[section]?.items" :key="searchHitKey(section, hit)"><SearchResultRow :hit="hit" :section="section" :term="term" @follow="follow" /></li>
        </ul>
      </section>
    </div>
  </dialog>
</template>

<style scoped>
.global-search {
  width: min(42rem, calc(100% - 32px));
  max-width: none;
  max-height: min(84dvh, 48rem);
  padding: 0;
  border: 1px solid var(--color-border);
  border-radius: 16px;
  background: var(--color-surface);
  color: var(--color-foreground);
  overscroll-behavior: contain;
  scroll-padding-block: 13rem 1rem;
}

.global-search::backdrop { background: #201d3280; }

.search-header {
  position: sticky;
  top: 0;
  z-index: 1;
  padding: 12px 16px;
  border-bottom: 1px solid var(--color-border);
  background: var(--color-surface);
}

.search-title, .search-group-heading, .search-section-failure, .recent-row {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
}

.search-title h2 {
  color: var(--color-primary);
  font-size: 1.125rem;
}

.search-form {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 4px 8px;
}

.search-form label {
  grid-column: 1 / -1;
  font-size: 0.875rem;
}

.search-form input {
  width: 100%;
  min-height: 44px;
  padding: 8px 10px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: var(--color-surface);
  color: var(--color-foreground);
  font: inherit;
}

.search-form input:focus-visible {
  outline: 3px solid var(--color-focus);
  outline-offset: 2px;
}

.search-categories {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  margin-top: 8px;
}

.search-body { padding: 12px 16px 20px; }
.search-group + .search-group { margin-top: 12px; }
.search-group h3 { font-size: 0.9375rem; }

.search-list {
  list-style: none;
  margin: 0;
  padding: 0;
}

.search-list li + li { border-top: 1px solid var(--color-border); }
.recent-row { padding-block: 4px; }

.recent-row button:first-child {
  max-width: 75%;
  overflow-wrap: anywhere;
}

@media (width <= 700px) {
  .global-search {
    position: fixed;
    inset: 0;
    width: 100%;
    height: 100dvh;
    max-height: none;
    margin: 0;
    border: none;
    border-radius: 0;
    padding-bottom: env(safe-area-inset-bottom);
  }
  .search-header { padding-top: max(8px, env(safe-area-inset-top)); }
}

@media (width <= 480px) {
  .search-categories {
    display: grid;
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }

  .search-categories button {
    min-width: 0;
    min-height: 44px;
    overflow-wrap: anywhere;
  }
}

@media (prefers-reduced-motion: reduce) {
  .global-search { scroll-behavior: auto; }
}

@media (height <= 420px) {
  .search-header { position: static; }
  .global-search { scroll-padding-block-start: 1rem; }
}
</style>
