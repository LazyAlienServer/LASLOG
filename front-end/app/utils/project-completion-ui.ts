import { findProjectCompletionImage, ProjectCompletionLoginMismatch, projectCompletionImageByteLimit, projectCompletionSummaryLimit, uploadProjectCompletionImage } from './project-completion'
import { findProjectCompletionSubmission, submitProjectCompletion } from './project-profile'
import type { ProjectProfileReceipt } from './project-profile'

export interface CompletionInspection {
  projectId: string
  managementVersion: string
  ownerSetVersion: string
  sessionRef: string
}
export interface CompletionSummary {
  summaryMarkdown: string | null
  attemptId?: string
}
export interface StagedCompletionImage {
  attemptId: string
  imageId: string
  destination: string
}
export interface CompletionUpload {
  inspection: CompletionInspection
  key: string
  blob: Blob
  attemptId?: string
}
export type CompletionStatusReceipt = Omit<ProjectProfileReceipt, 'action' | 'notificationStatus'> & {
  action: 'PROJECT_BUSINESS_STATUS_CHANGED'
  notificationStatus: 'INTENT_RECORDED' | 'NOT_REQUIRED'
}
export interface CompletionStatusSubmission {
  inspection: CompletionInspection
  key: string
  businessStatus: 'COMPLETED'
  completion: CompletionSummary
}
export interface ProjectCompletionAuthoring {
  imageByteLimit: number
  summaryLimit: number
  // The real adapter pins the exact login at send and receipt, including after
  // preparing CSRF. An abort is not evidence that the server rolled back.
  isLoginMismatch: (cause: unknown) => boolean
  uploadImage: (original: CompletionUpload, signal: AbortSignal) => Promise<StagedCompletionImage>
  findImage: (original: Omit<CompletionUpload, 'blob'>, signal: AbortSignal) => Promise<StagedCompletionImage | null>
  submit: (original: CompletionStatusSubmission, signal: AbortSignal) => Promise<CompletionStatusReceipt>
  findSubmission: (original: CompletionStatusSubmission, signal: AbortSignal) => Promise<CompletionStatusReceipt | null>
}
export const projectCompletionAuthoring: ProjectCompletionAuthoring = {
  imageByteLimit: projectCompletionImageByteLimit,
  summaryLimit: projectCompletionSummaryLimit,
  isLoginMismatch: cause => cause instanceof ProjectCompletionLoginMismatch,
  uploadImage: uploadProjectCompletionImage,
  findImage: findProjectCompletionImage,
  submit: submitProjectCompletion,
  findSubmission: findProjectCompletionSubmission,
}
