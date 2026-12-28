// A trailing hyphen belongs to the arrow, never to the participant ID.
const identifier = '[a-zA-Z](?:[\\w-]{0,22}\\w)?'
const declaration = new RegExp(`^participant[ \\t]+(${identifier})(?:[ \\t]+as[ \\t]+(.+))?$`)
const message = new RegExp(`^(${identifier})[ \\t]*(--?>>)[ \\t]*(${identifier})[ \\t]*:[ \\t]*(.+)$`)
const plainLabel = /^[\p{L}\p{M}\p{N} .,，。？！?!()_+-]{1,48}$/u
type Participant = { id: string, label: string, x: number }
const columnSpace = 248

export function mermaidSequence(source: string) {
  if (source.length > 2400) return null
  const lines = source.trim().split(/\r?\n/)
  if (lines[0]?.trimEnd() !== 'sequenceDiagram' || lines.length > 26) return null

  const participants = new Map<string, Participant>()
  const messages: { from: Participant, to: Participant, label: string, reply: boolean }[] = []
  // All visible labels are plain text; no SVG IDs or URL-bearing attributes come from the document.
  function add(id: string, label: string) {
    if (participants.size >= 8 || !plainLabel.test(label)) return undefined
    const participant = { id, label, x: 158 + participants.size * columnSpace }
    participants.set(id, participant)
    return participant
  }
  for (let i = 1; i < lines.length; i++) {
    const line = lines[i]!.trim()
    if (!line) continue
    const actor = declaration.exec(line)
    if (actor) {
      const id = actor[1]!
      if (messages.length || participants.has(id) || !add(id, actor[2] ?? id)) return null
      continue
    }
    const match = message.exec(line)
    if (!match || messages.length === 20 || !plainLabel.test(match[4]!)) return null
    const from = participants.get(match[1]!) ?? add(match[1]!, match[1]!)
    const to = participants.get(match[3]!) ?? add(match[3]!, match[3]!)
    if (!from || !to) return null
    messages.push({ from, to, label: match[4]!, reply: match[2] === '-->>' })
  }
  if (!messages.length) return null

  const bottom = 68 + messages.length * 75
  const right = 316 + (participants.size - 1) * columnSpace
  const arrows = messages.map(({ from: { x: from }, to: { x: to }, label, reply }, index) => {
    const y = 112 + index * 75
    const self = from === to
    const end = self ? y + 16 : y
    const side = to > from ? -8 : 8
    return {
      textX: self ? from + 34 : (from + to) / 2,
      textY: y - 6,
      // A row is reserved for each message, so two lines never overlap another arrow.
      lines: wrapLabel(label, 24),
      points: self ? `${from},${y} ${from + 68},${y} ${from + 68},${end} ${to},${end}` : `${from},${y} ${to},${y}`,
      arrow: `${to},${end} ${to + side},${end - 4} ${to + side},${end + 4}`,
      reply,
    }
  })
  return {
    right, bottom, arrows,
    participants: Array.from(participants.values(), participant => ({ ...participant, lines: wrapLabel(participant.label, 16) })),
    description: messages.map(({ from, to, label }) => `${from.label} → ${to.label}：${label}`).join('；'),
  }
}

function wrapLabel(label: string, width: number) {
  const codepoints = [...label]
  const lines: string[] = []
  for (let start = 0; start < codepoints.length; start += width) lines.push(codepoints.slice(start, start + width).join(''))
  return lines
}
