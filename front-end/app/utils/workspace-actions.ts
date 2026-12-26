import { decodeActionGroups } from './action-items'
import type { ActionGroup } from './action-items'
import { isRecord } from './api'
import { pageInstant, pageTimeKey } from './protected-page'

interface TaskItem { projectId: string, taskId: string, title: string, deadline: string | null }
interface TaskSummary { total: number, dueSoon: number, overdue: number, nearest: TaskItem[], overdueItems: TaskItem[] }
export interface WorkspaceActions {
  groups: ActionGroup[]
  taskStatus: 'DATA' | 'EMPTY' | 'RESTRICTED' | 'UNAVAILABLE'
  tasks: TaskSummary | null
  expiresOn: number | null
}

const uuid = (value: unknown): value is string => typeof value === 'string' && /^[\da-f]{8}-(?:[\da-f]{4}-){3}[\da-f]{12}$/i.test(value)
const count = (value: unknown): value is number => typeof value === 'number' && Number.isSafeInteger(value) && value >= 0
function invalid(): never { throw new Error('Invalid workspace action preview') }
function rows(value: unknown, requireDeadline: boolean): TaskItem[] {
  if (!Array.isArray(value) || value.length > 3) return invalid()
  return value.map((item) => {
    if (!isRecord(item) || !uuid(item.projectId) || !uuid(item.taskId) || typeof item.title !== 'string') return invalid()
    const deadline = item.deadline
    if (!pageInstant(deadline) && (deadline !== null || requireDeadline)) return invalid()
    return { projectId: item.projectId, taskId: item.taskId, title: item.title, deadline }
  })
}
export function taskLocation(item: TaskItem) {
  return { path: `/projects/${item.projectId}`, query: { tab: 'tasks', task: item.taskId } }
}
export function decodeWorkspaceActions(value: unknown, principal: string): WorkspaceActions {
  if (!isRecord(value)) return invalid()
  const { taskStatus, validUntil, checkedAt } = value
  if (taskStatus !== 'DATA' && taskStatus !== 'EMPTY' && taskStatus !== 'RESTRICTED' && taskStatus !== 'UNAVAILABLE') return invalid()
  if (!pageInstant(checkedAt) || (validUntil !== null && (!pageInstant(validUntil) || pageTimeKey(validUntil) <= pageTimeKey(checkedAt)))) return invalid()
  const expiresOn = validUntil === null ? null : Date.now() + Math.max(1, Date.parse(validUntil) - Date.parse(checkedAt))
  const groups = decodeActionGroups(value.business, principal)
  if (taskStatus === 'RESTRICTED' || taskStatus === 'UNAVAILABLE') {
    if (value.tasks !== null) return invalid()
    return { groups, taskStatus, tasks: null, expiresOn }
  }
  if (!isRecord(value.tasks)) return invalid()
  const { total, dueSoon, overdue } = value.tasks
  if (!count(total) || !count(dueSoon) || !count(overdue) || dueSoon + overdue > total || (taskStatus === 'EMPTY') !== (total === 0)) return invalid()
  const nearest = rows(value.tasks.nearest, false), overdueItems = rows(value.tasks.overdueItems, true)
  if (overdueItems.length !== Math.min(3, overdue) || nearest.length !== Math.min(3, total - overdue)) return invalid()
  const distinct = new Set([...nearest, ...overdueItems].map(item => `${item.projectId}:${item.taskId}`))
  if (distinct.size !== nearest.length + overdueItems.length) return invalid()
  return { groups, taskStatus, expiresOn, tasks: { total, dueSoon, overdue, nearest, overdueItems } }
}
