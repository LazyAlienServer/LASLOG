import { afterEach, expect, it, vi } from 'vitest'
import { actionTypes } from '../../app/utils/action-items'
import { decodeWorkspaceActions, taskLocation } from '../../app/utils/workspace-actions'

const principal = 'a3254809-8807-48df-b3be-8b849d233bc1'
const projectId = 'b3254809-8807-48df-b3be-8b849d233bc2'
const taskId = 'c3254809-8807-48df-b3be-8b849d233bc3'
const business = { principalId: principal, groups: Object.keys(actionTypes).map(kind => ({ kind, status: 'EMPTY', items: [], nextCursor: null })) }
const item = { projectId, taskId, title: 'Undated task', projectName: 'Project', state: 'TODO', deadline: null, bucket: 'OTHER', hasUnfinishedPrerequisite: false }
const wire = {
  business, taskStatus: 'DATA', checkedAt: '2026-11-01T01:00:00Z', validUntil: '2026-11-01T01:00:15Z',
  tasks: { total: 1, dueSoon: 0, overdue: 0, items: [{ ...item, description: 'must not reach preview consumers' }] },
}

afterEach(() => vi.useRealTimers())

it('keeps undated work reachable with no false due count, using server time for expiry', () => {
  vi.useFakeTimers()
  vi.setSystemTime(new Date('2020-01-01T00:00:00Z'))
  const decoded = decodeWorkspaceActions(wire, principal)
  expect(decoded.tasks).toEqual({ total: 1, dueSoon: 0, overdue: 0, items: [item] })
  expect(decoded.expiresOn).toBe(Date.now() + 15_000)
  expect(taskLocation(decoded.tasks!.items[0]!)).toEqual({ path: `/projects/${projectId}`, query: { tab: 'tasks', task: taskId } })
})

it('rejects another principal, contradictory counts, and row disclosure under a denied status', () => {
  expect(() => decodeWorkspaceActions(wire, projectId)).toThrow()
  expect(() => decodeWorkspaceActions({ ...wire, taskStatus: 'RESTRICTED' }, principal)).toThrow()
  expect(() => decodeWorkspaceActions({ ...wire, tasks: { ...wire.tasks, dueSoon: 2 } }, principal)).toThrow()
  expect(() => decodeWorkspaceActions({ ...wire, tasks: { ...wire.tasks, overdue: 1 } }, principal)).toThrow()
  expect(() => decodeWorkspaceActions({ ...wire, tasks: { ...wire.tasks, items: [{ ...item, state: 'COMPLETED' }] } }, principal)).toThrow()
  const today = { ...item, taskId: principal, bucket: 'TODAY', deadline: '2026-11-01T03:00:00Z' }
  expect(() => decodeWorkspaceActions({ ...wire, tasks: { ...wire.tasks, total: 2, items: [item, today] } }, principal)).toThrow()
  expect(() => decodeWorkspaceActions({ ...wire, validUntil: wire.checkedAt }, principal)).toThrow()
})
