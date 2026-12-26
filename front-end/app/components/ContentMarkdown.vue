<script setup lang="ts">
import { defineAsyncComponent, h } from 'vue'
import type { VNodeChild } from 'vue'
import MarkdownCode from './MarkdownCode.vue'
import WorkMarkdownFigure from './WorkMarkdownFigure.vue'
import WorkMarkdownImage from './WorkMarkdownImage.vue'
import { markdownImage, markdownLink, parseContentMarkdown, readMarkdownAnchor } from '~/utils/content-markdown'
import type { MarkdownPart, MarkdownToken, ProjectMediaDocument } from '~/utils/content-markdown'
import { displayedImages } from '~/utils/work-markdown-media'
import type { ImageViewerEntry, WorkMediaScope } from '~/utils/work-markdown-media'
import { readWorkPosition, readingChapterKey, workReadingKey, writeWorkPosition } from '~/utils/work-reading-position'
import type { WorkReadingPosition } from '~/utils/work-reading-position'
import { resourceKey, resourceName } from '~/utils/resource-picker'
import type { ResourceProjection } from '~/utils/resource-picker'
import { resourceLocation } from '~/utils/resource-references'
import type { ResourceReference } from '~/utils/resource-references'

const props = defineProps<{ source: string, workId?: string, projectId?: string, mediaDocument?: ProjectMediaDocument, preview?: boolean,
  draftImages?: ReadonlyMap<string, string>, readingProgress?: { principal: string, revision: string }, resources?: readonly ResourceProjection[] }>()
const session = useSession()
const route = useRoute()
const router = useRouter()
const pendingHeadingFocus = useState<string | null>('markdown-heading-focus', () => null)
const documentId = useId()
const article = useTemplateRef('article')
const parsed = computed(() => parseContentMarkdown(props.source, props.workId, props.preview, props.mediaDocument ?? props.projectId, !!props.resources))
const principal = computed(() => session.state.value.status === 'authenticated' && !session.resuming.value ? session.state.value.user.sub : null)
const referencePrincipal = shallowRef<string | null>(null)
watch(() => props.resources, (value) => {
  referencePrincipal.value = value ? principal.value : null
}, { immediate: true, flush: 'sync' })
watch(principal, () => { referencePrincipal.value = null }, { flush: 'sync' })
const resources = computed(() => props.resources && new Map(principal.value && principal.value === referencePrincipal.value
  ? props.resources.map(value => [resourceKey(value), value]) : []))
const forwardResources = computed(() => {
  const links = []
  for (const value of resources.value?.values() ?? []) {
    const href = resourceLocation(value)
    if (href) links.push({ value, href })
  }
  return links
})
const scope = computed<WorkMediaScope | null>(() => {
  if (!principal.value) return null
  if (props.mediaDocument) return { principal: principal.value, ...props.mediaDocument }
  if (props.projectId) return { principal: principal.value, projectId: props.projectId, purpose: 'description' }
  return props.workId ? { principal: principal.value, workId: props.workId } : null
})
const registered = shallowReactive(new Map<HTMLElement, ImageViewerEntry>())
provide(displayedImages, registered)
const viewer = shallowRef<{ initial: ImageViewerEntry, trigger: HTMLElement, candidates: HTMLElement[] }>()
const images = computed(() => viewer.value?.candidates.flatMap(button => {
  const image = registered.get(button)
  return image && !!button.getClientRects().length ? [image] : []
}) ?? [])
const active = ref<string>()
const notice = ref('')
const wide = ref(false)
const toc = useTemplateRef('toc')
let headings: HTMLElement[] = []
let headingById = new Map<string, HTMLElement>()
let frame = 0
let timer: ReturnType<typeof setTimeout> | undefined
let positionGeneration = 0
let stopReading = () => {}
const readingKey = computed(() => !props.preview && scope.value && props.workId && props.readingProgress
  ? workReadingKey(props.readingProgress.principal, props.workId) : null)
const tracking = ref(false)
const previous = shallowRef<WorkReadingPosition | null>(null)
const restoration = computed(() => !!previous.value && !route.hash)
const headingId = (id: string) => props.preview ? `${documentId}-${id}` : id

