export const resourceKinds = ['user', 'project', 'work', 'server', 'announcement', 'poll', 'task', 'stage', 'milestone'] as const
export type ResourceKind = typeof resourceKinds[number]
export type ResourceKey = { kind: ResourceKind, id: string }
export type ReferenceForm = 'inline' | 'compact' | 'full'
export type ResourceProjection = ResourceKey & { projectId?: string, title: string, summary?: string, state?: string, frozenLabel?: string }
export type ResourcePage = { items: readonly ResourceProjection[], next?: string }

interface ResourcePickerQuery {
  kinds: readonly ResourceKind[]
  initialProject?: ResourceProjection
  search: (kind: ResourceKind, query: string, project: ResourceKey | undefined, next: string | undefined, signal: AbortSignal) => Promise<ResourcePage>
  qualify: (target: ResourceKey, signal: AbortSignal) => Promise<ResourceProjection | undefined>
}

export type ResourcePickerAdapter = ResourcePickerQuery & { qualifyMany?: never }
export type MultipleResourcePickerAdapter = ResourcePickerQuery & {
  qualifyMany: (targets: readonly ResourceKey[], signal: AbortSignal) => Promise<readonly ResourceProjection[]>
}

export const resourceName: Record<ResourceKind, string> = {
  user: '用户', project: '项目', work: '作品', server: '服务器', announcement: '公告', poll: '投票', task: '任务', stage: '阶段', milestone: '里程碑',
}
export const projectResource = (kind: ResourceKind) => kind === 'task' || kind === 'stage' || kind === 'milestone'
export const resourceKey = ({ kind, id }: ResourceKey) => `${kind}:${id.toLowerCase()}`
