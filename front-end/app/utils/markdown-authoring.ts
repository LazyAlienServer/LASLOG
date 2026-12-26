import { resourceDirectiveAt } from './resource-references'
import type { ResourceReference } from './resource-references'

export interface EditorRange { start: number, end: number }
export type EditorCommand = 'undo' | 'redo' | 'heading' | 'bold' | 'italic' | 'strike' | 'list' | 'ordered' | 'quote' | 'code' | 'block' | 'table' | 'rule' | 'link'
export type EditorMode = 'visual' | 'source' | 'preview'
export interface EditorHooks {
  change: (value: string) => void
  literal: (value: string) => void
  selection: (rectangle: DOMRect | null) => void
  slash: () => void
  mention?: () => boolean
  siteLink?: (raw: string) => string | undefined
  pastedSiteLink?: (href: string, replace: (markdown: string) => boolean) => void
  reference?: (entry: ResourceReference, replace: (markdown?: string) => boolean, trigger: HTMLButtonElement) => void
}
export interface MarkdownSurface {
  command: (action: EditorCommand, url?: string) => boolean
  write: (source: string) => void
  readonly: (value: boolean) => void
  focus: () => void
  holdSelection: (hold: boolean) => void
  range?: () => EditorRange
  replace?: (range: EditorRange, value: string, select?: EditorRange) => void
  insertText?: (value: string) => boolean
  insertLiteral?: (value: string) => boolean
  destroy: () => void | Promise<void>
}

function withoutResourceDirectives(line: string) {
  let output = ''
  let cursor = 0
  for (let i = line.indexOf(':'); i >= 0; i = line.indexOf(':', i + 1)) {
    if (line[i - 1] === ':') continue
    const match = resourceDirectiveAt(line, i)
    if (!match) continue
    output += line.slice(cursor, i)
    cursor = match.end
    i = cursor - 1
  }
  return cursor ? output + line.slice(cursor) : line
}

export function needsLiteralSource(markdown: string) {
  let fence: string | undefined
  for (const line of markdown.split(/\r?\n/)) {
    const marker = /^(?: {0,3}>\s*)* {0,3}(`{3,}|~{3,})(.*)$/.exec(line)
    if (fence) {
      if (marker && marker[1]![0] === fence[0] && marker[1]!.length >= fence.length && !marker[2]!.trim()) fence = undefined
      continue
    }
    if (marker) { fence = marker[1]; continue }
    // Crepe emits this exact placeholder while a paragraph, list item or quote
    // is empty. It never carries attributes and must not eject a live editor.
    if (/^[ \t]*(?:>[ \t]*)*(?:(?:[*+-]|\d+[.)])[ \t]+)?<br \/>[ \t]*$/.test(line)) continue
    // These extensions are not represented by the visual document schema. Never round-trip them through it.
    if (/(?:^|[^\\]):{1,3}[a-z][\w-]*\[|(?:^|\s):::+|\{#[^}\r\n]+\}|\[\^[^\]\r\n]+\]|^\s{0,3}\[[^\]]+\]:|(?:^|[^\\])\$(?!\s)[^$]*\$|^\s*\$\$\s*$|<(?:!--|\/?[a-z][\w-]*(?:[ \t/>]))/i.test(withoutResourceDirectives(line))) return true
  }
  return false
}

const inline = { bold: '**', italic: '*', strike: '~~', code: '`' } as const
const block = { heading: '## ', list: '- ', ordered: '1. ', quote: '> ' } as const
const inserts = { rule: '---', block: '```text\n\n```', table: '| 列 1 | 列 2 |\n| --- | --- |\n|  |  |' } as const

export function sourceEdit(source: string, range: EditorRange, action: EditorCommand, url?: string) {
  const { start, end } = range
  const selected = source.slice(start, end)
  if (action in inline) {
    const mark = inline[action as keyof typeof inline]
    if (source.slice(start - mark.length, start) === mark && source.slice(end, end + mark.length) === mark) {
      return { range: { start: start - mark.length, end: end + mark.length }, value: selected, select: { start: start - mark.length, end: end - mark.length } }
    }
    return { range, value: `${mark}${selected}${mark}`, select: { start: start + mark.length, end: end + mark.length } }
  }
  if (action in block) {
    const line = start === 0 ? 0 : source.lastIndexOf('\n', start - 1) + 1
    const prefix = block[action as keyof typeof block]
    return { range: { start: line, end: line }, value: prefix, select: { start: start + prefix.length, end: end + prefix.length } }
  }
  if (action in inserts) {
    const value = `\n\n${inserts[action as keyof typeof inserts]}\n\n`
    return { range, value }
  }
  if (action === 'link' && url) {
    const label = selected.replace(/[[\]\\]/g, '\\$&').replace(/\r?\n/g, ' ')
    return { range, value: `[${label || '链接'}](<${url}>)` }
  }
}
