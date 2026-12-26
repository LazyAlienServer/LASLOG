import { highlightTree, tagHighlighter, tags } from '@lezer/highlight'

export type CodeLanguage = 'js' | 'javascript' | 'json'
export type CodeSpan = { text: string, style?: string }

const highlighter = tagHighlighter([
  { tag: tags.keyword, class: 'syntax-keyword' },
  { tag: [tags.string, tags.regexp], class: 'syntax-string' },
  { tag: [tags.number, tags.bool, tags.null], class: 'syntax-literal' },
  { tag: tags.propertyName, class: 'syntax-property' },
  { tag: tags.comment, class: 'syntax-comment' },
])

export async function highlightCode(source: string, language: CodeLanguage) {
  const grammar = language === 'json'
    ? (await import('@codemirror/lang-json')).jsonLanguage
    : (await import('@codemirror/lang-javascript')).javascriptLanguage
  const spans: CodeSpan[] = []
  let last = 0
  highlightTree(grammar.parser.parse(source), highlighter, (from, to, style) => {
    if (from > last) spans.push({ text: source.slice(last, from) })
    spans.push({ text: source.slice(from, to), style })
    last = to
  })
  if (last < source.length) spans.push({ text: source.slice(last) })
  return spans
}
