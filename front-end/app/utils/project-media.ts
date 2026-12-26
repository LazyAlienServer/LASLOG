import { ApiFailure, decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { pageInstant } from './protected-page'
import { normalizeServerText } from './servers'
import { decodeReferenceBody } from './resource-references'
import type { ProjectImageOwner, ProjectWorkDocument } from './content-markdown'

const uuid = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/i
const revision = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
export const projectImageBytes = 10_000_000
export const projectDocumentImageBytes = 50_000_000
export type ProjectMediaPurpose = 'description' | 'cover'
export interface ProjectMedia { projectId: string, version: string, ownerSetVersion: string, description: string | null, summary: string | null, coverId: string | null, referenceContent?: true }

function id(value: unknown): string {
  if (typeof value !== 'string' || !uuid.test(value)) throw new Error('Invalid project media reference')
  return value.toLowerCase()
}
const path = (projectId: string) => `/api/v1/projects/${id(projectId)}/media`
const ownerPath = (owner: ProjectImageOwner) => `${path(owner.projectId)}/${owner.purpose}${owner.documentId ? `/${id(owner.documentId)}` : ''}`
export const documentImagePath = (owner: ProjectImageOwner, image: string) => `${ownerPath(owner)}/${id(image)}/content?disposition=inline`
export const projectImagePath = (projectId: string, purpose: ProjectMediaPurpose, image: string) => documentImagePath({ projectId, purpose }, image)
export const projectDescriptionText = (text: string) => normalizeServerText(text, 16_000, false, true)

export function fetchProjectMedia(projectId: string) {
  return requestJson(path(projectId), decodeEnvelope((value, response): ProjectMedia => {
    if (!isRecord(value) || value.projectId !== id(projectId) || !revision(value.version) || !revision(value.ownerSetVersion) || response?.headers.get('ETag') !== `"v${value.version}"`) throw new Error('Invalid stable project media')
    const tracking = value.referenceContent === true
    if (value.referenceContent !== undefined && !tracking
      || (tracking ? value.description !== '' : value.description != null && (typeof value.description !== 'string' || projectDescriptionText(value.description) !== value.description))) throw new Error('Invalid project description')
    if (value.summary != null && typeof value.summary !== 'string') throw new Error('Invalid project summary')
    return { projectId: value.projectId as string, version: value.version, ownerSetVersion: value.ownerSetVersion,
      description: tracking ? null : value.description as string ?? null, summary: value.summary as string ?? null,
      coverId: value.coverId == null ? null : id(value.coverId), ...(tracking && { referenceContent: true }) }
  }))
}
export function fetchProjectDescriptionBody(media: ProjectMedia, author: boolean, signal?: AbortSignal) {
  return requestJson(`${path(media.projectId)}/description?view=${author ? 'author' : 'reader'}`,
    decodeEnvelope((value, response) => decodeReferenceBody(value, response, { version: media.version, author })), { signal })
}

export function fetchProjectMediaAuthority(projectId: string) {
  return requestJson(`${path(projectId)}/authority`, decodeEnvelope((value, response) => {
    if (!isRecord(value) || value.projectId !== id(projectId) || typeof value.canEditDescription !== 'boolean' || typeof value.canEditCover !== 'boolean' || response?.headers.has('ETag')) throw new Error('Invalid project media authority')
    return { description: value.canEditDescription, cover: value.canEditCover }
  }))
}

export function stageProjectImage(projectId: string, purpose: ProjectMediaPurpose, key: string, blob: Blob) {
  return stageImage({ projectId, purpose }, key, blob)
}

export function stageProjectDocumentImage(owner: ProjectWorkDocument, key: string, blob: Blob, tag: string) {
  return stageImage(owner, key, blob, tag)
}

export function fetchDocumentBudget(owner: ProjectImageOwner) {
  return requestJson(`${ownerPath(owner)}/uploads`, decodeEnvelope(value => {
    if (!isRecord(value)) throw new Error('Invalid media budget')
    const { maxImages, usedImages, perImageBytes, totalBytes, usedBytes } = value
    const bytes = (n: unknown): n is number => typeof n === 'number' && Number.isSafeInteger(n) && n >= 0
    if (!bytes(perImageBytes) || !bytes(totalBytes) || !bytes(usedBytes) || !bytes(usedImages)
      || maxImages != null && !bytes(maxImages) || !perImageBytes || perImageBytes > totalBytes || usedBytes > totalBytes) throw new Error('Invalid media budget')
    return { perImageBytes, totalBytes, usedBytes, usedImages, maxImages: maxImages == null ? null : maxImages }
  }))
}

async function stageImage(owner: ProjectImageOwner, key: string, blob: Blob, tag?: string) {
  if (blob.size < 1 || blob.size > projectImageBytes) throw new Error('单张图片不可超过 10 MB。')
  const url = `${ownerPath(owner)}/uploads`
  const decode = decodeEnvelope((value) => {
    if (!isRecord(value) || typeof value.available !== 'boolean' || !value.available && value.imageId != null) throw new Error('Invalid staged image receipt')
    return value.available ? id(value.imageId) : null
  })
  const attempt = id(key)
  const status = () => requestJson(`${url}/${attempt}`, decode)
  const existing = await status()
  if (existing) return existing
  try {
    const uploaded = await requestJson(`${url}?confirmed=true&size=${blob.size}`, decode, {
      method: 'POST', csrf: await fetchProof(), headers: { 'Idempotency-Key': attempt, ...(tag ? { 'If-Match': tag } : {}) }, octetStream: blob,
    })
    if (!uploaded) throw new Error('Missing staged image')
    return uploaded
  } catch (failure) {
    if (failure instanceof ApiFailure && (failure.kind === 'network' || failure.code === 'IDEMPOTENCY_CONFLICT')) {
      const accepted = await status()
      if (accepted) return accepted
    }
    throw failure
  }
}

export async function updateProjectMedia(checked: ProjectMedia, purpose: ProjectMediaPurpose, value: string | null, key: string) {
  const action = purpose === 'cover' ? 'PROJECT_COVER_CHANGED' : 'PROJECT_DESCRIPTION_CHANGED'
  const receipt = decodeEnvelope((value) => {
    if (!isRecord(value) || value.projectId !== checked.projectId || value.targetId !== checked.projectId || value.action !== action || value.outcome !== 'SUCCEEDED' || value.notificationStatus !== 'NOT_REQUIRED' || !pageInstant(value.acceptedAt) || typeof value.repeated !== 'boolean') throw new Error('Invalid project media receipt')
    return id(value.operationId)
  })
  try {
    return await requestJson(`${path(checked.projectId)}/${purpose}`, receipt, {
      method: 'PUT', csrf: await fetchProof(), headers: { 'Idempotency-Key': id(key), 'If-Match': `"v${checked.version}"` },
      body: { managementVersion: checked.version, ownerSetVersion: checked.ownerSetVersion, confirmed: true,
        ...(purpose === 'cover' ? { imageId: value } : { markdown: value }) },
    })
  } catch (failure) {
    if (failure instanceof ApiFailure && (failure.kind === 'network' || failure.kind === 'invalid-response')) {
      try { return await requestJson('/api/v1/me/project-operations/by-key', receipt, { headers: { 'Idempotency-Key': key } }) }
      catch (lookup) {
        if (!(lookup instanceof ApiFailure) || lookup.status !== 404) throw lookup
      }
    }
    throw failure
  }
}
