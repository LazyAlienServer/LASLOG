import type { MarkdownIt } from 'markdown-it'

const footnoteId = /^[a-z0-9_-]{1,32}$/i

export function addMarkdownExtensions(parser: MarkdownIt) {
  parser.inline.ruler.before('link', 'laslog_footnote_ref', (state, silent) => {
    if (!state.src.startsWith('[^', state.pos)) return false
    const close = state.src.slice(state.pos + 2, state.pos + 35).indexOf(']')
    const end = state.pos + close + 2
    if (close < 0 || end >= state.posMax || state.src[end + 1] === ':') return false
    const id = state.src.slice(state.pos + 2, end)
    if (!footnoteId.test(id)) return false
    if (!silent) state.push('laslog_footnote_ref', 'sup', 0).content = id
    state.pos = end + 1
    return true
  })
  parser.inline.ruler.before('emphasis', 'laslog_math_inline', (state, silent) => {
    const { src, pos, posMax } = state
    if (src[pos] !== '$' || src[pos + 1] === '$' || /\s/.test(src[pos + 1] ?? ' ')) return false
    let end = pos + 1
    while (end < posMax && end - pos <= 1000 && src[end] !== '\n') {
      if (src[end] === '\\') { end += 2; continue }
      if (src[end] === '$') break
      end++
    }
    if (end >= posMax || end - pos <= 1 || end - pos > 1000 || src[end] !== '$' || /\s/.test(src[end - 1] ?? ' ') || /[\d$]/.test(src[end + 1] ?? '')) return false
    if (!silent) state.push('laslog_math_inline', 'span', 0).content = src.slice(pos + 1, end)
    state.pos = end + 1
    return true
  })
  parser.block.ruler.before('fence', 'laslog_extensions', (state, start, end, silent) => {
    if (state.sCount[start]! - state.blkIndent >= 4) return false
    const line = (index: number) => state.src.slice(state.bMarks[index]! + state.tShift[index]!, state.eMarks[index]!)
    const first = line(start)
    const footnote = /^\[\^([a-z\d_-]{1,32})\]:[ \t]+(.+)$/i.exec(first)
    if (footnote) {
      if (silent) return true
      const token = state.push('laslog_footnote_def', 'aside', 0)
      token.content = footnote[2]!
      token.info = footnote[1]!
      state.line = start + 1
      return true
    }
    const match = /^:::(note|tip|warning|important|details)(?:[ \t]+(.{1,100}))?[ \t]*$/.exec(first)
    const math = first.trimEnd() === '$$'
    if (!match && !math) return false
    const closer = math ? '$$' : ':::'
    let close = start + 1
    const limit = Math.min(end, start + 129)
    while (close < limit && line(close).trimEnd() !== closer) close++
    if (close === limit) return false
    if (silent) return true
    if (math) {
      const token = state.push('laslog_math_block', 'div', 0)
      token.content = state.getLines(start + 1, close, state.blkIndent, false)
    } else {
      const kind = match![1]!
      const token = state.push('laslog_container_open', kind === 'details' ? 'details' : 'aside', 1)
      token.info = kind
      token.content = match![2]?.trim() ?? ''
      state.md.block.tokenize(state, start + 1, close)
      state.push('laslog_container_close', token.tag, -1)
    }
    state.line = close + 1
    return true
  }, { alt: ['paragraph', 'reference', 'blockquote'] })
}
