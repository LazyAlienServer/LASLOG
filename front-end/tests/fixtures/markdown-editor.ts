import { expect } from '@playwright/test'
import type { Locator, Page } from '@playwright/test'

export async function openMarkdownSource(page: Page, label = '正文') {
  const mode = page.getByRole('button', { name: '源码', exact: true })
  if (await mode.getAttribute('aria-pressed') !== 'true') await mode.click()
  const editor = page.getByRole('textbox', { name: label, exact: true })
  await expect(editor).toHaveClass(/cm-content/)
  return editor
}

export async function markdownSource(editor: Locator) {
  return (await editor.locator('.cm-line').allTextContents()).join('\n')
}

export async function selectSourceLines(editor: Locator, first: string, last = first) {
  await editor.evaluate((element, { first, last }) => {
    const lines = [...element.querySelectorAll('.cm-line')]
    const from = lines.find(line => line.textContent?.includes(first))!, to = lines.find(line => line.textContent?.includes(last))!
    element.focus()
    const range = document.createRange()
    range.setStart(from, 0)
    range.setEnd(to, to.childNodes.length)
    const selection = document.getSelection()!
    selection.removeAllRanges()
    selection.addRange(range)
  }, { first, last })
}