function openViewer(trigger: HTMLElement) {
  const initial = registered.get(trigger)
  if (!initial || !article.value) return
  const candidates = [...article.value.querySelectorAll<HTMLElement>('.work-image-trigger')]
    .filter(button => registered.has(button) && button.checkVisibility({ visibilityProperty: true }))
  if (candidates.includes(trigger)) viewer.value = { initial, trigger, candidates }
}

async function closeViewer() {
  const trigger = viewer.value?.trigger
  viewer.value = undefined
  await nextTick()
  if (trigger?.isConnected) trigger.focus({ preventScroll: true })
  else article.value?.focus({ preventScroll: true })
}

watch([scope, () => props.source, () => props.draftImages], () => {
  if (viewer.value) void closeViewer()
}, { flush: 'sync' })

function focusHeading(id: string, focus = false) {
  const target = headingById.get(id)
  if (!target) return false
  for (let parent = target.closest('details'); parent; parent = parent.parentElement?.closest('details') ?? null) parent.open = true
  target.scrollIntoView({ block: 'start' })
  if (focus) target.focus({ preventScroll: true })
  active.value = id
  return true
}

async function followHeading(event: MouseEvent, id: string) {
  if (event.metaKey || event.ctrlKey || event.shiftKey || event.altKey || !headingById.has(id)) return
  event.preventDefault()
  if (props.preview) { focusHeading(id, true); return }
  if (toc.value && !wide.value) toc.value.open = false
  if (readMarkdownAnchor(route.hash) === id) { focusHeading(id, true); return }
  const location = { path: route.path, query: route.query, hash: `#${id}` }
  // The protected page may remount while the router rechecks the session.
  pendingHeadingFocus.value = router.resolve(location).fullPath
  const failure = await router.push(location)
  if (failure || (article.value?.isConnected && focusHeading(id, true))) pendingHeadingFocus.value = null
}

async function copyHeading(id: string) {
  const url = new URL(route.path, window.location.origin)
  for (const name of ['work', 'id', 'poll']) {
    const value = route.query[name]
    if (typeof value === 'string' && /^[a-f\d-]{36}$/.test(value)) url.searchParams.set(name, value)
  }
  url.hash = id
  try {
    await navigator.clipboard.writeText(url.href)
    notice.value = '已复制章节链接。'
  } catch { notice.value = '无法复制。可定位章节后从地址栏复制链接。' }
}

function activeIndex() {
  let start = 0, end = headings.length
  while (start < end) {
    const mid = (start + end) >>> 1
    if (headings[mid]!.getBoundingClientRect().top <= 120) start = mid + 1
    else end = mid
  }
  return start - 1
}

function requestActive() {
  if (frame) return
  frame = requestAnimationFrame(() => {
    frame = 0
    active.value = headings[activeIndex()]?.dataset.markdownHeading
  })
}

function cancelPositionSave() {
  positionGeneration++
  clearTimeout(timer)
  timer = undefined
}

async function savePosition() {
  const key = readingKey.value, revision = props.readingProgress?.revision, root = article.value
  if (!key || !tracking.value || !revision || !root) return
  const stamp = ++positionGeneration
  const index = activeIndex()
  const origin = headings[index] || root
  const offset = Math.max(0, Math.round(120 - origin.getBoundingClientRect().top))
  const anchor = headings[index]?.dataset.markdownHeading
  const chapter = anchor ? await readingChapterKey(key, anchor) : null
  if (stamp === positionGeneration && readWorkPosition(key).enabled) writeWorkPosition(key, { revision, chapter, offset }, true)
}

function onScroll() {
  requestActive()
  const bounds = article.value?.getBoundingClientRect()
  if (!tracking.value || !bounds || bounds.top >= 120 || bounds.bottom <= 120) return
  clearTimeout(timer)
  timer = setTimeout(() => { void savePosition() }, 250)
}

function refreshPosition() {
  cancelPositionSave()
  const key = readingKey.value
  const saved = key ? readWorkPosition(key) : { enabled: false, position: null }
  tracking.value = saved.enabled
  previous.value = saved.position
}

