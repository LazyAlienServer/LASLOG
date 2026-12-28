import { describe, expect, it } from 'vitest'
import { graphOrder, layoutTaskGraph } from '../../app/utils/project-task-graph-layout'
import type { GraphEdge, GraphNode } from '../../app/utils/project-task-graph'

const node = (taskId: string, stageId: string | null = null): GraphNode => ({ taskId, stageId, title: taskId, state: 'TODO' })
const edge = (prerequisiteId: string, taskId: string): GraphEdge => ({ prerequisiteId, taskId })

describe('project graph layout', () => {
  it('puts the successor beyond every prerequisite regardless of input and stage order', () => {
    const groups = [{ stageId: 'design', title: 'Design' }, { stageId: 'build', title: 'Build' }]
    const nodes = [node('A', 'build'), node('B', 'design'), node('C'), node('D', 'design')]
    const edges = [edge('C', 'A'), edge('B', 'C'), edge('D', 'A')]
    const first = layoutTaskGraph(graphOrder(nodes, groups), edges)
    const reordered = layoutTaskGraph(graphOrder([...nodes].reverse(), groups), [...edges].reverse())
    expect(first.positions).toEqual(reordered.positions)
    for (const { prerequisiteId, taskId } of edges) {
      expect(first.byId.get(prerequisiteId)!.x).toBeLessThan(first.byId.get(taskId)!.x)
    }
  })

  it('retains cycle members, downstream tasks and independent work without spinning', () => {
    const nodes = [node('A'), node('B'), node('C'), node('independent')]
    const edges = [edge('A', 'B'), edge('B', 'A'), edge('B', 'C')]
    const graph = layoutTaskGraph(nodes, edges)
    expect(graph.cycle).toBe(true)
    expect(graph.positions.map(item => item.node.taskId).sort()).toEqual(['A', 'B', 'C', 'independent'])
    expect(new Set(graph.positions.map(item => `${item.x}:${item.y}`)).size).toBe(4)
    expect(graph.links.map(({ taskId, prerequisiteId }) => ({ taskId, prerequisiteId }))).toEqual(edges)
  })
})
