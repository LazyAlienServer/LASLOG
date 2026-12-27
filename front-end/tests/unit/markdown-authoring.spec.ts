import { describe, expect, it } from 'vitest'
import { parseContentMarkdown } from '../../app/utils/content-markdown'
import { needsLiteralSource, sourceEdit } from '../../app/utils/markdown-authoring'
import { mermaidFlowchart } from '../../app/utils/mermaid-flowchart'
import { mermaidSequence } from '../../app/utils/mermaid-sequence'

describe('safe Markdown editor boundaries', () => {
  const resourceId = 'abcdef00-0000-0000-0000-000000000001'
  it('allows visual editing for supported references with a default label, alias, or standalone card', () => {
    for (const source of [
      `Before :user[]{id="${resourceId}"} after.`,
      `Before :user[Own \\[alias\\]]{id="${resourceId}"} after.`,
      `::work[Card]{id="${resourceId}" size="full"}`,
    ]) expect(needsLiteralSource(source), source).toBe(false)
  })

  it('keeps syntax that cannot be visually serialized in its original source mode', () => {
    for (const source of [
      ':user[]{id="not-a-uuid"}', '::work[Card]{id="unknown"}',
      `:user[Alias]{id="${resourceId}" size="full"}`, `:unknown[]{id="${resourceId}"}`,
      ':::details More\ntext\n:::', 'is $x^2$ defined?', '[^note]: Note',
      '[ref]: https://example.invalid', '## Title {#stable}',
    ]) expect(needsLiteralSource(source), source).toBe(true)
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

  it('renders rich footnote continuations without swallowing prose, activating HTML, or replacing the first definition', () => {
    const source = [
      'Read this[^note].',
      '',
      '[^note]: The **first** line.',
      '    Continuation with `code` and [Guide][guide].',
      '',
      '    Another *paragraph* with <span>literal HTML</span>.',
      '',
      'Keep this paragraph outside the note.',
      '',
      '[^note]: A duplicate.',
      '',
      '[guide]: /works',
    ].join('\n')
    const { parts, footnotes } = parseContentMarkdown(source)
    const tokens = parts.flatMap(part => 'token' in part ? [part.token] : [])
    const definition = tokens.find(token => token.type === 'laslog_footnote_def')
    const paragraphs = definition?.children?.filter(token => token.type === 'inline')
    expect(footnotes).toEqual(new Set(['note']))
    expect(paragraphs).toHaveLength(2)
    expect(paragraphs?.[0]?.children?.map(token => token.type)).toEqual(expect.arrayContaining(['strong_open', 'code_inline', 'link_open', 'softbreak']))
    expect(paragraphs?.[0]?.children?.find(token => token.type === 'link_open')?.attrGet('href')).toBe('/works')
    expect(paragraphs?.[1]?.children?.map(token => token.content).join('')).toContain('with <span>literal HTML</span>.')
    expect(paragraphs?.[1]?.children?.some(token => token.type === 'html_inline')).toBe(false)
    expect(tokens).toEqual(expect.arrayContaining([
      expect.objectContaining({ type: 'inline', content: 'Keep this paragraph outside the note.' }),
      expect.objectContaining({ type: 'text', content: '[^note]: A duplicate.' }),
    ]))
    expect(parseContentMarkdown(`[^over]: ${'x'.repeat(8001)}`).footnotes.has('over')).toBe(false)
  })

  it('lays out ordered sequence calls and rejects active or over-budget syntax', () => {
    const diagram = mermaidSequence('sequenceDiagram\nparticipant A as 作者\nA->>B: 提交\nB-->>A: 回执\nB->>B: 验证')
    expect(diagram?.description).toBe('作者 → B：提交；B → 作者：回执；B → B：验证')
    expect(diagram?.arrows.map(arrow => arrow.reply)).toEqual([false, true, false])
    expect(diagram?.arrows[2]?.points.split(' ')).toHaveLength(4)
    for (const body of [
      'A->>B: request\nclick A "https://example.invalid"',
      'A->>B: <img src=x>',
      'link A: https://example.invalid\nA->>B: request',
      'A->>B: https://example.invalid',
      'participant A as Writer\nparticipant A as Other\nA->>B: request',
      'A->>B: ' + 'x'.repeat(49),
      'A->>B: request\n'.repeat(21),
      Array.from({ length: 8 }, (_, index) => `A->>B${index}: request`).join('\n'),
    ]) expect(mermaidSequence(`sequenceDiagram\n${body}`)).toBeNull()
  })

  it('rejects directives, cycles and external references from the strict Mermaid grammar', () => {
    expect(mermaidFlowchart('flowchart LR\nA[入口] --> B[检查]\nB --> C[完成]')?.arrows.map(edge => edge.label)).toEqual(['入口 → 检查', '检查 → 完成'])
    for (const value of ['%%{init: {}}%%\nflowchart TD\nA --> B', 'flowchart TD\nA --> B\nclick A "https://example.invalid"', 'flowchart TD\nA[<img src=x>] --> B', 'flowchart TD\nA --> B\nB --> A']) expect(mermaidFlowchart(value)).toBeNull()
  })
})