function togglePosition(event: Event) {
  const key = readingKey.value
  if (!key) return
  const control = event.target as HTMLInputElement
  cancelPositionSave()
  if (!writeWorkPosition(key, null, control.checked)) {
    control.checked = tracking.value
    notice.value = '此浏览器无法保存阅读位置。'
    return
  }
  tracking.value = control.checked
  previous.value = null
}

async function restorePosition() {
  const saved = previous.value, key = readingKey.value
  if (!saved || !key || route.hash) return
  const stamp = positionGeneration
  const candidates = saved.chapter ? await Promise.all(headings.map(async (el) =>
    await readingChapterKey(key, el.dataset.markdownHeading!) === saved.chapter ? el : null)) : []
  if (stamp !== positionGeneration || route.hash) return
  previous.value = null
  const target = candidates.find(Boolean)
  const sameRevision = saved.revision === props.readingProgress?.revision
  if (target) {
    target.scrollIntoView({ block: 'start' })
    if (sameRevision) window.scrollBy(0, saved.offset)
    target.focus({ preventScroll: true })
  } else if (!saved.chapter && sameRevision && article.value) {
    article.value.scrollIntoView({ block: 'start' })
    window.scrollBy(0, saved.offset)
    article.value.focus({ preventScroll: true })
  } else goToStart()
}

function goToStart() {
  article.value?.scrollIntoView({ block: 'start' })
  article.value?.focus({ preventScroll: true })
}

function resolveHash() {
  if (props.preview) return
  const id = readMarkdownAnchor(route.hash)
  const focus = pendingHeadingFocus.value === route.fullPath
  if (id && focusHeading(id, focus) && focus) pendingHeadingFocus.value = null
}

const bindHeadings = () => {
  headings = Array.from(article.value?.querySelectorAll<HTMLElement>('[data-markdown-heading]') ?? [])
  headingById = new Map(headings.map(el => [el.dataset.markdownHeading!, el]))
  resolveHash()
  requestActive()
}

onMounted(() => {
  const viewport = matchMedia('(width >= 64rem)')
  const onViewport = () => { wide.value = viewport.matches }
  const onStorage = (event: StorageEvent) => { if (!event.key || event.key === readingKey.value) refreshPosition() }
  onViewport()
  refreshPosition()
  bindHeadings()
  const stopKey = watch(readingKey, refreshPosition, { flush: 'sync' })
  const stopBody = watch(parsed, bindHeadings, { flush: 'post' })
  const stopHash = watch(() => route.hash, resolveHash, { flush: 'post' })
  const resize = new ResizeObserver(requestActive)
  if (article.value) resize.observe(article.value)
  viewport.addEventListener('change', onViewport)
  window.addEventListener('scroll', onScroll, { passive: true })
  window.addEventListener('storage', onStorage)
  stopReading = () => {
    cancelAnimationFrame(frame)
    cancelPositionSave()
    stopKey(); stopBody(); stopHash()
    resize.disconnect()
    viewport.removeEventListener('change', onViewport)
    window.removeEventListener('scroll', onScroll)
    window.removeEventListener('storage', onStorage)
  }
})
onBeforeUnmount(() => stopReading())

const allowed = /^(?:em|strong|s|code|p|blockquote|ol|ul|li|table|thead|tbody|th|tr|td|h[1-6])$/
const MathPreview = defineAsyncComponent(() => import('./MarkdownMath.vue'))
const MermaidPreview = defineAsyncComponent(() => import('./MarkdownMermaid.vue'))
const calloutNames: Record<string, string> = { note: '提示', tip: '建议', warning: '警告', important: '重要', details: '查看详情' }

