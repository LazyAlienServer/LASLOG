import type { GraphEdge, GraphGroup, GraphNode } from './project-task-graph'

export const nodeWidth = 220
export const nodeHeight = 96
const stepX = nodeWidth + 80
const stepY = nodeHeight + 26
const pad = 20

export interface PositionedNode { node: GraphNode, x: number, y: number }

type Relationships = { prerequisites: GraphNode[], next: GraphNode[] }

export function graphRelations(nodes: readonly GraphNode[], edges: readonly GraphEdge[]) {
  const nodeById = new Map<string, GraphNode>()
  const related = new Map<string, Relationships>()
  for (const node of nodes) {
    nodeById.set(node.taskId, node)
    related.set(node.taskId, { prerequisites: [], next: [] })
  }
  for (const edge of edges) {
    related.get(edge.taskId)!.prerequisites.push(nodeById.get(edge.prerequisiteId)!)
    related.get(edge.prerequisiteId)!.next.push(nodeById.get(edge.taskId)!)
  }
  return related
}

const titleOrder = new Intl.Collator('zh-CN', { numeric: true })
export function graphOrder(nodes: readonly GraphNode[], groups: readonly GraphGroup[]) {
  const groupOrder = new Map<string | null, number>(groups.map((group, i) => [group.stageId, i]))
  groupOrder.set(null, groups.length)
  return [...nodes].sort((a, b) => groupOrder.get(a.stageId)! - groupOrder.get(b.stageId)!
    || titleOrder.compare(a.title, b.title) || a.taskId.localeCompare(b.taskId))
}

export function layoutTaskGraph(nodes: readonly GraphNode[], edges: readonly GraphEdge[]) {
  const related = graphRelations(nodes, edges)
  const indegrees = new Map<string, number>()
  const ranks = new Map<string, number>()
  const queued: GraphNode[] = []
  const unlinked: GraphNode[] = []
  for (const node of nodes) {
    const record = related.get(node.taskId)!
    if (!record.prerequisites.length && !record.next.length) {
      unlinked.push(node)
    } else {
      indegrees.set(node.taskId, record.prerequisites.length)
      if (!record.prerequisites.length) queued.push(node)
    }
  }
  let lastRank = 0
  for (let i = 0; i < queued.length; i++) {
    const current = queued[i]!
    const nextRank = (ranks.get(current.taskId) ?? 0) + 1
    for (const next of related.get(current.taskId)!.next) {
      const left = indegrees.get(next.taskId)! - 1
      indegrees.set(next.taskId, left)
      if (left === 0) queued.push(next)
      ranks.set(next.taskId, Math.max(ranks.get(next.taskId) ?? 0, nextRank))
    }
    lastRank = Math.max(lastRank, nextRank - 1)
  }
  const columns = new Map<number, PositionedNode[]>()
  let cycle = false
  for (const node of nodes) {
    const degree = indegrees.get(node.taskId)
    if (degree === undefined) continue
    const rank = degree ? lastRank + 1 : (ranks.get(node.taskId) ?? 0)
    cycle ||= degree > 0
    const column = columns.get(rank) ?? []
    if (!columns.has(rank)) columns.set(rank, column)
    column.push({ node, x: pad + rank * stepX, y: pad + column.length * stepY })
  }
  const positions: PositionedNode[] = []
  const byId = new Map<string, PositionedNode>()
  let width = pad, height = pad
  function add(position: PositionedNode) {
    positions.push(position)
    byId.set(position.node.taskId, position)
    width = Math.max(width, position.x + nodeWidth + pad)
    height = Math.max(height, position.y + nodeHeight + pad)
  }
  for (let rank = 0; rank <= lastRank + Number(cycle); rank++) {
    for (const position of columns.get(rank) ?? []) add(position)
  }
  const top = positions.length ? height + pad : pad
  unlinked.forEach((node, index) => add({ node, x: pad + (index % 3) * stepX, y: top + Math.floor(index / 3) * stepY }))
  const links = edges.map(({ taskId, prerequisiteId }) => {
    const from = byId.get(prerequisiteId)!, to = byId.get(taskId)!
    const x1 = from.x + nodeWidth, y1 = from.y + nodeHeight / 2
    const forward = to.x > x1
    const x2 = (forward ? to.x : to.x + nodeWidth) + (forward ? -5 : 5), y2 = to.y + nodeHeight / 2
    const bend = forward ? Math.min(80, (x2 - x1) / 2) : 36
    const path = `M${x1},${y1} C${x1 + bend},${y1} ${x2 + (forward ? -bend : bend)},${y2} ${x2},${y2}`
    return { taskId, prerequisiteId, path }
  })
  return { positions, links, byId, width: width + (cycle ? 36 : 0), height, cycle }
}
