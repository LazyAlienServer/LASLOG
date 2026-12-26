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
    const footnote = /^\[\^([a-z\d_-]{1,32})\]:(?:[ \t]+(.*))?$/i.exec(first)
    if (footnote) {
      const opening = footnote[2] ?? ''
      const indent = state.blkIndent + 4
      let close = start + 1
      let length = opening.length
      let tooLong = length > 8000
      // Blank lines only belong to the note when another indented line follows.
      for (let next = close; next < end && !tooLong; next++) {
        if (state.isEmpty(next)) { if (next - start >= 64) break; continue }
        if (state.sCount[next]! < indent) break
        length += state.eMarks[next]! - state.bMarks[next]! + next - close + 1
        tooLong = next - start > 64 || length > 8000
        close = next + 1
      }
      if (!opening.trim() && close === start + 1) return false
      if (silent) return true
      const token = state.push(tooLong ? 'text' : 'laslog_footnote_def', 'aside', 0)
      token.info = footnote[1]!
      token.content = tooLong ? first
        : close === start + 1 ? opening
          : (opening ? `${opening}\n` : '') + state.getLines(start + 1, close, indent, false)
      state.line = tooLong ? start + 1 : close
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
  // Footnotes share ordinary Markdown links; reference directives remain literal.
  parser.core.ruler.after('inline', 'laslog_footnote_inline', (state) => {
    const env = { ...state.env, laslogReferences: false }
    for (const token of state.tokens) {
      if (token.type !== 'laslog_footnote_def') continue
      token.children = []
      for (const paragraph of token.content.split(/\n[ \t]*\n+/)) {
        if (!paragraph.trim()) continue
        const inline = new state.Token('inline', '', 0)
        inline.children = []
        state.md.inline.parse(paragraph, state.md, env, inline.children)
        token.children.push(new state.Token('paragraph_open', 'p', 1), inline, new state.Token('paragraph_close', 'p', -1))
      }
    }
  })
}