// Take only explicit, typed attributes from the parser; everything else becomes text.
function renderTokens(parts: (MarkdownPart | MarkdownToken)[], key = '') {
  const root: VNodeChild[] = []
  const stack = [root]
  for (const [index, part] of parts.entries()) {
    const output = stack.at(-1)!
    const nodeKey = `${key}.${index}`
    if ('media' in part) {
      output.push(h(WorkMarkdownFigure, { key: nodeKey, media: part.media, scope: scope.value, draftImages: props.preview ? props.draftImages : undefined, onOpen: openViewer }))
      continue
    }
    const token = 'token' in part ? part.token : part
    if (token.nesting === -1) { stack.pop(); continue }
    if (token.nesting === 1) {
      const children: VNodeChild[] = []
      const tag = allowed.test(token.tag) ? token.tag : 'span'
      if (token.type === 'laslog_container_open') {
        const title = token.content || calloutNames[token.info]
        children.push(h(token.tag === 'details' ? 'summary' : 'strong', title))
        output.push(h(token.tag, { class: ['markdown-callout', `callout-${token.info}`] }, children))
      } else if ('heading' in part && part.heading) {
        const { id, text } = part.heading
        const title = h(tag, { id: headingId(id), 'data-markdown-heading': id, tabindex: -1 }, children)
        output.push(h('div', { class: 'markdown-heading' }, [title, !props.preview && h('button', {
          type: 'button', class: 'heading-copy', 'aria-label': text ? `复制章节链接：${text}` : '复制章节链接',
          onClick: () => { void copyHeading(id) },
        }, '复制链接')]))
      } else if (token.type === 'link_open') {
        // Leave image controls and footnote links interactive without nesting them in an anchor.
        let hasInteractive = false
        for (let j = index + 1; j < parts.length; j++) {
          const next = parts[j]!
          if ('type' in next && next.type === 'link_close') break
          if ('type' in next && (next.type === 'image' || next.type === 'laslog_footnote_ref')) { hasInteractive = true; break }
        }
        const href = hasInteractive ? null : markdownLink(String(token.attrGet('href') ?? ''))
        const anchor = href && readMarkdownAnchor(href)
        output.push(href ? h('a', {
          href: anchor && props.preview ? `#${encodeURIComponent(headingId(anchor))}` : href,
          rel: 'noreferrer noopener', referrerpolicy: 'no-referrer',
          ...(anchor ? { onClick: (event: MouseEvent) => { void followHeading(event, anchor) } } : {}),
        }, children) : h('span', children))
      } else output.push(h(tag, children))
      stack.push(children)
    } else if (token.type === 'inline') {
      if (typeof token.meta?.taskChecked === 'boolean') {
        output.push(h('input', { type: 'checkbox', checked: token.meta.taskChecked, disabled: true, 'aria-label': token.meta.taskChecked ? '已完成' : '未完成' }), ' ')
      }
      output.push(...renderTokens(token.children ?? [], nodeKey))
    } else if (token.type === 'laslog_resource' && resources.value) {
      const reference = token.meta as ResourceReference
      const entry = resources.value.get(resourceKey(reference))
      const href = entry && resourceLocation(entry)
      if (!entry || !href) output.push(h('span', { class: 'resource-unavailable' }, '资源不可用'))
      else {
        const label = reference.label || entry.frozenLabel || entry.title
        const link = h('a', { href, class: 'markdown-resource-link' }, label)
        if (reference.form === 'inline') {
          output.push(h('span', { class: 'markdown-resource-inline' }, [
            link,
            h('span', { class: 'markdown-resource-tooltip' }, [resourceName[entry.kind], ' · ', entry.title, entry.state && ` · ${entry.state}`]),
          ]))
        } else {
          output.push(h('div', { class: 'markdown-resource-card' }, [
            h('span', resourceName[entry.kind]), ' · ', link,
            entry.state && h('p', entry.state),
            reference.form === 'full' && entry.summary && h('p', entry.summary),
          ]))
        }
      }
    } else if (token.type === 'code_inline') output.push(h('code', token.content))
    else if (token.type === 'fence' && token.info.trim() === 'mermaid') output.push(h(MermaidPreview, { source: token.content }))
    else if (token.type === 'fence' || token.type === 'code_block') {
      const language = token.type === 'fence' && token.content.length <= 16000 ? token.info.trim().toLowerCase() : ''
      output.push(language === 'js' || language === 'javascript' || language === 'json'
        ? h(MarkdownCode, { key: nodeKey, source: token.content, language })
        : h('pre', h('code', token.content)))
    } else if (token.type === 'laslog_math_block' || token.type === 'laslog_math_inline') {
      output.push(h(MathPreview, { source: token.content, block: token.type === 'laslog_math_block' }))
    } else if (token.type === 'laslog_footnote_def') {
      output.push(h('aside', { id: `${documentId}-footnote-${token.info}`, tabindex: -1, class: 'markdown-footnote' }, [
        h('strong', `${token.info}.`), ...renderTokens(token.children ?? [], nodeKey),
      ]))
    } else if (token.type === 'laslog_footnote_ref') {
      const id = `${documentId}-footnote-${token.content}`
      output.push(parsed.value.footnotes.has(token.content) ? h('sup', h('a', {
        href: `#${id}`, 'aria-label': `脚注 ${token.content}`,
        onClick: (event: MouseEvent) => {
          const footnote = document.getElementById(id)
          if (!footnote) return
          event.preventDefault()
          footnote.focus()
        },
      }, token.content)) : `[^${token.content}]`)
    } else if (token.type === 'hr') output.push(h('hr'))
    else if (token.type === 'softbreak' || token.type === 'hardbreak') output.push(h('br'))
    else if (token.type === 'image') {
      const image = markdownImage(token, props.workId, props.preview, props.mediaDocument ?? props.projectId)
      const localSrc = props.preview && image.draftId ? props.draftImages?.get(image.draftId) : undefined
      output.push(h(WorkMarkdownImage, { key: nodeKey, image, scope: scope.value, localSrc, onOpen: openViewer }))
    } else output.push(token.content)
  }
  return root
}

