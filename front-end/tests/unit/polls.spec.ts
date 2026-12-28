import { afterEach, expect, it, vi } from 'vitest'
import { pollResults } from '../../app/utils/polls'

const id = (value: number) => `00000000-0000-4000-8000-${String(value).padStart(12, '0')}`
const poll = { id: id(1), outcomeType: 'SURVEY' as const, options: [id(2), id(3)].map((id, position) => ({ id, position, label: `Option ${position}` })) }
const options = [{ optionId: id(2), total: 2 }, { optionId: id(3), total: 1 }]
const result = { participation: 2, options, conclusion: null }
const respond = (data: unknown) => vi.stubGlobal('fetch', async () => Response.json({ data }))
afterEach(() => vi.unstubAllGlobals())

it('keeps legitimate multiple-choice totals even when their sum exceeds participation', async () => {
  respond(result)
  await expect(pollResults(poll)).resolves.toEqual({ participation: 2, options: [{ id: id(2), total: 2 }, { id: id(3), total: 1 }], conclusion: null })
})

it.each([
  { ...result, options: [options[0], options[0]] },
  { ...result, options: [options[0], { optionId: id(4), total: 1 }] },
  { ...result, options: [options[0], { optionId: id(3), total: 3 }] },
  { ...result, options: options.slice(0, 1) },
  { ...result, conclusion: 'PASSED' },
])('rejects an inconsistent survey result before it reaches the view (%j)', async (value) => {
  respond(value)
  await expect(pollResults(poll)).rejects.toMatchObject({ kind: 'invalid-response' })
})

it('distinguishes an undisclosed result from an invalid response', async () => {
  vi.stubGlobal('fetch', async () => Response.json({ error: { code: 'ACCESS_DENIED' } }, { status: 403 }))
  await expect(pollResults(poll)).rejects.toMatchObject({ kind: 'http', status: 403, code: 'ACCESS_DENIED' })
})
