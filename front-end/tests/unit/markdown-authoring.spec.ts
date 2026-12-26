import { describe, expect, it } from 'vitest'
import { parseContentMarkdown } from '../../app/utils/content-markdown'
import { needsLiteralSource, sourceEdit } from '../../app/utils/markdown-authoring'
import { mermaidFlowchart } from '../../app/utils/mermaid-flowchart'

describe('safe Markdown editor boundaries', () => {
  it('keeps syntax that cannot be visually serialized in its original source mode', () => {
    for (const source of [':user[]{id="abcdef00-0000-0000-0000-000000000001"}', '::work[Card]{id="unknown"}', ':::details More\ntext\n:::', 'is $x^2$ defined?', '[^note]: Note', '[ref]: https://example.invalid', '## Title {#stable}']) {
      expect(needsLiteralSource(source)).toBe(true)
    }
    expect(needsLiteralSource('~~~txt\n:user[]{id="literal"} $x$\n~~~\n\n![Alt](https://example.invalid)')).toBe(false)
    expect(needsLiteralSource('* <br />\n\n> <br />')).toBe(false)
    expect(needsLiteralSource('* <br onclick="doNotImport()">')).toBe(true)
    expect(needsLiteralSource('<img src="https://example.invalid">')).toBe(true)
  })

  it('formats only the selected text when editing around retained literals', () => {
    const original = 'Orient :user[]{id="abc"}\n\n~~~js\n"$x$"\n~~~'
    const action = sourceEdit(original, { start: 0, end: 6 }, 'bold')!
    const next = original.slice(0, action.range.start) + action.value + original.slice(action.range.end)
    expect(next).toBe('**Orient** :user[]{id="abc"}\n\n~~~js\n"$x$"\n~~~')
  })

  it('keeps inline math, footnotes and bounded containers separate from code', () => {
    const { parts, footnotes } = parseContentMarkdown(':::details More\nA **bold** $x^2$[^one]\n:::\n\n[^one]: Note\n\n`$literal$`')
    const tokens = parts.flatMap(part => 'token' in part ? [part.token, ...part.token.children ?? []] : [])
    expect(tokens.filter(token => token.type.startsWith('laslog_')).map(token => [token.type, token.content])).toEqual([
      ['laslog_container_open', 'More'], ['laslog_math_inline', 'x^2'], ['laslog_footnote_ref', 'one'], ['laslog_container_close', ''], ['laslog_footnote_def', 'Note'],
    ])
    expect(footnotes.has('one')).toBe(true)
    expect(tokens.find(token => token.type === 'code_inline')?.content).toBe('$literal$')
  })

  it('rejects directives, cycles and external references from the strict Mermaid grammar', () => {
    expect(mermaidFlowchart('flowchart LR\nA[入口] --> B[检查]\nB --> C[完成]')?.arrows.map(edge => edge.label)).toEqual(['入口 → 检查', '检查 → 完成'])
    for (const value of ['%%{init: {}}%%\nflowchart TD\nA --> B', 'flowchart TD\nA --> B\nclick A "https://example.invalid"', 'flowchart TD\nA[<img src=x>] --> B', 'flowchart TD\nA --> B\nB --> A']) expect(mermaidFlowchart(value)).toBeNull()
  })
})
