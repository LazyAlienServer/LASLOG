import { ApiFailure, decodeEnvelope, isRecord, requestJson } from './api'
import type { CsrfProof } from './api'
import { pageInstant, protectedCursor } from './protected-page'
import { projectStatuses, projectTypes } from './project-state'
import { normalizeServerText } from './servers'
import { numberedPage } from './numbered-page'
import { decodeReferenceBody } from './resource-references'
import type { ProjectBusinessStatus, ProjectType } from './project-state'

export const taskStates = { TODO: '待办', IN_PROGRESS: '进行中', BLOCKED: '受阻', COMPLETED: '已完成' } as const
export const taskPriorities = { HIGH: '高', NORMAL: '普通', LOW: '低' } as const
export const taskSorts = { PRIORITY: '优先级', DEADLINE: '截止时间', CREATED: '最新创建', UPDATED: '最近更新' } as const
export const taskDue = { ANY: '不限', HAS_DEADLINE: '有截止时间', NO_DEADLINE: '无截止时间', OVERDUE: '已逾期' } as const
export const taskRelations = { ASSIGNED: '我负责的', CREATED: '我创建的', COMPLETED_BY_ME: '我完成的' } as const
export type TaskState = keyof typeof taskStates
export type TaskPriority = keyof typeof taskPriorities
export interface TaskListFilters {
  page: number
  limit: number
  q: string
  sort: keyof typeof taskSorts
  state: TaskState | ''
  priority: TaskPriority | ''
  due: keyof typeof taskDue
}
export interface ProjectTaskFilters extends TaskListFilters {
  completion?: 'OUTSTANDING'
  assignment?: 'UNASSIGNED'
  grouping?: 'UNGROUPED'
}
export interface OwnTaskFilters extends TaskListFilters {
  relation: keyof typeof taskRelations
  businessStatus: keyof typeof projectStatuses | 'ALL' | ''
  includeArchived: boolean
  projectId?: string
}

const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
export function workReference(value: unknown) {
  return typeof value === 'string' && uuid.test(value) ? value.toLowerCase() : null
}
function invalid(): never { throw new Error('Invalid project work data') }
function id(value: unknown) { return workReference(value) ?? invalid() }
function object(value: unknown) { return isRecord(value) ? value : invalid() }
function enumValue<T extends string>(value: unknown, options: Record<T, unknown>): T {
  return typeof value === 'string' && Object.hasOwn(options, value) ? value as T : invalid()
}
function bool(value: unknown) { return typeof value === 'boolean' ? value : invalid() }
function integer(value: unknown, min: number, max = Number.MAX_SAFE_INTEGER) {
  return typeof value === 'number' && Number.isSafeInteger(value) && value >= min && value <= max ? value : invalid()
}
function nullable<T>(value: unknown, decode: (value: unknown) => T) { return value === null ? null : decode(value) }
function array<T>(value: unknown, limit: number, decode: (value: unknown, index: number) => T): T[] {
  return Array.isArray(value) && value.length <= limit ? value.map(decode) : invalid()
}
function string(value: unknown, max: number, min = 1) {
  if (typeof value !== 'string' || value.length > 2 * max || [...value].length > max || value.length < min) return invalid()
  return value
}
function instant(value: unknown) { return pageInstant(value) ? value : invalid() }
function revision(value: unknown) {
  return typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n ? value : invalid()
}
function scope(value: unknown, projectId: string) {
  const row = object(value)
  if (row.projectId !== projectId) invalid()
  return row
}
const projectPath = (projectId: string) => `/api/v1/projects/${id(projectId)}`
const taskPath = (projectId: string, taskId: string) => `${projectPath(projectId)}/tasks/${id(taskId)}`

