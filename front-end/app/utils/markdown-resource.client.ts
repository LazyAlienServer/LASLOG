import { $nodeSchema, $remark } from '@milkdown/kit/utils'
import type { RemarkPluginRaw } from '@milkdown/kit/transformer'
import { parseResourceDirective } from './resource-references'
import { resourceKinds } from './resource-picker'

const tokenType = 'laslogResource'
const prefixes = resourceKinds.flatMap(kind => [`:${kind}[`, `::${kind}[`])

type Code = number | null
type State = (code: Code) => State | undefined
type Position = { start: { offset: number }, end: { offset: number } }
type Token = Position & { type: string }
type Tree = { type: string, value?: string, children?: Tree[], position?: Position }
type Compiler = { enter: (tree: Tree, token: Token) => void, exit: (token: Token) => void, sliceSerialize: (token: Token) => string }
type Effects = { enter: (type: string) => void, exit: (type: string) => void, consume: (code: number) => void }
type Processor = ThisParameterType<RemarkPluginRaw<Record<string, never>>>
type SyntaxData = { micromarkExtensions?: unknown[], fromMarkdownExtensions?: unknown[], toMarkdownExtensions?: unknown[] }

function tokenize(this: { previous: Code }, effects: Effects, ok: State, nok: State): State {
  if (this.previous === 58) return nok
  let markup = ''
  let prefix = true
  return function read(code): State | undefined {
    if (code === null || (code < 0 && code !== -2 && code !== -1) || markup.length >= 320) return nok(code)
    const char = code === -2 ? '\t' : code === -1 ? '' : String.fromCharCode(code)
    markup += char
    if (prefix && !prefixes.some(value => value.startsWith(markup))) return nok(code)
    if (prefix && markup.endsWith('[')) prefix = false
    if (markup === ':') effects.enter(tokenType)
    effects.consume(code)
    if (char === '}' && parseResourceDirective(markup)) {
      effects.exit(tokenType)
      return ok
    }
    return read
  }
}

function normalize(tree: Tree, enclosed = false): Tree {
  const children = tree.children
  if (!children) return tree
  const inLink = enclosed || ['link', 'linkReference', 'image', 'imageReference'].includes(tree.type)
  const standalone = tree.type === 'paragraph' && children.every(node => node.type === tokenType || (node.type === 'text' && !node.value?.trim()))
    && children.filter(node => node.type === tokenType).length === 1
  for (const node of children) {
    if (node.type !== tokenType) normalize(node, inLink)
    else if (inLink || (node.value?.startsWith('::') && !standalone)) node.type = 'text'
  }
  return tree
}

export function installResourceSyntax(this: Processor) {
  const data: SyntaxData = this.data()
  ;(data.micromarkExtensions ??= []).push({ text: { 58: { tokenize } } })
  ;(data.fromMarkdownExtensions ??= []).push({
    enter: { [tokenType](this: Compiler, token: Token) { this.enter({ type: tokenType, value: this.sliceSerialize(token) }, token) } },
    exit: { [tokenType](this: Compiler, token: Token) { this.exit(token) } },
    transforms: [normalize],
  })
  ;(data.toMarkdownExtensions ??= []).push({ handlers: { [tokenType]: (node: Tree) => node.value ?? '' } })
}

export const resourceRemark = $remark('laslogResources', () => installResourceSyntax)

/** URLs, identifiers, and aliases stay in the document, never in edit-surface DOM. */
export const resourceAtom = $nodeSchema('laslog_resource', () => ({
  group: 'inline', inline: true, atom: true, marks: '',
  attrs: { markup: { default: '' } },
  parseDOM: [],
  toDOM: () => ['span', { class: 'author-resource-token' }, '站内资源'],
  parseMarkdown: {
    match: node => node.type === tokenType,
    runner: (state, node, type) => { state.addNode(type, { markup: node.value }) },
  },
  toMarkdown: {
    match: node => node.type.name === 'laslog_resource',
    runner: (state, node) => { state.addNode(tokenType, undefined, node.attrs.markup) },
  },
}))
