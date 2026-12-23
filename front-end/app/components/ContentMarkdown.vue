<script lang="ts">
import { defineComponent, h } from 'vue'
import type { VNodeChild } from 'vue'
import MarkdownIt from 'markdown-it'
type Token = ReturnType<typeof parser.parse>[number]

const parser = new MarkdownIt({ html: false, linkify: false, breaks: true })
const allowed = new Set(['em', 'strong', 's', 'code', 'p', 'blockquote', 'ol', 'ul', 'li', 'table', 'thead', 'tbody', 'th', 'tr', 'td', 'h1', 'h2', 'h3', 'h4', 'h5', 'h6'])
const imagePath = /^\/api\/v1\/works\/([a-f0-9-]{36})\/files\/[a-f0-9-]{36}\/content\?disposition=inline$/i
const localPage = /^\/(?:projects|servers|profiles|works|announcements|polls|people)(?:\/[a-zA-Z0-9_-]+)*(?:\?(?:id|poll|work)=[a-f0-9-]{36})?$/

function safeLink(href: string) {
  if (localPage.test(href)) return href
  if (!/^https:\/\//i.test(href)) return null
  try {
    const url = new URL(href)
    return url.username || url.password ? null : url.href
  } catch { return null }
}

// Render Markdown tokens as Vue nodes. No raw HTML, plugin-supplied attributes or third-party images.
function renderTokens(tokens: Token[], workId?: string) {
  const root: VNodeChild[] = []
  const stack = [root]
  for (const token of tokens) {
    const output = stack.at(-1)!
    if (token.nesting === -1) { stack.pop(); continue }
    if (token.nesting === 1) {
      const children: VNodeChild[] = []
      const href = token.type === 'link_open' ? safeLink(String(token.attrGet('href') ?? '')) : null
      const tag = allowed.has(token.tag) ? token.tag : 'span'
      output.push(href ? h('a', { href, rel: 'noreferrer noopener' }, children) : h(tag, children))
      stack.push(children)
    } else if (token.type === 'inline') output.push(...renderTokens(token.children ?? [], workId))
    else if (token.type === 'code_inline') output.push(h('code', token.content))
    else if (token.type === 'fence' || token.type === 'code_block') output.push(h('pre', h('code', token.content)))
    else if (token.type === 'hr') output.push(h('hr'))
    else if (token.type === 'softbreak' || token.type === 'hardbreak') output.push(h('br'))
    else if (token.type === 'image') {
      const src = String(token.attrGet('src') ?? '')
      if (workId && imagePath.exec(src)?.[1] === workId) output.push(h('img', { src, alt: token.content, loading: 'lazy', decoding: 'async' }))
      else output.push(token.content || '图片不可用')
    } else output.push(token.content)
  }
  return root
}

export default defineComponent({
  props: { source: { type: String, required: true }, workId: { type: String, default: undefined } },
  setup(props) {
    return () => h('div', { class: 'content-markdown' }, renderTokens(parser.parse(props.source, {}), props.workId))
  },
})
</script>

<style scoped>
.content-markdown {
  font-size: 1rem;
  line-height: 1.85;
  overflow-wrap: anywhere;
  overflow-x: auto;
}

.content-markdown :deep(a) {
  text-decoration: underline;
  color: var(--color-primary-hover);
}

.content-markdown :deep(img) {
  display: block;
  max-width: 100%;
  height: auto;
  border-radius: 12px;
}

.content-markdown :deep(blockquote) {
  margin-inline: 0;
  border-left: 3px solid var(--color-primary);
  padding: 0.4rem 1rem;
  color: var(--color-muted);
}

.content-markdown :deep(pre) {
  overflow-x: auto;
  padding: 1rem;
  border-radius: 10px;
  background: var(--color-soft);
}
.content-markdown :deep(p + p) { margin-top: 0.7rem; }

.content-markdown :deep(td), .content-markdown :deep(th) {
  padding: 0.4rem 0.7rem;
  border: 1px solid var(--color-border);
}
</style>
