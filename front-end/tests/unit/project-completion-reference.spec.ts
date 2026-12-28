import { describe, expect, it } from 'vitest'
import { decodeActivityItem } from '../../app/utils/project-activity'
import { backlinkLocation, decodeBacklinkSource, resourceFromLocation } from '../../app/utils/resource-references'

const project = '00000000-0000-4000-8000-000000000001'
const completion = '00000000-0000-4000-8000-000000000002'
const origin = 'https://laslog.example.invalid'

describe('project completion navigation', () => {
  it('routes a qualified backlink to the exact project occurrence without making a completion a resource target', () => {
    const fields = { field: 'PROJECT_COMPLETION', id: completion, title: 'Completion' }
    const source = decodeBacklinkSource({ ...fields, projectId: project })
    expect(backlinkLocation(source)).toEqual({ href: `/projects/${project}?completionId=${completion}`, label: '项目完成记录' })
    expect(resourceFromLocation(`/projects/${project}?completionId=${completion}`, origin)).toBeUndefined()
    expect(resourceFromLocation(`/projects/${project}?tab=tasks&completion=OUTSTANDING`, origin)).toBeUndefined()
    expect(() => decodeBacklinkSource(fields)).toThrow()
    expect(() => decodeBacklinkSource({ ...fields, projectId: `${project}?tab=tasks` })).toThrow()
  })

  it('accepts only actual project completion events as occurrence link sources', () => {
    const row = { id: project, occurredAt: '2026-11-14T12:00:00Z', type: 'EVENT', title: null, progressId: null, event: 'PROJECT_COMPLETED' }
    expect(decodeActivityItem({ ...row, completionId: completion })).toMatchObject({ event: 'PROJECT_COMPLETED', completionId: completion })
    expect(decodeActivityItem(row)).not.toHaveProperty('completionId')
    expect(() => decodeActivityItem({ ...row, event: 'MILESTONE_COMPLETED', completionId: completion })).toThrow()
    expect(() => decodeActivityItem({ ...row, completionId: '../tasks' })).toThrow()
  })
})
