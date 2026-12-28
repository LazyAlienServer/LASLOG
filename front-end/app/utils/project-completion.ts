import { ApiFailure, decodeEnvelope, isRecord, requestJson } from './api'
import type { CsrfProof, Fetcher } from './api'
import { fetchCurrentBrowserSessionRef } from './browser-sessions'
import { fetchProof } from './csrf'

export const projectCompletionSummaryLimit = 16000
export const projectCompletionImageByteLimit = 10_000_000

export interface ProjectCompletionInspection {
  projectId: string
  managementVersion: string
  ownerSetVersion: string
  sessionRef: string
}

export interface ProjectCompletionUpload {
  inspection: ProjectCompletionInspection
  key: string
  blob: Blob
  attemptId?: string
}

export interface StagedProjectCompletionImage {
  attemptId: string
  imageId: string
  destination: string
}

const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
function id(value: string) {
  if (!uuid.test(value)) throw new Error('Invalid completion identifier')
  return value.toLowerCase()
}

function uploadQuery(original: Omit<ProjectCompletionUpload, 'blob'>, size?: number) {
  const { managementVersion, ownerSetVersion } = original.inspection
  if (![managementVersion, ownerSetVersion].every(v => /^(0|[1-9][0-9]{0,18})$/.test(v) && BigInt(v) <= 9223372036854775807n)) {
    throw new Error('Invalid completion inspection')
  }
  const query = new URLSearchParams({ managementVersion, ownerSetVersion })
  if (original.attemptId !== undefined) query.set('attemptId', id(original.attemptId))
  if (size !== undefined) {
    query.set('confirmed', 'true')
    query.set('size', String(size))
  }
  return query
}

function uploadResult(value: unknown, original: Omit<ProjectCompletionUpload, 'blob'>): StagedProjectCompletionImage | null {
  if (!isRecord(value) || typeof value.available !== 'boolean') throw new Error('Invalid completion upload receipt')
  const attemptId = typeof value.attemptId === 'string' ? id(value.attemptId) : null
  if ((attemptId === null && value.attemptId !== null) || (original.attemptId !== undefined && id(original.attemptId) !== attemptId)) {
    throw new Error('Mismatched completion upload attempt')
  }
  if (!value.available && value.imageId === null) return null
  if (!value.available || attemptId === null || typeof value.imageId !== 'string') throw new Error('Invalid completion image identity')
  const imageId = id(value.imageId)
  return {
    attemptId,
    imageId,
    destination: `/api/v1/projects/${id(original.inspection.projectId)}/media/completion/${attemptId}/${imageId}/content?disposition=inline`,
  }
}

export function uploadProjectCompletionImage(original: ProjectCompletionUpload, signal: AbortSignal) {
  const { inspection, key, blob } = original
  if (blob.size < 1 || blob.size > projectCompletionImageByteLimit) throw new Error('Invalid completion image size')
  return projectCompletionWrite(inspection.sessionRef, signal, (csrf, fetcher) => requestJson(
    `/api/v1/projects/${id(inspection.projectId)}/completions/uploads?${uploadQuery(original, blob.size)}`,
    decodeEnvelope((value) => {
      const staged = uploadResult(value, original)
      if (staged === null) throw new Error('Missing staged completion image')
      return staged
    }),
    { method: 'POST', csrf, octetStream: blob, headers: { 'Idempotency-Key': id(key), 'If-Match': `"v${inspection.managementVersion}"` } }, fetcher,
  ))
}

export function findProjectCompletionImage(original: Omit<ProjectCompletionUpload, 'blob'>, signal: AbortSignal) {
  const { inspection, key } = original
  return projectCompletionLookup(inspection.sessionRef, signal, fetcher => requestJson(
    `/api/v1/projects/${id(inspection.projectId)}/completions/uploads/${id(key)}?${uploadQuery(original)}`,
    decodeEnvelope(value => uploadResult(value, original)),
    { headers: { 'If-Match': `"v${inspection.managementVersion}"` } }, fetcher,
  ))
}

export class ProjectCompletionLoginMismatch extends Error {
  constructor() {
    super('The inspected browser login is no longer current')
    this.name = 'ProjectCompletionLoginMismatch'
  }
}

export function projectCompletionFetcher(signal?: AbortSignal): Fetcher | undefined {
  return signal && ((input, init) => fetch(input, {
    ...init,
    signal: init.signal ? AbortSignal.any([signal, init.signal]) : signal,
  }))
}

async function requireExactLogin(sessionRef: string, signal: AbortSignal) {
  signal.throwIfAborted()
  let current: string
  try {
    current = await fetchCurrentBrowserSessionRef()
  }
  catch (failure) {
    signal.throwIfAborted()
    if (failure instanceof ApiFailure && failure.status === 401) throw new ProjectCompletionLoginMismatch()
    throw failure
  }
  signal.throwIfAborted()
  if (current !== sessionRef) throw new ProjectCompletionLoginMismatch()
}

export async function projectCompletionWrite<T>(
  sessionRef: string,
  signal: AbortSignal,
  send: (proof: CsrfProof, fetcher: Fetcher | undefined) => Promise<T>,
): Promise<T> {
  signal.throwIfAborted()
  const fetcher = projectCompletionFetcher(signal)
  const proof = await fetchProof(fetcher)
  await requireExactLogin(sessionRef, signal)
  signal.throwIfAborted()
  const result = await send(proof, fetcher)
  await requireExactLogin(sessionRef, signal)
  return result
}

export async function projectCompletionLookup<T>(
  sessionRef: string,
  signal: AbortSignal,
  read: (fetcher: Fetcher | undefined) => Promise<T>,
): Promise<T> {
  await requireExactLogin(sessionRef, signal)
  const result = await read(projectCompletionFetcher(signal))
  await requireExactLogin(sessionRef, signal)
  signal.throwIfAborted()
  return result
}
