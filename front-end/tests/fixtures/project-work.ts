import { expect } from '@playwright/test'
import type { Page } from '@playwright/test'
import { browserLoginFixture, captureCommand } from './browser-login'
import type { CapturedCommand } from './browser-login'
import { principalId } from './servers'
import type { TaskState, TaskPriority } from '../../app/utils/project-work'

const ref = (n: number) => `019a0000-0000-7000-8000-${n.toString(16).padStart(12, '0')}`
export const projectId = ref(201)
export const taskId = ref(205)
export const secondTaskId = ref(206)
export const taskProjectRoute = `/projects/${projectId}`
export const taskApi = `/api/v1${taskProjectRoute}`
export const stages = ['方案比选', '现场复测', '结构设计', '施工组织', '规划审批', '材料验收', '桥面铺设', '交付复核'].map((title, index) => ({ stageId: ref(300 + index), title }))
export const workStage = stages[6]!
export const workTaskTitle = '核对桥面照明布线'
export const otherTaskTitle = '审阅人行通行方案'
const itemId = ref(220)
const otherPerson = ref(221)
const now = '2026-12-24T06:00:00Z'
const deadline = '2026-12-28T03:03:03.123456Z'
export const workTag = (id = taskId, revision = 0) => `"task-${id}-${revision}-${'a'.repeat(64)}"`
const progressTag = (revision: number) => `"progress-${projectId}-${revision}"`
const description = '## 夜间施工\n\n**照明验收**与隔离设施。'
interface FixtureTask {
  projectId: string; taskId: string; stageId: string | null; creatorId: string; title: string; description: string | null; priority: TaskPriority; state: TaskState;
  deadline: string | null; participantCap: number | null; completedAt: string | null; completedBy: string | null; completionNote: string | null;
  createdAt: string; updatedAt: string; revision: number; participants: { principalId: string, current: boolean }[];
  checklist: { itemId: string, label: string, position: number, checked: boolean }[]; dependencies: string[];
}
const readRow = (task: FixtureTask) => ({ projectId: task.projectId, taskId: task.taskId, stageId: task.stageId, title: task.title, priority: task.priority, state: task.state, deadline: task.deadline, createdAt: task.createdAt, updatedAt: task.updatedAt, businessStatus: 'IN_PROGRESS', lifecycle: 'ACTIVE' })
function counts(tasks: FixtureTask[]) {
  const completed = tasks.filter(task => task.state === 'COMPLETED').length
  return { completed, total: tasks.length, percent: tasks.length ? Math.round(100 * completed / tasks.length) : null }
}
export async function projectWorkFixture(page: Page) {
  const login = await browserLoginFixture(page)
  const task: FixtureTask = {
    projectId, taskId, stageId: workStage.stageId, title: workTaskTitle, description, priority: 'HIGH', state: 'TODO', deadline,
    participantCap: 2, completedAt: null, completedBy: null, completionNote: null, creatorId: principalId, createdAt: now, updatedAt: now, revision: 0,
    participants: [{ principalId, current: true }], checklist: [{ itemId, label: '检查现场图纸', position: 0, checked: false }], dependencies: [secondTaskId],
  }
  const second: FixtureTask = { ...task, taskId: secondTaskId, title: otherTaskTitle, stageId: null, description: null, priority: 'NORMAL', state: 'BLOCKED', creatorId: otherPerson, deadline: null, checklist: [], dependencies: [] }
  const tasks = [task, second]
  const stageRows = stages.map((stage, position) => ({ ...stage, position, description: position === 6 ? '**东岸桥面**检查计划。' : null, completedAt: null as string | null }))
  const state = { type: 'ENGINEERING', manager: true, reader: true, archived: false, conflictNextEdit: false, loseNextCreate: false, revision: 0, primary: stages[0]!.stageId as string | null, mode: 'AUTOMATIC', manualPercent: null as number | null }
  const writes: (CapturedCommand & { match: string | undefined, csrf: string | undefined, origin: string | null })[] = []
  const readQueries: { kind: string, query: string }[] = []
  const receipts = new Map<string, { operationId: string, projectId: string, targetId: string, action: string, acceptedAt: string, outcome: 'SUCCEEDED', repeated: boolean, notificationStatus: string }>()
  const checkedKeys: (string | undefined)[] = []
  function flags(row: FixtureTask) {
    const assigned = row.participants.some(user => user.principalId === login.subject && user.current)
    const creator = row.creatorId === login.subject
    const execute = !state.archived && (state.manager || assigned)
    const edit = !state.archived && (state.manager || creator)
    const incomplete = row.state !== 'COMPLETED'
    return {
      isCreator: creator, isAssigned: assigned, canEdit: edit, canDelete: edit, canChangeState: execute && incomplete,
      canComplete: execute && incomplete, canReopen: execute && !incomplete,
      canClaim: !state.archived && incomplete && !assigned && (row.participantCap === null || row.participants.filter(person => person.current).length < row.participantCap),
      canExit: !state.archived && assigned, canManageAssignments: !state.archived && state.manager,
      canToggleChecklist: execute, canEditChecklist: edit, canManageDependencies: edit,
    }
  }
  function list(url: URL, own: boolean) {
    const search = url.searchParams
    let results = tasks.filter(row => {
      if (state.archived && own && search.get('includeArchived') !== 'true') return false
      if (own) {
        const relation = search.get('relation') ?? 'ASSIGNED'
        if (relation === 'ASSIGNED' && !flags(row).isAssigned) return false
        if (relation === 'CREATED' && row.creatorId !== login.subject) return false
        if (relation === 'COMPLETED_BY_ME' && row.completedBy !== login.subject) return false
        if (search.has('projectId') && search.get('projectId') !== projectId) return false
      }
      if (!row.title.toLowerCase().includes(search.get('q')?.toLowerCase() ?? '')) return false
      if (search.has('state') && search.get('state') !== row.state) return false
      if (search.has('priority') && search.get('priority') !== row.priority) return false
      if (search.has('stageId') && search.get('stageId') !== row.stageId) return false
      if (search.get('completion') === 'OUTSTANDING' && row.state === 'COMPLETED') return false
      if (search.get('assignment') === 'UNASSIGNED' && row.participants.some(person => person.current)) return false
      if (search.get('grouping') === 'UNGROUPED' && row.stageId !== null) return false
      const due = search.get('due')
      if (due === 'HAS_DEADLINE' && !row.deadline || due === 'NO_DEADLINE' && row.deadline || due === 'OVERDUE' && (!row.deadline || row.deadline >= now || row.state === 'COMPLETED')) return false
      return true
    })
    const size = Number(search.get('limit') ?? '20')
    const page = Number(search.get('page') ?? '1')
    if (search.get('sort') === 'DEADLINE') results = results.slice().sort((a, b) => (a.deadline ?? '~').localeCompare(b.deadline ?? '~'))
    return { total: results.length, items: results.slice((page - 1) * size, page * size).map(row => {
      const common = { ...readRow(row), lifecycle: state.archived ? 'ARCHIVED' : 'ACTIVE' }
      if (own) return { ...common, projectName: '滨水桥梁计划', stageTitle: stages.find(stage => stage.stageId === row.stageId)?.title ?? null }
      const { canChangeState, canComplete, canReopen } = flags(row)
      return { ...common, actions: { canChangeState, canComplete, canReopen } }
    }) }
  }
  await page.route('**/api/v1/projects?*', route => route.fulfill({ json: { data: { items: [{ projectId, name: '滨水桥梁计划', summary: null, projectType: state.type, businessStatus: 'IN_PROGRESS', lifecycle: 'ACTIVE', visibility: 'PROJECT_PRIVATE', createdAt: now }], nextCursor: null } } }))
  await page.route(`**${taskApi}`, route => route.fulfill({ headers: { ETag: '"v1"' }, json: { data: {
    projectId, revision: '1', name: '滨水桥梁计划', summary: null, projectType: state.type, businessStatus: 'IN_PROGRESS',
  } } }))
  await page.route('**/api/v1/me/tasks?*', route => {
    const url = new URL(route.request().url())
    readQueries.push({ kind: 'own', query: url.search })
    return route.fulfill({ json: { data: list(url, true) } })
  })
  await page.route('**/api/v1/me/project-operations/by-key', route => {
    const key = route.request().headers()['idempotency-key']
    checkedKeys.push(key)
    const receipt = key && receipts.get(key)
    return receipt ? route.fulfill({ json: { data: receipt } }) : route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } })
  })
  await page.route(`**${taskApi}/**`, async (route) => {
    const request = route.request()
    const url = new URL(request.url())
    const [, area, taskRef, action, ...rest] = url.pathname.slice(taskApi.length).split('/')
    const row = tasks.find(task => task.taskId === taskRef)
    const denied = () => route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } })
    const data = (value: object, tag?: string) => route.fulfill({ json: { data: value }, headers: tag ? { ETag: tag } : undefined })
    if (request.method() === 'GET') {
      if (area === 'media' && rest[0] === 'uploads' && !rest[1]) {
        const task = tasks.find(row => row.taskId === action)
        const stage = stageRows.find(row => row.stageId === action)
        const allowed = !state.archived && (taskRef === 'task' && task && flags(task).canEdit
          || taskRef === 'task-completion' && task && flags(task).canComplete
          || stage && state.manager && taskRef === (state.type === 'ENGINEERING' ? 'stage' : 'milestone'))
        return allowed ? data({ maxImages: null, usedImages: 0, perImageBytes: 10_000_000, totalBytes: 50_000_000, usedBytes: 0 }) : denied()
      }
      if (area === 'authority') return data({
        projectId, managementVersion: '1', ownerSetVersion: '1', relationship: state.manager ? 'OWNER' : state.reader ? 'MEMBER' : 'READER',
        readable: true, mutable: !state.archived, owner: state.manager, memberManage: state.manager, profileUpdate: state.manager,
        platformReview: false, classificationAvailable: false, businessStatusManage: state.manager && !state.archived,
      })
      if (area === 'progress' && !taskRef) return data({
        projectId, projectType: state.type, mode: state.mode, revision: String(state.revision), lastActivity: now, manualPercent: state.manualPercent,
        engineeringTasks: state.type === 'ENGINEERING' ? counts(tasks) : null,
        overallPercent: state.type === 'ENGINEERING' ? (state.mode === 'AUTOMATIC' ? counts(tasks).percent : state.manualPercent) : null,
        primaryStageId: state.primary,
        stages: stageRows.map(stage => ({ ...stage, primary: stage.stageId === state.primary, tasks: counts(tasks.filter(task => task.stageId === stage.stageId)) })),
      }, progressTag(state.revision))
      if (area === 'progress' && taskRef === 'authority') return data({ projectId, canReadTasks: state.reader, canManageStages: state.manager && !state.archived, canChangeMode: state.manager && !state.archived && state.type === 'ENGINEERING', canCreateTask: state.reader && !state.archived })
      if (area !== 'tasks' || !state.reader) return denied()
      if (!taskRef) { readQueries.push({ kind: 'project', query: url.search }); return data(list(url, false)) }
      if (!row) return denied()
      if (!action) return data({ ...row, revision: String(row.revision) }, workTag(row.taskId, row.revision))
      if (action === 'authority' && !rest.length) return data({ projectId, taskId: row.taskId, ...flags(row), participants: row.participants.map(person => ({ ...person, handle: person.principalId === principalId ? 'river-builder' : 'bridge-reviewer', displayName: person.principalId === principalId ? '河岸施工员' : '桥梁审核员', hasAvatar: false })) })
      if (action === 'authority' && rest[0] === 'dependencies') {
        readQueries.push({ kind: 'edges', query: url.search })
        const source = url.searchParams.get('direction') === 'NEXT' ? tasks.filter(task => task.dependencies.includes(row.taskId)) : tasks.filter(task => row.dependencies.includes(task.taskId))
        return data({ total: source.length, items: source.map(({ taskId, title, state }) => ({ taskId, title, state })) })
      }
      if (action === 'assignment-candidates' && flags(row).canManageAssignments) return data({ nextCursor: null, items: [{ principalId: otherPerson, handle: 'bridge-reviewer', displayName: '桥梁审核员', hasAvatar: false }] })
      return denied()
    }
    const write = { ...captureCommand(route), match: request.headers()['if-match'], csrf: request.headers()['x-csrf-token'], origin: await request.headerValue('origin') }
    writes.push(write)
    expect(write.csrf).toBe('fixture-proof-123456789012345678901234567890')
    expect(write.origin).toBe(new URL(page.url()).origin)
    expect(write.key).toMatch(/^[0-9a-f-]{36}$/)
    const key = write.key!
    const previous = receipts.get(key)
    if (previous) return data({ ...previous, repeated: true })
    const body = write.body as Record<string, unknown>
    expect(body.confirmed).toBe(true)
    expect(write.match).toBe(row ? workTag(row.taskId, row.revision) : progressTag(state.revision))
    let targetId = row?.taskId ?? projectId
    let effect: string
    if (area === 'progress' && taskRef === 'mode' && state.manager) {
      effect = 'PROJECT_PROGRESS_MODE_CHANGED'
      state.mode = body.manual ? 'MANUAL' : 'AUTOMATIC'
      if (typeof body.percent === 'number') state.manualPercent = body.percent
    } else if (area === 'progress' && taskRef === 'stages' && state.manager) {
      if (!action) {
        effect = 'PROJECT_PROGRESS_STAGE_CREATED'
        targetId = ref(550 + state.revision)
        stageRows.push({ stageId: targetId, title: String(body.title), description: body.description as string | null, position: stageRows.length, completedAt: null })
      } else {
        const stage = stageRows.find(stage => stage.stageId === action)
        if (!stage) return denied()
        targetId = stage.stageId
        if (rest[0] === 'edit') {
          effect = 'PROJECT_PROGRESS_STAGE_EDITED'
          stage.title = String(body.title)
          stage.description = body.description as string | null
        } else if (rest[0] === 'mark' || rest[0] === 'reopen') {
          effect = rest[0] === 'mark' ? 'PROJECT_PROGRESS_STAGE_MARKED' : 'PROJECT_PROGRESS_STAGE_REOPENED'
          stage.completedAt = rest[0] === 'mark' ? now : null
        } else if (rest[0] === 'move') {
          effect = 'PROJECT_PROGRESS_STAGE_MOVED'
          stageRows.splice(stage.position, 1)
          stageRows.splice(Number(body.position), 0, stage)
        } else if (rest[0] === 'primary') {
          effect = 'PROJECT_PROGRESS_STAGE_PRIMARY_CHANGED'
          state.primary = body.primary ? stage.stageId : null
        } else if (rest[0] === 'delete') {
          effect = 'PROJECT_PROGRESS_STAGE_DELETED'
          stageRows.splice(stage.position, 1)
          if (state.primary === stage.stageId) state.primary = state.type === 'ENGINEERING' ? (stageRows[0]?.stageId ?? null) : null
        } else return denied()
        stageRows.forEach((stage, position) => { stage.position = position })
      }
    } else if (area !== 'tasks' || !state.reader || state.archived) return denied()
    else if (!taskRef) {
      effect = 'PROJECT_TASK_CREATED'
      targetId = ref(500 + tasks.length)
      tasks.push({ ...task, ...body, taskId: targetId, revision: 0, state: 'TODO', participants: [], checklist: [], dependencies: [] } as FixtureTask)
    } else if (row && action === 'edit' && flags(row).canEdit) {
      if (state.conflictNextEdit) {
        state.conflictNextEdit = false
        row.description = '## 新的现场勘察\n\n其他成员已更新任务。'
        row.participantCap = 3
        row.revision++
        return route.fulfill({ status: 412, json: { error: { code: 'PRECONDITION_FAILED' } } })
      }
      effect = 'PROJECT_TASK_EDITED'
      const { title, description, stageId, priority, deadline, participantCap } = body
      Object.assign(row, { title, description, stageId, priority, deadline, participantCap })
    } else if (row && action === 'state' && flags(row).canChangeState) {
      effect = 'PROJECT_TASK_STATE_CHANGED'
      row.state = body.state as TaskState
    } else if (row && action === 'complete' && flags(row).canComplete) {
      effect = 'PROJECT_TASK_COMPLETED'
      Object.assign(row, { state: 'COMPLETED', completedBy: login.subject, completedAt: now, completionNote: body.note })
    } else if (row && action === 'reopen' && flags(row).canReopen) {
      effect = 'PROJECT_TASK_REOPENED'
      Object.assign(row, { state: 'IN_PROGRESS', completedBy: null, completedAt: null, completionNote: null })
    } else if (row && action === 'checklist' && rest[1] === 'toggle' && flags(row).canToggleChecklist) {
      effect = 'PROJECT_TASK_CHECKLIST_TOGGLED'
      row.checklist.find(item => item.itemId === rest[0])!.checked = Boolean(body.checked)
    } else if (row && action === 'dependencies' && rest[1] === 'delete' && flags(row).canManageDependencies) {
      effect = 'PROJECT_TASK_DEPENDENCY_REMOVED'
      row.dependencies = row.dependencies.filter(taskId => taskId !== rest[0])
    } else if (row && action === 'delete' && flags(row).canDelete) {
      effect = 'PROJECT_TASK_DELETED'
      tasks.splice(tasks.indexOf(row), 1)
    } else return denied()
    if (row) row.revision++
    state.revision++
    const receipt = { operationId: ref(700 + writes.length), projectId, targetId, action: effect, acceptedAt: now, outcome: 'SUCCEEDED' as const, repeated: false, notificationStatus: 'NOT_REQUIRED' }
    receipts.set(key, receipt)
    if (effect === 'PROJECT_TASK_CREATED' && state.loseNextCreate) { state.loseNextCreate = false; return route.abort() }
    return data(receipt)
  })
  return { state, login, task, second, tasks, stageRows, writes, readQueries, checkedKeys }
}
