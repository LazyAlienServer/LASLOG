type Node = { id: string, label: string, rank: number, x: number, y: number }

// Deliberately bounded Mermaid flowchart grammar: declarations, rectangular nodes, arrows.
// No directives, URLs, HTML, click handlers, arbitrary SVG, or Mermaid HTML rendering.
export function mermaidFlowchart(source: string) {
  if (source.length > 2400) return null
  const lines = source.trim().split(/\r?\n/)
  const direction = /^(?:flowchart|graph)[ \t]+(TD|TB|LR)$/.exec(lines[0] ?? '')?.[1]
  if (!direction || lines.length > 26) return null
  const nodes = new Map<string, Node>()
  const edges: { from: Node, to: Node }[] = []
  const syntax = /^([a-zA-Z][\w-]{0,23})(?:\[([\p{L}\p{M}\p{N} .,，。？！()_+-]{1,28})\])?$/u
  function register(value: string) {
    const match = syntax.exec(value.trim())
    if (!match) return null
    const id = match[1]!, label = match[2]
    const existing = nodes.get(id)
    if (existing) { if (label) existing.label = label; return existing }
    if (nodes.size >= 12) return null
    const node = { id, label: label ?? id, rank: 0, x: 0, y: 0 }
    nodes.set(id, node)
    return node
  }
  for (const line of lines.slice(1)) {
    if (!line.trim()) continue
    const entries = line.split('-->')
    if (entries.length > 2 || edges.length > 20) return null
    const from = register(entries[0]!)
    if (!from) return null
    if (entries[1] !== undefined) {
      const to = register(entries[1])
      if (!to || from === to) return null
      edges.push({ from, to })
    }
  }
  if (!nodes.size) return null
  for (let i = 0; i < nodes.size; i++) {
    let changed = false
    for (const { from, to } of edges) if (to.rank <= from.rank) { to.rank = from.rank + 1; changed = true }
    if (!changed) break
    if (i === nodes.size - 1) return null
  }
  const horizontal = direction === 'LR'
  const width = 200, height = 42
  const slots = new Map<number, number>()
  let right = 0, bottom = 0
  for (const node of nodes.values()) {
    const slot = slots.get(node.rank) ?? 0
    slots.set(node.rank, slot + 1)
    node.x = 18 + (horizontal ? node.rank : slot) * 236
    node.y = 18 + (horizontal ? slot : node.rank) * 78
    right = Math.max(right, node.x + width + 18)
    bottom = Math.max(bottom, node.y + height + 18)
  }
  const arrows = edges.map(({ from, to }) => {
    const startX = from.x + (horizontal ? width : width / 2), startY = from.y + (horizontal ? height / 2 : height)
    const endX = to.x + (horizontal ? 0 : width / 2), endY = to.y + (horizontal ? height / 2 : 0)
    const middleX = (startX + endX) / 2, middleY = (startY + endY) / 2
    const points = horizontal ? `${startX},${startY} ${middleX},${startY} ${middleX},${endY} ${endX},${endY}` : `${startX},${startY} ${startX},${middleY} ${endX},${middleY} ${endX},${endY}`
    const arrow = horizontal ? `${endX},${endY} ${endX - 8},${endY - 4} ${endX - 8},${endY + 4}` : `${endX},${endY} ${endX - 4},${endY - 8} ${endX + 4},${endY - 8}`
    return { points, arrow, label: `${from.label} → ${to.label}` }
  })
  return { right, bottom, width, height, nodes: [...nodes.values()], arrows }
}
