import { decodeActionGroups } from './action-items'
import type { ActionGroup } from './action-items'
import { isRecord } from './api'
import { pageInstant, pageTimeKey } from './protected-page'

const buckets = ['OVERDUE', 'TODAY', 'UPCOMING', 'UNDATED_IN_PROGRESS', 'OTHER'] as const
type TaskBucket = typeof buckets[number]
interface TaskItem {
  projectId: string
  taskId: string
  title: string
  projectName: string
  state: 'TODO' | 'IN_PROGRESS' | 'BLOCKED'
  deadline: string | null
  bucket: TaskBucket
  hasUnfinishedPrerequisite: boolean
}
interface TaskSummary { total: number, dueSoon: number, overdue: number, items: TaskItem[] }
export interface WorkspaceActions {
  groups: ActionGroup[]
  taskStatus: 'DATA' | 'EMPTY' | 'RESTRICTED' | 'UNAVAILABLE'
  tasks: TaskSummary | null
  expiresOn: number | null
}

const uuid = (value: unknown): value is string => typeof value === 'string' && /^[\da-f]{8}-(?:[\da-f]{4}-){3}[\da-f]{12}$/i.test(value)
const count = (value: unknown): value is number => typeof value === 'number' && Number.isSafeInteger(value) && value >= 0
function invalid(): never { throw new Error('Invalid workspace action preview') }
function rows(value: unknown): TaskItem[] {
  if (!Array.isArray(value) || value.length > 5) return invalid()
  let previous = -1
  return value.map((item) => {
    if (!isRecord(item) || !uuid(item.projectId) || !uuid(item.taskId) || typeof item.title !== 'string'
      || typeof item.projectName !== 'string' || !item.projectName || typeof item.hasUnfinishedPrerequisite !== 'boolean') return invalid()
    const { deadline, state } = item
    if (deadline !== null && !pageInstant(deadline)) return invalid()
    if (state !== 'TODO' && state !== 'IN_PROGRESS' && state !== 'BLOCKED') return invalid()
    const group = buckets.findIndex(bucket => bucket === item.bucket)
    if (group < 0 || group < previous || (group < 3) !== (deadline !== null)
      || (deadline === null && (group === 3) !== (state === 'IN_PROGRESS'))) return invalid()
    previous = group
    return {
      projectId: item.projectId, taskId: item.taskId, title: item.title, projectName: item.projectName,
      state, deadline, bucket: buckets[group]!, hasUnfinishedPrerequisite: item.hasUnfinishedPrerequisite,
    }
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
  const items = rows(value.tasks.items)
  const distinct = new Set(items.map(item => `${item.projectId}:${item.taskId}`))
  if (distinct.size !== Math.min(5, total) || distinct.size !== items.length
    || items.filter(item => item.bucket === 'OVERDUE').length !== Math.min(5, overdue)) return invalid()
  return { groups, taskStatus, expiresOn, tasks: { total, dueSoon, overdue, items } }
}