const MarkdownBody = () => renderTokens(parsed.value.parts)
</script>

<template>
  <div class="content-markdown" :class="{ 'with-toc': parsed.headings.length >= 3 && !preview }">
    <details v-if="parsed.headings.length >= 3 && !preview" ref="toc" class="contents" :open="wide">
      <summary>文章目录</summary>
      <nav aria-label="文章目录">
        <ol>
          <li v-for="heading in parsed.headings" :key="heading.id" :class="`level-${heading.level}`">
            <a :href="`#${encodeURIComponent(heading.id)}`" :aria-current="active === heading.id ? 'location' : undefined" @click="followHeading($event, heading.id)">{{ heading.text || '无标题章节' }}</a>
          </li>
        </ol>
      </nav>
    </details>
    <div class="reader-body">
      <div v-if="readingKey" class="reading-controls">
        <label><input type="checkbox" :checked="tracking" @change="togglePosition" /> 在此浏览器记住这部作品的阅读位置</label>
        <button v-if="restoration" class="button secondary" type="button" @click="restorePosition">继续上次阅读</button>
        <button v-if="restoration" class="button secondary" type="button" @click="previous = null; goToStart()">返回正文开头</button>
      </div>
      <article ref="article" class="markdown-article" tabindex="-1"><MarkdownBody /></article>
      <details v-if="!preview && forwardResources.length">
        <summary>引用了</summary>
        <ul>
          <li v-for="{ value, href } in forwardResources" :key="resourceKey(value)">
            {{ resourceName[value.kind] }} · <a :href="href">{{ value.title }}</a>
          </li>
        </ul>
      </details>
    </div>
    <p class="reader-notice" role="status">{{ notice }}</p>
    <WorkMarkdownViewer v-if="viewer" :images="images" :initial="viewer.initial" @close="closeViewer" />
  </div>
</template>

<style scoped>
.content-markdown {
  color: var(--color-foreground);
  font-size: 1rem;
  line-height: 1.7;
  overflow-wrap: anywhere;
  min-inline-size: 0;
}

.reader-body { min-inline-size: 0; }

.markdown-article :deep(.markdown-resource-card) {
  border: 1px solid var(--color-border);
  padding: .75rem;
}

.markdown-article :deep(.markdown-resource-inline) { position: relative; }

.markdown-article :deep(.markdown-resource-tooltip) {
  display: none;
  position: absolute;
  inset-block-start: 100%;
  inset-inline-start: 0;
  z-index: 1;
  inline-size: max-content;
  max-inline-size: min(14rem, 70vw);
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  padding: .5rem;
}

.markdown-article :deep(.markdown-resource-inline:is(:hover, :focus-within) > .markdown-resource-tooltip) { display: block; }

.markdown-article {
  container-type: inline-size;
  scroll-margin-block-start: 6rem;
}

