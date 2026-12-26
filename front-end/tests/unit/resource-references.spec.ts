import { describe, expect, it } from 'vitest'
import { remark } from 'remark'
import { contentReferenceKeys, parseContentMarkdown } from '../../app/utils/content-markdown'
import { backlinkLocation, decodeBacklinkSource, decodeReferenceBody, resourceFromLocation, resourceLocation, resourceMarkdown } from '../../app/utils/resource-references'
import { installResourceSyntax } from '../../app/utils/markdown-resource.client'

const work = '00000000-0000-4000-8000-000000000001'
const user = '00000000-0000-4000-8000-000000000002'
const inline = `:work[Private title]{id="${work}"}`
const card = `::user[]{id="${user}" size="full"}`
const origin = 'https://laslog.example.invalid'

describe('site-reference Markdown', () => {
  it('deduplicates supported targets and keeps standalone cards inside a callout', () => {
    const source = `Before ${inline} after.\n\n:::note Sources\n${card}\n:::\n\n${inline}`
    expect(contentReferenceKeys(source)).toEqual([{ kind: 'work', id: work }, { kind: 'user', id: user }])
    const visible = parseContentMarkdown(source, undefined, false, undefined, true).parts
    expect(visible.find(part => 'token' in part && part.token.type === 'laslog_resource')).toMatchObject({ token: { meta: { form: 'full', label: '' } } })
    expect(parseContentMarkdown(source).parts.find(part => 'token' in part && part.token.type === 'laslog_resource')).toBeUndefined()
  })

  it('does not create relationships from escaped, example, nested link, or math text', () => {
    const examples = [
      `\\${inline}`, `\`${inline}\``, `\`\`\`markdown\n${inline}\n${card}\n\`\`\``, `    ${inline}`,
      `[${inline}](https://example.invalid/)`, `![${inline}](https://example.invalid/x)`, `$${inline}$`,
      `> $$\n> ${inline}\n> $$`, `[^literal]: ${inline}`, `A card is not inline: ${card}`,
      card.replace('full', 'display:none'), inline.replace(':work', ':unknown'),
    ]
    for (const source of examples) expect(contentReferenceKeys(source), source).toEqual([])
  })

  it('does not turn rich footnotes and sequence examples into resource relationships', () => {
    const prose = `:project[]{id="${work}"}`
    const source = `[guide][trusted]\n\n[trusted]: https://example.invalid/\n\n[^note]: **Note** ${inline}\n\n    ${card}\n\n\`\`\`mermaid\nsequenceDiagram\nA->>B: ${inline}\n\`\`\`\n\n${prose}`
    expect(contentReferenceKeys(source)).toEqual([{ kind: 'project', id: work }])
    const parts = parseContentMarkdown(source, undefined, false, undefined, true).parts
    const note = parts.find(part => 'token' in part && part.token.type === 'laslog_footnote_def')
    expect(note).toBeDefined()
    expect(JSON.stringify(note)).not.toContain('"type":"laslog_resource"')
    expect(parts).toContainEqual(expect.objectContaining({ token: expect.objectContaining({
      children: expect.arrayContaining([expect.objectContaining({ type: 'link_open' })]),
    }) }))
  })

  it('serializes an exact opaque id and escapes an author label rather than writing resolved metadata', () => {
    const markup = resourceMarkdown({ kind: 'task', id: work }, 'inline', 'Own [label]')
    expect(markup).toBe(`:task[Own \\[label\\]]{id="${work}"}`)
    expect(contentReferenceKeys(markup!)).toEqual([{ kind: 'task', id: work }])
    expect(resourceMarkdown({ kind: 'task', id: work }, 'full', '<img>')).toBeUndefined()
  })
})