interface WorkCounts { total: number, completed: number, percent: number | null }
export interface WorkStage { stageId: string, title: string, description: string | null, position: number, primary: boolean, completedAt: string | null, tasks: WorkCounts, referenceContent?: true }
export interface WorkProgress {
  projectId: string
  tag: string
  projectType: ProjectType
  mode: 'AUTOMATIC' | 'MANUAL'
  primaryStageId: string | null
  stages: WorkStage[]
  manualPercent: number | null
  engineeringTasks: WorkCounts | null
  overallPercent: number | null
  lastActivity: string | null
}
function counts(value: unknown): WorkCounts {
  const row = object(value)
  const total = integer(row.total, 0)
  const completed = integer(row.completed, 0, total)
  const percent = nullable(row.percent, value => integer(value, 0, 100))
  if (percent !== (total ? Math.round(100 * completed / total) : null)) invalid()
  return { total, completed, percent }
}
export interface PrimaryProgress {
  lastActivity: string | null
  primary: { stageId: string; title: string; completedAt: string | null; tasks: WorkCounts } | null
  engineeringTasks: WorkCounts | null
  overallPercent: number | null
}
export function decodePrimaryProgress(value: unknown, project: string, type: ProjectType): PrimaryProgress {
  const row = scope(value, project)
  if (row.projectType !== type) invalid()
  const primary = nullable(row.primary, (raw) => {
    const stage = object(raw)
    return { stageId: id(stage.stageId), title: string(stage.title, 120), completedAt: nullable(stage.completedAt, instant), tasks: counts(stage.tasks) }
  })
  const engineeringTasks = nullable(row.engineeringTasks, counts)
  const overallPercent = nullable(row.overallPercent, value => integer(value, 0, 100))
  if (type === 'ENGINEERING' ? !engineeringTasks : engineeringTasks !== null || overallPercent !== null) invalid()
  return { primary, engineeringTasks, overallPercent, lastActivity: nullable(row.lastActivity, instant) }
}
function stage(value: unknown, index: number): WorkStage {
  const row = object(value)
  if (row.position !== index) invalid()
  const tracking = referenceFlag(row.referenceContent, row.description)
  return {
    stageId: id(row.stageId), title: string(row.title, 120), description: tracking ? null : nullable(row.description, value => string(value, 16000)),
    ...(tracking && { referenceContent: true }),
    position: index, primary: bool(row.primary), completedAt: nullable(row.completedAt, instant), tasks: counts(row.tasks),
  }
}
export function fetchWorkProgress(projectId: string, signal?: AbortSignal) {
  const project = id(projectId)
  return requestJson(`${projectPath(project)}/progress`, decodeEnvelope((value, response): WorkProgress => {
    const row = scope(value, project)
    const tag = response?.headers.get('ETag')
    if (tag !== `"progress-${project}-${revision(row.revision)}"`) invalid()
    const projectType = enumValue(row.projectType, projectTypes)
    const mode = enumValue(row.mode, { AUTOMATIC: true, MANUAL: true })
    const stages = array(row.stages, 100, stage)
    const primaryStageId = nullable(row.primaryStageId, id)
    const primaries = stages.filter(stage => stage.primary)
    if (new Set(stages.map(stage => stage.stageId)).size !== stages.length || primaries.length > 1
      || (primaries[0]?.stageId ?? null) !== primaryStageId || (projectType === 'ENGINEERING' && stages.length && !primaryStageId)) invalid()
    const overallPercent = nullable(row.overallPercent, value => integer(value, 0, 100))
    const manualPercent = nullable(row.manualPercent, value => integer(value, 0, 100))
    const engineeringTasks = nullable(row.engineeringTasks, counts)
    if (projectType === 'LONG_TERM' ? (engineeringTasks !== null || overallPercent !== null || mode !== 'AUTOMATIC' || manualPercent !== null)
      : (!engineeringTasks || (mode === 'MANUAL' && manualPercent === null)
        || overallPercent !== (mode === 'MANUAL' ? manualPercent : engineeringTasks.percent))) invalid()
    return { projectId: project, tag, projectType, mode, primaryStageId, stages, manualPercent, engineeringTasks, overallPercent, lastActivity: nullable(row.lastActivity, instant) }
  }), { signal })
}

