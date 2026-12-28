import { LanguageDescription } from '@codemirror/language'
import { CrepeBuilder } from '@milkdown/crepe/builder'
import { codeMirror } from '@milkdown/crepe/feature/code-mirror'
import { listItem } from '@milkdown/crepe/feature/list-item'
import { table } from '@milkdown/crepe/feature/table'
import { documentSerializerCtx, editorViewCtx, editorViewOptionsCtx, markdownSourceKey, parserCtx } from '@milkdown/kit/core'
import { uploadPlugin } from '@milkdown/kit/plugin/upload'
import { imageSchema, linkSchema, toggleBlockquoteCommand, toggleBulletListCommand, toggleOrderedListCommand } from '@milkdown/kit/preset/commonmark'
import { createTable } from '@milkdown/kit/preset/gfm'
import { setBlockType, toggleMark } from '@milkdown/kit/prose/commands'
import { redo, undo } from '@milkdown/kit/prose/history'
import { Slice } from '@milkdown/kit/prose/model'
import { Plugin, Selection, TextSelection } from '@milkdown/kit/prose/state'
import type { SelectionBookmark } from '@milkdown/kit/prose/state'
import type { EditorView } from '@milkdown/kit/prose/view'
import { callCommand } from '@milkdown/kit/utils'
import '@milkdown/crepe/theme/common/style.css'
import '@milkdown/crepe/theme/frame.css'
import { needsLiteralSource } from './markdown-authoring'
import { resourceAtom, resourceRemark } from './markdown-resource.client'
import { parseResourceDirective } from './resource-references'
import type { EditorHooks, MarkdownSurface } from './markdown-authoring'

// Replace the schema entries before the document or any clipboard DOM is built.
// Destinations remain in the Markdown model, never in the editing DOM.
const inertImage = imageSchema.extendSchema(base => ctx => ({
  ...base(ctx),
  parseDOM: [],
  toDOM: node => ['span', { class: 'author-image-token', 'aria-label': '图片引用，切换预览查看' }, String(node.attrs.alt || '图片引用')],
}))
const inertLink = linkSchema.extendSchema(base => ctx => ({
  ...base(ctx),
  parseDOM: [],
  toDOM: () => ['span', { class: 'author-link-token' }, 0],
}))

