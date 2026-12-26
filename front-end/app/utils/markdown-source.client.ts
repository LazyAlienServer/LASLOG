import { Compartment, EditorSelection, EditorState, Transaction } from '@codemirror/state'
import { EditorView, keymap, lineNumbers } from '@codemirror/view'
import { defaultKeymap, history, historyKeymap, redo, undo } from '@codemirror/commands'
import { markdown } from '@codemirror/lang-markdown'
import { defaultHighlightStyle, syntaxHighlighting } from '@codemirror/language'
import { sourceEdit } from './markdown-authoring'
import type { EditorHooks, EditorRange, MarkdownSurface } from './markdown-authoring'

export function mountSource(root: HTMLElement, text: string, label: string, disabled: boolean, hooks: EditorHooks): MarkdownSurface {
  const editable = new Compartment()
  const permissions = (locked: boolean) => [EditorState.readOnly.of(locked), EditorView.editable.of(!locked)]
  const view = new EditorView({
    parent: root,
    state: EditorState.create({ doc: text, extensions: [
      editable.of(permissions(disabled)), EditorView.lineWrapping, markdown(), syntaxHighlighting(defaultHighlightStyle), lineNumbers(), history(),
      EditorView.contentAttributes.of({ 'aria-label': label, 'aria-multiline': 'true', dir: 'auto' }),
      keymap.of([...defaultKeymap, ...historyKeymap]),
      EditorView.domEventHandlers({
        keydown(event, editor) {
          const { from, empty } = editor.state.selection.main
          if (event.key !== '/' || event.isComposing || editor.composing || editor.state.readOnly || !empty || from !== editor.state.doc.lineAt(from).from) return false
          hooks.slash()
          return true
        },
      }),
      EditorView.updateListener.of((update) => {
        if (update.docChanged && update.transactions.some(tr => tr.annotation(Transaction.addToHistory) !== false)) hooks.change(update.state.sliceDoc())
        if (update.selectionSet || update.focusChanged) {
          const { from, empty } = update.state.selection.main
          if (empty || !update.view.hasFocus) hooks.selection(null)
          else update.view.requestMeasure({
            read: editor => editor.coordsAtPos(from),
            write: coordinates => hooks.selection(coordinates ? DOMRect.fromRect({ x: coordinates.left, y: coordinates.top, height: coordinates.bottom - coordinates.top }) : null),
          })
        }
      }),
    ] }),
  })
  let held: EditorRange | undefined
  const range = () => held ?? { start: view.state.selection.main.from, end: view.state.selection.main.to }
  function replace({ start, end }: EditorRange, value: string, selection?: EditorRange) {
    if (view.state.readOnly) return
    held = undefined
    const position = start + value.length
    view.dispatch({ changes: { from: start, to: end, insert: value }, selection: selection ? EditorSelection.range(selection.start, selection.end) : EditorSelection.cursor(position), scrollIntoView: true })
    view.focus()
  }
  return {
    write(source) {
      if (source !== view.state.sliceDoc()) {
        held = undefined
        view.dispatch({ changes: { from: 0, to: view.state.doc.length, insert: source }, annotations: Transaction.addToHistory.of(false) })
      }
    },
    command(action, url) {
      if (view.state.readOnly || view.composing) return false
      if (action === 'undo' || action === 'redo') { view.focus(); return (action === 'undo' ? undo : redo)(view) }
      const edit = sourceEdit(view.state.sliceDoc(), range(), action, url)
      if (!edit) return false
      replace(edit.range, edit.value, edit.select)
      return true
    },
    readonly: value => view.dispatch({ effects: editable.reconfigure(permissions(value)) }),
    holdSelection: hold => { held = hold ? range() : undefined },
    focus: () => view.focus(), range, replace, destroy: () => view.destroy(),
  }
}