interface BasicTask {
  projectId: string
  taskId: string
  stageId: string | null
  title: string
  deadline: string | null
  priority: TaskPriority
  state: TaskState
  createdAt: string
  updatedAt: string
}
interface Participant { principalId: string | null, current: boolean }
interface ChecklistItem { itemId: string, label: string, position: number, checked: boolean }
interface TaskSummary extends BasicTask { businessStatus: ProjectBusinessStatus, lifecycle: 'ACTIVE' | 'ARCHIVED' }
interface TaskExecution { canChangeState: boolean, canComplete: boolean, canReopen: boolean }
export interface ProjectWorkRow extends TaskSummary { actions: TaskExecution }
export interface OwnWorkRow extends TaskSummary { projectName: string, stageTitle: string | null }
export interface ProjectTaskPage<T> { items: T[], total: number }
export interface WorkTask extends BasicTask {
  tag: string
  creatorId: string | null
  description: string | null
  participantCap: number | null
  completedAt: string | null
  completedBy: string | null
  completionNote: string | null
  descriptionReferences?: true
  completionReferences?: true
  participants: Participant[]
  checklist: ChecklistItem[]
  dependencies: string[]
}
function basicTask(row: Record<string, unknown>): BasicTask {
  return {
    projectId: id(row.projectId), taskId: id(row.taskId), stageId: nullable(row.stageId, id), title: string(row.title, 120),
    deadline: nullable(row.deadline, instant), priority: enumValue(row.priority, taskPriorities), state: enumValue(row.state, taskStates),
    createdAt: instant(row.createdAt), updatedAt: instant(row.updatedAt),
  }
}
function summary(value: unknown): TaskSummary {
  const row = object(value)
  return { ...basicTask(row), businessStatus: enumValue(row.businessStatus, projectStatuses), lifecycle: enumValue(row.lifecycle, { ACTIVE: true, ARCHIVED: true }) }
}
function participant(value: unknown): Participant {
  const row = object(value)
  return { principalId: nullable(row.principalId, id), current: bool(row.current) }
}
function checklistItem(value: unknown, index: number): ChecklistItem {
  const row = object(value)
  if (row.position !== index) invalid()
  return { itemId: id(row.itemId), label: string(row.label, 250), position: index, checked: bool(row.checked) }
}
export function fetchWorkTask(projectId: string, taskId: string, signal?: AbortSignal) {
  const project = id(projectId)
  const task = id(taskId)
  return requestJson(taskPath(project, task), decodeEnvelope((value, response): WorkTask => {
    const row = scope(value, project)
    const tag = response?.headers.get('ETag') ?? ''
    const prefix = `"task-${task}-${revision(row.revision)}-`
    if (row.taskId !== task || !tag.startsWith(prefix) || !/^[0-9a-f]{64}"$/.test(tag.slice(prefix.length))) invalid()
    const basic = basicTask(row)
    const completedAt = nullable(row.completedAt, instant)
    const completedBy = nullable(row.completedBy, id)
    const descriptionReferences = referenceFlag(row.descriptionReferences, row.description)
    const completionReferences = referenceFlag(row.completionReferences, row.completionNote)
    const completionNote = completionReferences ? null : nullable(row.completionNote, value => string(value, 16000))
    if (completionReferences && basic.state !== 'COMPLETED') invalid()
    if (basic.state === 'COMPLETED' ? !completedAt : (completedAt !== null || completedBy !== null || completionNote !== null)) invalid()
    return {
      ...basic, tag, completedAt, completedBy, completionNote, creatorId: nullable(row.creatorId, id),
      description: descriptionReferences ? null : nullable(row.description, value => string(value, 16000)),
      ...(descriptionReferences && { descriptionReferences: true }), ...(completionReferences && { completionReferences: true }),
      participantCap: nullable(row.participantCap, value => integer(value, 1, 100)),
      participants: array(row.participants, Number.MAX_SAFE_INTEGER, participant), checklist: array(row.checklist, 100, checklistItem), dependencies: array(row.dependencies, 100, id),
    }
  }), { signal })
}
function referenceFlag(flag: unknown, body: unknown): boolean {
  if (flag !== undefined && (flag !== true || body !== '')) invalid()
  return flag === true
}

export function fetchProjectTaskBody(task: WorkTask, field: 'description' | 'completion', author: boolean, signal?: AbortSignal) {
  const version = task.tag.slice(`"task-${id(task.taskId)}-`.length).split('-', 1)[0]!
  const query = new URLSearchParams({ field, view: author ? 'author' : 'reader' })
  return requestJson(`${taskPath(id(task.projectId), task.taskId)}/content?${query}`,
    decodeEnvelope((value, response) => decodeReferenceBody(value, response, { version, author })), { signal })
}

export function fetchProjectStageBody(progress: WorkProgress, stageId: string, author: boolean, signal?: AbortSignal) {
  const project = id(progress.projectId)
  const version = progress.tag.slice(`"progress-${project}-`.length, -1)
  return requestJson(`${projectPath(project)}/progress/stages/${id(stageId)}/content?view=${author ? 'author' : 'reader'}`,
    decodeEnvelope((value, response) => decodeReferenceBody(value, response, { version, author })), { signal })
}

function listParams(filters: TaskListFilters) {
  const query = new URLSearchParams({ page: String(integer(filters.page, 1, 2147483647)), limit: String(integer(filters.limit, 1, 100)) })
  const q = normalizeServerText(filters.q, 120, false, false)
  if (q) query.set('q', q)
  if (filters.sort !== 'PRIORITY') query.set('sort', enumValue(filters.sort, taskSorts))
  if (filters.state) query.set('state', enumValue(filters.state, taskStates))
  if (filters.priority) query.set('priority', enumValue(filters.priority, taskPriorities))
  if (filters.due !== 'ANY') query.set('due', enumValue(filters.due, taskDue))
  return query
}
function execution(value: unknown): TaskExecution {
  const row = object(value)
  return { canChangeState: bool(row.canChangeState), canComplete: bool(row.canComplete), canReopen: bool(row.canReopen) }
}
export function fetchProjectWorkList(projectId: string, filters: ProjectTaskFilters, stageId: string | null, signal?: AbortSignal, participant?: { assignee?: string, completedBy?: string }) {
  const project = id(projectId)
  const params = listParams(filters)
  if (stageId) params.set('stageId', id(stageId))
  if (filters.completion !== undefined) params.set('completion', enumValue(filters.completion, { OUTSTANDING: true }))
  if (filters.assignment !== undefined) params.set('assignment', enumValue(filters.assignment, { UNASSIGNED: true }))
  if (filters.grouping !== undefined) params.set('grouping', enumValue(filters.grouping, { UNGROUPED: true }))
  if (participant?.assignee) params.set('assignee', id(participant.assignee))
  if (participant?.completedBy) params.set('completedBy', id(participant.completedBy))
  return requestJson(`${projectPath(project)}/tasks?${params}`, decodeEnvelope(value => numberedPage(value, filters.page, filters.limit, (value): ProjectWorkRow => {
    const row = scope(value, project)
    const entry = summary(row)
    if ((stageId && entry.stageId !== stageId) || (filters.grouping === 'UNGROUPED' && entry.stageId !== null)
      || (filters.completion === 'OUTSTANDING' && entry.state === 'COMPLETED')) invalid()
    return { ...entry, actions: execution(row.actions) }
  })), { signal })
}
export function fetchOwnWorkList(filters: OwnTaskFilters, signal?: AbortSignal) {
  const params = listParams(filters)
  if (filters.relation !== 'ASSIGNED') params.set('relation', enumValue(filters.relation, taskRelations))
  if (filters.businessStatus) params.set('businessStatus', filters.businessStatus === 'ALL' ? 'ALL' : enumValue(filters.businessStatus, projectStatuses))
  if (filters.includeArchived) params.set('includeArchived', 'true')
  if (filters.projectId) params.set('projectId', id(filters.projectId))
  return requestJson(`/api/v1/me/tasks?${params}`, decodeEnvelope(value => numberedPage(value, filters.page, filters.limit, (value): OwnWorkRow => {
    const row = filters.projectId ? scope(value, id(filters.projectId)) : object(value)
    return { ...summary(row), projectName: string(row.projectName, 64), stageTitle: nullable(row.stageTitle, value => string(value, 120)) }
  })), { signal })
}

export function fetchProgressAuthority(projectId: string, signal?: AbortSignal) {
  const project = id(projectId)
  return requestJson(`${projectPath(project)}/progress/authority`, decodeEnvelope((value) => {
    const row = scope(value, project)
    return { canReadTasks: bool(row.canReadTasks), canManageStages: bool(row.canManageStages), canChangeMode: bool(row.canChangeMode), canCreateTask: bool(row.canCreateTask) }
  }), { signal })
}
interface TaskPerson { principalId: string | null, handle: string | null, displayName: string | null, hasAvatar: boolean }
export interface TaskAuthority extends TaskExecution {
  isCreator: boolean
  isAssigned: boolean
  canEdit: boolean
  canDelete: boolean
  canClaim: boolean
  canExit: boolean
  canManageAssignments: boolean
  canEditChecklist: boolean
  canToggleChecklist: boolean
  canManageDependencies: boolean
  participants: (TaskPerson & { current: boolean })[]
}
function person(value: unknown): TaskPerson {
  const row = object(value)
  return {
    principalId: nullable(row.principalId, id), handle: nullable(row.handle, value => string(value, 32)),
    displayName: nullable(row.displayName, value => string(value, 64)), hasAvatar: bool(row.hasAvatar),
  }
}
export function fetchTaskAuthority(projectId: string, taskId: string, signal?: AbortSignal) {
  const project = id(projectId)
  const task = id(taskId)
  return requestJson(`${taskPath(project, task)}/authority`, decodeEnvelope((value): TaskAuthority => {
    const row = scope(value, project)
    if (row.taskId !== task) invalid()
    return {
      ...execution(row), isCreator: bool(row.isCreator), isAssigned: bool(row.isAssigned),
      canEdit: bool(row.canEdit), canDelete: bool(row.canDelete), canClaim: bool(row.canClaim), canExit: bool(row.canExit),
      canManageAssignments: bool(row.canManageAssignments), canEditChecklist: bool(row.canEditChecklist),
      canToggleChecklist: bool(row.canToggleChecklist), canManageDependencies: bool(row.canManageDependencies),
      participants: array(row.participants, Number.MAX_SAFE_INTEGER, value => ({ ...person(value), current: bool(object(value).current) })),
    }
  }), { signal })
}
export function fetchTaskEdges(projectId: string, taskId: string, direction: 'PREREQUISITES' | 'NEXT', page: number, signal?: AbortSignal) {
  if (direction !== 'PREREQUISITES' && direction !== 'NEXT') invalid()
  return requestJson(`${taskPath(projectId, taskId)}/authority/dependencies?direction=${direction}&page=${integer(page, 1, 2147483647)}&limit=20`, decodeEnvelope(value => numberedPage(value, page, 20, (value) => {
    const row = object(value)
    return { taskId: id(row.taskId), title: string(row.title, 120), state: enumValue(row.state, taskStates) }
  })), { signal })
}
export function fetchTaskCandidates(projectId: string, taskId: string, search: string, cursor: string | null, signal?: AbortSignal) {
  const params = new URLSearchParams({ limit: '20' })
  const q = normalizeServerText(search, 64, false, false)
  if (q) params.set('q', q)
  const checked = protectedCursor(cursor)
  if (checked !== null) params.set('cursor', checked)
  return requestJson(`${taskPath(projectId, taskId)}/assignment-candidates?${params}`, decodeEnvelope((value) => {
    const row = object(value)
    const nextCursor = protectedCursor(row.nextCursor)
    return { nextCursor, items: array(row.items, 20, value => ({ ...person(value), principalId: id(object(value).principalId) })) }
  }), { signal })
}

export interface WorkTaskInput {
  title: string
  description: string | null
  priority: TaskPriority
  stageId: string | null
  deadline: string | null
  participantCap: number | null
}
export const workTitle = (value: string) => normalizeServerText(value, 120, true, false)!
export const workMarkdown = (value: string | null) => normalizeServerText(value, 16000, false, true)
export const workChecklistLabel = (value: string) => normalizeServerText(value, 250, true, false)!
function taskInput(input: WorkTaskInput) {
  return { title: workTitle(input.title), description: workMarkdown(input.description), priority: enumValue(input.priority, taskPriorities), stageId: nullable(input.stageId, id), deadline: nullable(input.deadline, instant), participantCap: nullable(input.participantCap, value => integer(value, 1, 100)) }
}
export type WorkAction =
  | { kind: 'mode', manual: boolean, percent: number | null }
  | { kind: 'stageCreate', title: string, description: string | null }
  | { kind: 'stageEdit', stageId: string, title: string, description: string | null }
  | { kind: 'stageMove', stageId: string, position: number }
  | { kind: 'stagePrimary', stageId: string, primary: boolean }
  | { kind: 'stageMark' | 'stageReopen' | 'stageDelete', stageId: string }
  | { kind: 'taskCreate', input: WorkTaskInput }
  | { kind: 'taskEdit', taskId: string, input: WorkTaskInput }
  | { kind: 'taskDelete' | 'taskReopen' | 'claim' | 'exit', taskId: string }
  | { kind: 'taskState', taskId: string, state: Exclude<TaskState, 'COMPLETED'> }
  | { kind: 'taskComplete', taskId: string, note: string | null }
  | { kind: 'assign' | 'unassign', taskId: string, principalId: string }
  | { kind: 'checkCreate', taskId: string, label: string }
  | { kind: 'checkEdit', taskId: string, itemId: string, label: string }
  | { kind: 'checkMove', taskId: string, itemId: string, position: number }
  | { kind: 'checkToggle', taskId: string, itemId: string, checked: boolean }
  | { kind: 'checkDelete', taskId: string, itemId: string }
  | { kind: 'addEdge' | 'removeEdge', taskId: string, prerequisite: string }

function commandParts(projectId: string, action: WorkAction) {
  const project = projectPath(projectId)
  const stage = 'stageId' in action ? `${project}/progress/stages/${id(action.stageId)}` : ''
  const task = 'taskId' in action ? taskPath(projectId, action.taskId) : ''
  const item = 'itemId' in action ? `${task}/checklist/${id(action.itemId)}` : ''
  const stageText = (input: { title: string, description: string | null }) => ({ title: workTitle(input.title), description: workMarkdown(input.description) })
  switch (action.kind) {
    case 'mode': return [`${project}/progress/mode`, 'PROJECT_PROGRESS_MODE_CHANGED', { manual: bool(action.manual), percent: action.manual ? nullable(action.percent, value => integer(value, 0, 100)) : null }, projectId] as const
    case 'stageCreate': return [`${project}/progress/stages`, 'PROJECT_PROGRESS_STAGE_CREATED', stageText(action), null] as const
    case 'stageEdit': return [`${stage}/edit`, 'PROJECT_PROGRESS_STAGE_EDITED', stageText(action), action.stageId] as const
    case 'stageMove': return [`${stage}/move`, 'PROJECT_PROGRESS_STAGE_MOVED', { position: integer(action.position, 0, 99) }, action.stageId] as const
    case 'stagePrimary': return [`${stage}/primary`, 'PROJECT_PROGRESS_STAGE_PRIMARY_CHANGED', { primary: bool(action.primary) }, action.stageId] as const
    case 'stageMark': return [`${stage}/mark`, 'PROJECT_PROGRESS_STAGE_MARKED', {}, action.stageId] as const
    case 'stageReopen': return [`${stage}/reopen`, 'PROJECT_PROGRESS_STAGE_REOPENED', {}, action.stageId] as const
    case 'stageDelete': return [`${stage}/delete`, 'PROJECT_PROGRESS_STAGE_DELETED', {}, action.stageId] as const
    case 'taskCreate': return [`${project}/tasks`, 'PROJECT_TASK_CREATED', taskInput(action.input), null] as const
    case 'taskEdit': return [`${task}/edit`, 'PROJECT_TASK_EDITED', taskInput(action.input), action.taskId] as const
    case 'taskDelete': return [`${task}/delete`, 'PROJECT_TASK_DELETED', {}, action.taskId] as const
    case 'taskState': return [`${task}/state`, 'PROJECT_TASK_STATE_CHANGED', { state: enumValue(action.state, { TODO: true, IN_PROGRESS: true, BLOCKED: true }) }, action.taskId] as const
    case 'taskComplete': return [`${task}/complete`, 'PROJECT_TASK_COMPLETED', { note: workMarkdown(action.note) }, action.taskId] as const
    case 'taskReopen': return [`${task}/reopen`, 'PROJECT_TASK_REOPENED', {}, action.taskId] as const
    case 'claim': return [`${task}/claim`, 'PROJECT_TASK_CLAIMED', {}, action.taskId] as const
    case 'exit': return [`${task}/exit`, 'PROJECT_TASK_EXITED', {}, action.taskId] as const
    case 'assign': return [`${task}/assignments/${id(action.principalId)}/assign`, 'PROJECT_TASK_ASSIGNED', {}, action.taskId] as const
    case 'unassign': return [`${task}/assignments/${id(action.principalId)}/remove`, 'PROJECT_TASK_UNASSIGNED', {}, action.taskId] as const
    case 'checkCreate': return [`${task}/checklist`, 'PROJECT_TASK_CHECKLIST_CREATED', { label: workChecklistLabel(action.label) }, action.taskId] as const
    case 'checkEdit': return [`${item}/edit`, 'PROJECT_TASK_CHECKLIST_EDITED', { label: workChecklistLabel(action.label) }, action.taskId] as const
    case 'checkMove': return [`${item}/move`, 'PROJECT_TASK_CHECKLIST_MOVED', { position: integer(action.position, 0, 99) }, action.taskId] as const
    case 'checkToggle': return [`${item}/toggle`, 'PROJECT_TASK_CHECKLIST_TOGGLED', { checked: bool(action.checked) }, action.taskId] as const
    case 'checkDelete': return [`${item}/delete`, 'PROJECT_TASK_CHECKLIST_DELETED', {}, action.taskId] as const
    case 'addEdge': return [`${task}/dependencies/${id(action.prerequisite)}/add`, 'PROJECT_TASK_DEPENDENCY_ADDED', {}, action.taskId] as const
    case 'removeEdge': return [`${task}/dependencies/${id(action.prerequisite)}/delete`, 'PROJECT_TASK_DEPENDENCY_REMOVED', {}, action.taskId] as const
  }
}
export interface WorkCommand {
  project: string
  path: string
  expected: string
  body: object
  target: string | null
  tag: string
  key: string
}
export interface ProjectTaskReceipt {
  targetId: string
  operationId: string
  acceptedAt: string
  repeated: boolean
  notificationStatus: 'INTENT_RECORDED' | 'NOT_REQUIRED'
}
export function prepareWorkCommand(projectId: string, tag: string, action: WorkAction): WorkCommand {
  const project = id(projectId)
  const [path, expected, body, target] = commandParts(project, action)
  return { project, path, expected, body: { ...body, confirmed: true }, target: target === null ? null : id(target), tag, key: crypto.randomUUID() }
}
function receipt(command: WorkCommand) {
  return decodeEnvelope((value): ProjectTaskReceipt => {
    const row = scope(value, command.project)
    const targetId = id(row.targetId)
    if (row.action !== command.expected || row.outcome !== 'SUCCEEDED' || (command.target !== null && targetId !== command.target)) invalid()
    return { targetId, operationId: id(row.operationId), acceptedAt: instant(row.acceptedAt), repeated: bool(row.repeated), notificationStatus: enumValue(row.notificationStatus, { INTENT_RECORDED: true, NOT_REQUIRED: true }) }
  })
}
export function submitWorkCommand(command: WorkCommand, csrf: CsrfProof) {
  return requestJson(command.path, receipt(command), { method: 'POST', csrf, headers: { 'If-Match': command.tag, 'Idempotency-Key': command.key }, body: command.body })
}
export function lookupWorkCommand(command: WorkCommand) {
  return requestJson('/api/v1/me/project-operations/by-key', receipt(command), { headers: { 'Idempotency-Key': command.key } })
}
export function workReadError(cause: unknown) {
  return cause instanceof ApiFailure && [401, 403, 404].includes(cause.status ?? 0)
    ? '未找到可访问的内容。项目可能尚未分类，或你不具备当前查看权限。' : '暂时无法读取，请重试。'
}
export function workCommandError(cause: ApiFailure | null) {
  if (!cause) return '提交结果未确认。请先用原操作检查回执；不会自动再次提交。'
  if (cause.status === 412 || cause.status === 428) return '内容已更新。已重新读取，请检查最新内容后再决定是否提交。'
  if (cause.status === 409) return '当前状态不允许这项操作。请检查任务状态、人数上限或关联项目后重试。'
  if ([401, 403, 404].includes(cause.status ?? 0)) return '当前操作不可用。登录、项目范围或权限可能已变化。'
  if (cause.status === 400) return '未接受这些内容。请检查必填项、长度和格式。'
  return '未接受本次操作，请重新检查后再试。'
}