export async function mountVisual(root: HTMLElement, text: string, label: string, disabled: boolean, hooks: EditorHooks): Promise<MarkdownSurface> {
  const crepe = new CrepeBuilder({ root, defaultValue: text, preserveSource: true, ariaLabel: label, tabIndent: false })
    .addFeature(listItem)
    .addFeature(table)
    .addFeature(codeMirror, {
      // A language module is needed only if the document actually contains a matching fence.
      languages: [
        LanguageDescription.of({ name: 'JavaScript', alias: ['js'], load: async () => (await import('@codemirror/lang-javascript')).javascript() }),
        LanguageDescription.of({ name: 'JSON', load: async () => (await import('@codemirror/lang-json')).json() }),
      ],
    })
  let syncing = false
  let disposed = false
  let initialized = false
  let compositionFrame = 0
  let emitted = text
  function insertLiteral(view: EditorView, value: string, at?: number, replace?: readonly [number, number]) {
    if (!view.editable || !value || view.composing) return false
    const tr = view.state.tr
    if (at !== undefined) tr.setSelection(Selection.near(tr.doc.resolve(at)))

    // Compute the Markdown selection from a throwaway transaction; the
    // unsupported syntax is inserted verbatim in source, not through Crepe.
    const marker = `laslogpaste${crypto.randomUUID().replaceAll('-', '')}`
    const replacement = view.state.apply(replace ? tr.replaceWith(...replace, tr.doc.type.schema.text(marker)) : tr.insertText(marker))
    const markdown = crepe.editor.ctx.get(documentSerializerCtx)(replacement.doc, markdownSourceKey.getState(replacement))
    const offset = markdown.indexOf(marker)
    if (offset < 0) return false
    const source = markdown.slice(0, offset) + value + markdown.slice(offset + marker.length)
    hooks.literal(emitted.endsWith('\n') ? source : source.replace(/\n$/, ''))
    return true
  }
  function insertReference(view: EditorView, markup: string, range?: readonly [number, number]) {
    const { tr, schema } = view.state
    if (!view.editable || view.composing) return false
    if (range) tr.setSelection(TextSelection.create(tr.doc, ...range))
    if (!markup) {
      if (!range) return false
      view.dispatch(tr.deleteRange(...range).scrollIntoView())
      return true
    }
    const reference = parseResourceDirective(markup)
    if (!reference) return false
    const node = schema.nodes.laslog_resource!.create({ markup })
    const $from = tr.selection.$from
    if ($from.parent.type.spec.code) return false
    if (reference.form === 'inline') tr.replaceSelectionWith(node, false)
    else {
      if (range && $from.parent.childCount === 1 && $from.parent.firstChild?.type === node.type) tr.replaceSelectionWith(node, false)
      else tr.replaceSelectionWith(schema.nodes.paragraph!.create(null, node), false)
    }
    view.dispatch(tr.scrollIntoView())
    view.focus()
    return true
  }

  function publish() {
    if (!initialized || disposed || syncing) return
    const raw = crepe.getMarkdown()
    // Keep the existing EOF convention; the serializer adds a final newline to a rewritten block.
    const value = emitted.endsWith('\n') ? raw : raw.replace(/\n$/, '')
    if (value !== emitted) { emitted = value; hooks.change(value) }
  }
  // LASLOG owns staging; remove the independent upload plugin, not the
  // Markdown image input rule or ProseMirror's selection behavior.
  await crepe.editor.remove([...imageSchema, ...linkSchema, uploadPlugin])
  crepe.editor.use(inertImage).use(inertLink).use(resourceRemark).use(resourceAtom).config((ctx) => {
    function acceptText(view: EditorView, value: string, htmlOnly: boolean, at?: number) {
      if (!view.editable || !value) return
      const tr = view.state.tr
      if (at !== undefined) tr.setSelection(Selection.near(tr.doc.resolve(at)))
      const { $from } = tr.selection
      if ($from.parent.type.spec.code) { view.dispatch(tr.insertText(value)); return }
      if (htmlOnly || needsLiteralSource(value)) { insertLiteral(view, value, at); return }
      const doc = ctx.get(parserCtx)(value)
      view.dispatch((doc.content.size ? tr.replaceSelection(Slice.maxOpen(doc.content)) : tr.insertText(value)).scrollIntoView())
    }
    ctx.update(editorViewOptionsCtx, options => ({
      ...options,
      attributes: { ...options.attributes, dir: 'auto', 'aria-multiline': 'true' },
      nodeViews: {
        ...options.nodeViews,
        laslog_resource(node, view, getPos) {
          const dom = document.createElement('button')
          dom.type = 'button'
          dom.className = 'author-resource-token'
          dom.contentEditable = 'false'
          dom.textContent = '站内资源'
          dom.disabled = !hooks.reference
          dom.addEventListener('click', () => {
            const from = getPos()
            const target = parseResourceDirective(node.attrs.markup)
            if (from === undefined || !target || !view.editable || !hooks.reference) return
            const snapshot = view.state.doc
            hooks.reference(target, (markdown) => snapshot === view.state.doc
              && insertReference(view, markdown ?? '', [from, from + node.nodeSize]), dom)
          })
          return { dom, stopEvent: event => event.type !== 'dragstart' }
        },
      },
      handleDOMEvents: {
        paste(view, event) {
          event.preventDefault()
          if (!view.editable || event.clipboardData?.files.length) return true
          const text = event.clipboardData?.getData('text/plain')
          const raw = text?.trim()
          const href = !view.composing && raw && !view.state.selection.$from.parent.type.spec.code && hooks.siteLink?.(raw)
          const mark = view.state.schema.marks.link
          if (href && raw && mark) {
            const from = view.state.selection.from
            const link = view.state.schema.text(raw, [mark.create({ href })])
            view.dispatch(view.state.tr.replaceSelectionWith(link, false).scrollIntoView())
            const doc = view.state.doc
            const end = from + raw.length
            hooks.pastedSiteLink?.(href, (markup) => {
              if (view.state.doc !== doc || !view.editable || view.composing) return false
              return insertReference(view, markup.trim(), [from, end]) || insertLiteral(view, markup, undefined, [from, end])
            })
            return true
          }
          acceptText(view, text || event.clipboardData?.getData('text/html') || '', !text)
          return true
        },
        drop(view, event) {
          event.preventDefault()
          if (!view.editable || view.dragging || event.dataTransfer?.files.length) return true
          const text = event.dataTransfer?.getData('text/plain')
          const at = view.posAtCoords({ left: event.clientX, top: event.clientY })?.pos
          acceptText(view, text || event.dataTransfer?.getData('text/html') || '', !text, at)
          return true
        },
        compositionend() {
          cancelAnimationFrame(compositionFrame)
          compositionFrame = requestAnimationFrame(publish)
          return false
        },
      },
      handleKeyDown(view, event) {
        const { $from, empty } = view.state.selection
        if (event.isComposing || view.composing || !view.editable || !empty || $from.parent.type.spec.code || event.ctrlKey || event.metaKey || event.altKey) return false
        if (event.key === '@' && ($from.parentOffset === 0 || /\s/u.test($from.parent.textBetween($from.parentOffset - 1, $from.parentOffset)))) return hooks.mention?.() ?? false
        if (event.key !== '/' || $from.parentOffset !== 0 || $from.parent.type.name !== 'paragraph') return false
        hooks.slash()
        return true
      },
      plugins: [...options.plugins ?? [], new Plugin({
        view: () => ({ update(view, prev) {
          if (!view.composing && !view.state.doc.eq(prev.doc)) publish()
          const { from, empty } = view.state.selection
          if (!view.state.selection.eq(prev.selection)) {
            const coords = !empty && view.hasFocus() ? view.coordsAtPos(from) : null
            hooks.selection(coords ? DOMRect.fromRect({ x: coords.left, y: coords.top, height: coords.bottom - coords.top }) : null)
          }
        } }),
      })],
    }))
  })
  crepe.setReadonly(disabled)
  try { await crepe.create() } catch (error) { await crepe.destroy(); throw error }
  initialized = true
  const view = crepe.editor.ctx.get(editorViewCtx)
  let held: SelectionBookmark | undefined
  function restoreSelection() {
    if (!held) return
    const selection = held.resolve(view.state.doc)
    held = undefined
    if (!view.state.selection.eq(selection)) view.dispatch(view.state.tr.setSelection(selection))
  }
  return {
    write(value) {
      if (value === emitted) return
      held = undefined
      emitted = value
      syncing = true
      crepe.setMarkdown(value, { addToHistory: false })
      syncing = false
    },
    command(action, url) {
      if (!view.editable || view.composing) return false
      view.focus()
      restoreSelection()
      const { state, dispatch } = view
      const { nodes, marks } = state.schema
      if (action === 'undo') return undo(state, dispatch)
      if (action === 'redo') return redo(state, dispatch)
      if (action === 'bold') return toggleMark(marks.strong!)(state, dispatch)
      if (action === 'italic') return toggleMark(marks.emphasis!)(state, dispatch)
      if (action === 'strike') return toggleMark(marks.strike_through!)(state, dispatch)
      if (action === 'code') return toggleMark(marks.inlineCode!)(state, dispatch)
      if (action === 'heading') return setBlockType(nodes.heading!, { level: 2 })(state, dispatch)
      if (action === 'block') return setBlockType(nodes.code_block!)(state, dispatch)
      if (action === 'quote') return crepe.editor.action(callCommand(toggleBlockquoteCommand.key))
      if (action === 'list') return crepe.editor.action(callCommand(toggleBulletListCommand.key))
      if (action === 'ordered') return crepe.editor.action(callCommand(toggleOrderedListCommand.key))
      if (action === 'rule' || action === 'table') {
        const node = action === 'rule' ? nodes.hr!.create() : createTable(crepe.editor.ctx, 2, 2)
        dispatch(state.tr.replaceSelectionWith(node).scrollIntoView())
        return true
      }
      if (action === 'link' && url) {
        const { from, to, empty } = state.selection
        const mark = marks.link!.create({ href: url })
        dispatch(empty ? state.tr.replaceSelectionWith(state.schema.text('链接', [mark]), false) : state.tr.addMark(from, to, mark))
        return true
      }
      return false
    },
    holdSelection: hold => { held = hold ? view.state.selection.getBookmark() : undefined },
    insertText(value) {
      if (!view.editable || view.composing) return false
      restoreSelection()
      view.dispatch(view.state.tr.insertText(value).scrollIntoView())
      view.focus()
      return true
    },
    insertLiteral(value) {
      restoreSelection()
      if (insertReference(view, value.trim())) return true
      if (!needsLiteralSource(value) && view.editable && !view.composing && !view.state.selection.$from.parent.type.spec.code) {
        const doc = crepe.editor.ctx.get(parserCtx)(value)
        if (doc.content.size) {
          const slice = value.startsWith('\n\n') ? new Slice(doc.content, 0, 0) : Slice.maxOpen(doc.content)
          view.dispatch(view.state.tr.replaceSelection(slice).scrollIntoView())
          view.focus()
          return true
        }
      }
      return insertLiteral(view, value)
    },
    readonly: value => { crepe.setReadonly(value) }, focus: () => view.focus(),
    async destroy() { disposed = true; cancelAnimationFrame(compositionFrame); await crepe.destroy() },
  }
}
