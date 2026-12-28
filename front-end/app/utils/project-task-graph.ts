import { decodeEnvelope, isRecord, requestJson } from './api'

const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
export const graphStates = {
  TODO: '待处理',
  IN_PROGRESS: '进行中',
  BLOCKED: '已阻塞',
  COMPLETED: '已完成',
} as const

export type GraphState = keyof typeof graphStates
export interface GraphNode { taskId: string, stageId: string | null, title: string, state: GraphState }
export interface GraphEdge { taskId: string, prerequisiteId: string }
export interface GraphGroup { stageId: string, title: string }
export interface TaskGraph { nodes: GraphNode[], edges: GraphEdge[] }
export interface GraphView {
  projectId: string
  projectName: string
  projectType: 'ENGINEERING' | 'LONG_TERM'
  archived: boolean
  groups: GraphGroup[]
  limitExceeded: 'NODES' | 'EDGES' | null
  graph: TaskGraph | null
}
export type GraphScope = { stageId: string, neighbors: boolean } | { taskId: string, neighbors: boolean } | null

export function graphTaskId(value: unknown) {
  return typeof value === 'string' && uuid.test(value) ? value.toLowerCase() : null
}

function text(value: unknown): value is string {
  return typeof value === 'string' && value.length > 0
}

function invalid(): never { throw new Error('Invalid task graph') }

function decodeView(value: unknown, project: string): GraphView {
  if (!isRecord(value) || value.projectId !== project || !text(value.projectName)
    || (value.projectType !== 'ENGINEERING' && value.projectType !== 'LONG_TERM')
    || typeof value.archived !== 'boolean' || !Array.isArray(value.groups) || value.groups.length > 100) return invalid()
  const groupIds = new Set<string>()
  const groups = value.groups.map((group: unknown): GraphGroup => {
    if (!isRecord(group) || !text(group.title)) return invalid()
    const stageId = graphTaskId(group.stageId)
    if (!stageId || groupIds.has(stageId)) return invalid()
    groupIds.add(stageId)
    return { stageId, title: group.title }
  })
  const { limitExceeded } = value
  const base = { projectId: project, projectName: value.projectName, projectType: value.projectType, archived: value.archived, groups } as const
  if ((limitExceeded === 'NODES' || limitExceeded === 'EDGES') && value.graph === null) {
    return { ...base, limitExceeded, graph: null }
  }
  if (limitExceeded !== null || !isRecord(value.graph) || !Array.isArray(value.graph.nodes)
    || value.graph.nodes.length > 200 || !Array.isArray(value.graph.edges) || value.graph.edges.length > 800) return invalid()
  const nodeIds = new Set<string>()
  const nodes = value.graph.nodes.map((node: unknown): GraphNode => {
    if (!isRecord(node) || !text(node.title) || typeof node.state !== 'string' || !Object.hasOwn(graphStates, node.state)) return invalid()
    const taskId = graphTaskId(node.taskId)
    const stageId = graphTaskId(node.stageId)
    if (!taskId || nodeIds.has(taskId) || (node.stageId !== null && (!stageId || !groupIds.has(stageId)))) return invalid()
    nodeIds.add(taskId)
    return { taskId, stageId, title: node.title, state: node.state as GraphState }
  })
  const edgeIds = new Set<string>()
  const edges = value.graph.edges.map((edge: unknown): GraphEdge => {
    if (!isRecord(edge)) return invalid()
    const taskId = graphTaskId(edge.taskId), prerequisiteId = graphTaskId(edge.prerequisiteId)
    if (!taskId || !prerequisiteId || !nodeIds.has(taskId) || !nodeIds.has(prerequisiteId)) return invalid()
    const key = `${taskId}:${prerequisiteId}`
    if (edgeIds.has(key)) return invalid()
    edgeIds.add(key)
    return { taskId, prerequisiteId }
  })
  return { ...base, limitExceeded: null, graph: { nodes, edges } }
}

export function fetchProjectTaskGraph(project: string, scope: GraphScope, signal?: AbortSignal) {
  const id = graphTaskId(project)
  if (!id) throw new Error('Invalid project reference')
  const query = new URLSearchParams()
  if (scope) {
    if ('stageId' in scope) query.set('stageId', scope.stageId)
    else query.set('taskId', scope.taskId)
    if (scope.neighbors) query.set('neighbors', 'true')
  }
  const search = query.toString()
  return requestJson(`/api/v1/projects/${id}/tasks/graph${search ? `?${search}` : ''}`, decodeEnvelope(value => decodeView(value, id)), { signal })
}