/* Keep prose readable without squeezing the image grid or its breakpoint. */
.markdown-article :deep(:is(p, ul, ol, blockquote, pre, table, .markdown-heading, .markdown-callout, .markdown-footnote)) {
  max-inline-size: 76ch;
}

.contents {
  align-self: start;
  min-inline-size: 0;
  margin-block-end: 1rem;
  padding-inline: .75rem;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  background: var(--color-soft);
}

.contents summary {
  min-block-size: 44px;
  padding-block: .35rem;
  font-weight: 650;
  cursor: pointer;
}

.contents ol {
  max-block-size: min(60dvh, 32rem);
  margin: 0 0 .5rem;
  padding: 0;
  overflow-y: auto;
  list-style: none;
}

.contents :is(.level-2, .level-3) { padding-inline-start: .75rem; }
.contents .level-3 { padding-inline-start: 1.5rem; }

.contents a {
  display: block;
  min-block-size: 44px;
  padding: .4rem .5rem;
  border-inline-start: 3px solid transparent;
  border-radius: 4px;
  line-height: 1.5;
}

.contents a[aria-current] {
  border-inline-start-color: var(--color-primary);
  background: var(--color-surface);
  font-weight: 650;
}

@media (width >= 64rem) {
  .content-markdown.with-toc {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(10rem, 24%);
    gap: 1rem;
  }

  .contents {
    grid-area: 1 / 2;
    position: sticky;
    inset-block-start: 5rem;
  }
  .with-toc .reader-body { grid-area: 1 / 1; }
  .with-toc .reader-notice { grid-column: 1 / -1; }
}

.reading-controls {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: .5rem;
  margin-block: .75rem;
}

.reading-controls label {
  display: flex;
  align-items: center;
  gap: .5rem;
  min-block-size: 44px;
}
.reading-controls button { min-block-size: 44px; }
.reader-notice:empty { margin: 0; }

.content-markdown :deep(a) {
  text-decoration: underline;
  color: var(--color-primary-hover);
  text-underline-offset: 0.15em;
}

.content-markdown :deep(.markdown-heading) {
  display: flex;
  flex-wrap: wrap;
  gap: 0 .5rem;
  align-items: baseline;
}
.content-markdown :deep([data-markdown-heading]) { scroll-margin-block-start: 6rem; }

.content-markdown :deep(.heading-copy) {
  min-block-size: 44px;
  padding: .25rem .45rem;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--color-primary-hover);
  text-decoration: underline;
  font-size: .8rem;
}

.content-markdown :deep(blockquote) {
  margin-inline: 0;
  border-inline-start: 3px solid var(--color-primary);
  padding: .4rem 1rem;
  color: var(--color-muted);
}

.content-markdown :deep(pre) {
  overflow-x: auto;
  padding: 1rem;
  border-radius: 10px;
  background: var(--color-soft);
}

.content-markdown :deep(p + p) { margin-block-start: .7rem; }

.content-markdown :deep(table) {
  max-inline-size: 100%;
  table-layout: fixed;
}

.content-markdown :deep(.markdown-callout) {
  margin-block: .75rem;
  padding: .65rem .85rem;
  border-inline-start: 3px solid var(--color-primary);
  border-radius: .4rem;
  background: var(--color-soft);
}

.content-markdown :deep(.callout-warning),
.content-markdown :deep(.callout-important) {
  border-inline-start-color: var(--color-warning);
  background: var(--color-warning-soft);
}

.content-markdown :deep(.markdown-callout summary) {
  min-block-size: 44px;
  cursor: pointer;
}

.content-markdown :deep(.syntax-keyword) {
  color: var(--color-primary-hover);
  font-weight: 650;
}

.content-markdown :deep(.syntax-string) { color: var(--color-success); }
.content-markdown :deep(.syntax-literal) { color: var(--color-warning); }
.content-markdown :deep(.syntax-property) { color: var(--color-info); }

.content-markdown :deep(.syntax-comment) {
  color: var(--color-muted);
  font-style: italic;
}

.content-markdown :deep(.markdown-footnote) {
  border-block-start: 1px solid var(--color-border);
  margin-block: .6rem;
}

.content-markdown :deep(td), .content-markdown :deep(th) {
  padding: .4rem .7rem;
  border: 1px solid var(--color-border);
}
</style>
