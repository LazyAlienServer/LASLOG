export const projectTypes = {
  LONG_TERM: '长期型',
  ENGINEERING: '工程型',
} as const

export const projectStatuses = {
  PREPARING: '准备中',
  IN_PROGRESS: '进行中',
  PAUSED: '已暂停（业务状态）',
  COMPLETED: '已完成',
} as const

export type ProjectType = keyof typeof projectTypes
export type ProjectBusinessStatus = keyof typeof projectStatuses
export type ProjectInitialStatus = 'PREPARING' | 'IN_PROGRESS'

export interface ProjectState {
  projectType: ProjectType | null
  businessStatus: ProjectBusinessStatus | null
}

export interface ProjectFilters {
  projectType?: ProjectType | 'UNCLASSIFIED'
  businessStatus?: ProjectBusinessStatus | 'UNCLASSIFIED'
  lifecycle?: 'ACTIVE' | 'ARCHIVED'
  q?: string
}

export function decodeProjectState(value: Record<string, unknown>): ProjectState {
  const { projectType, businessStatus } = value
  if ((projectType === undefined && businessStatus === undefined) || (projectType === null && businessStatus === null)) {
    return { projectType: null, businessStatus: null }
  }
  if (typeof projectType !== 'string' || !Object.hasOwn(projectTypes, projectType) || typeof businessStatus !== 'string' || !Object.hasOwn(projectStatuses, businessStatus)) throw new Error('Invalid project business state')
  return { projectType: projectType as ProjectType, businessStatus: businessStatus as ProjectBusinessStatus }
}