describe('visual site-reference Markdown', () => {
  const processor = remark().use(installResourceSyntax)
  it('round-trips an empty user label and explicit alias through the visual grammar without escaping or rewriting either', () => {
    const emptyUser = `:user[]{id="${user}"}`
    const alias = `:user[Own \\[label\\]]{id="${user}"}`
    const source = `Before ${emptyUser} after ${alias}.\n\n${card}\n`
    const tree = processor.parse(source)
    expect(tree.children).toMatchObject([
      { children: [{ type: 'text' }, { type: 'laslogResource', value: emptyUser }, { type: 'text' }, { type: 'laslogResource', value: alias }, { type: 'text' }] },
      { children: [{ type: 'laslogResource', value: card }] },
    ])
    expect(processor.stringify(tree)).toBe(source)
  })

  it('keeps examples, nested links and non-standalone cards inert during visual parsing', () => {
    for (const source of [`\\${inline}`, `\`${inline}\``, `[${inline}](https://example.invalid/)`, `Before ${card}`]) {
      expect(JSON.stringify(processor.parse(source)), source).not.toContain('"type":"laslogResource"')
    }
  })
})

describe('protected navigation contract', () => {
  it('recognizes exact same-origin details and binds selected task links to their owning project', () => {
    expect(resourceFromLocation(`${origin}/works/${work}`, origin)).toEqual({ kind: 'work', id: work })
    expect(resourceFromLocation(`/works?work=${work}`, origin)).toEqual({ kind: 'work', id: work })
    expect(resourceFromLocation(`/servers/${work}`, origin)).toEqual({ kind: 'server', id: work })
    expect(resourceFromLocation(`/announcements?id=${work}`, origin)).toEqual({ kind: 'announcement', id: work })
    expect(resourceFromLocation(`/polls?poll=${work}`, origin)).toEqual({ kind: 'poll', id: work })
    expect(resourceFromLocation(`/projects/${work}?tab=tasks&task=${user}`, origin)).toEqual({ kind: 'task', id: user, projectId: work })
    for (const url of [
      `https://other.example.invalid/works/${work}`, `//laslog.example.invalid/works/${work}`,
      `https://name@laslog.example.invalid/works/${work}`, `/works/${work}#chapter`,
      `/works?work=${work}&work=${user}`, `/projects/${work}?tab=progress&task=${user}`,
      `/projects/${work}?completionId=${user}`, `/api/v1/works/${work}/content`,
      `/announcements/${work}`, `/polls/${work}`,
    ]) expect(resourceFromLocation(url, origin), url).toBeUndefined()
  })

  it('round-trips stage and milestone links without identifying them as each other', () => {
    for (const kind of ['stage', 'milestone'] as const) {
      const href = `/projects/${work}?tab=progress&${kind}=${user}`
      expect(resourceLocation({ kind, id: user, projectId: work, title: 'Planning item' })).toBe(href)
      expect(resourceFromLocation(href, origin)).toEqual({ kind, id: user, projectId: work })
    }
    expect(backlinkLocation({ field: 'MILESTONE_DESCRIPTION', id: user, projectId: work, title: 'Milestone' }))
      .toEqual({ href: `/projects/${work}?tab=progress&milestone=${user}`, label: '里程碑' })
    expect(resourceFromLocation(`/projects/${work}?tab=progress&milestone=${user}&stage=${user}`, origin)).toBeUndefined()
  })

  it('keeps task backlink owner qualification and rejects project activity posts as reference sources', () => {
    expect(backlinkLocation({ field: 'TASK_COMPLETION', id: user, projectId: work, title: 'Visible task' }))
      .toEqual({ href: `/projects/${work}?tab=tasks&task=${user}`, label: '任务' })
    expect(backlinkLocation({ field: 'TASK_COMPLETION', id: user, title: 'Missing owner' })).toBeUndefined()
    expect(() => decodeBacklinkSource({ field: 'PROJECT_ACTIVITY_POST', id: user, projectId: work, title: 'Not a reference source' })).toThrow()
  })

  it('rejects stale revisions and entity validators on caller-dependent reader bodies', () => {
    const data = { version: '4', revisionId: work, markdown: 'visible', resources: [] }
    expect(decodeReferenceBody(data, undefined, { version: '4', revisionId: work }).resources).toEqual([])
    expect(() => decodeReferenceBody(data, undefined, { version: '4', revisionId: user })).toThrow()
    expect(() => decodeReferenceBody(data, new Response(null, { headers: { ETag: 'v4' } }), { version: '4' })).toThrow()
    expect(() => decodeReferenceBody(data, undefined, { version: '4', author: true })).toThrow()
  })
})
