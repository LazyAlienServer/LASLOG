import { ApiFailure, decodeEnvelope, isRecord, requestJson } from './api'
import type { CsrfProof } from './api'
import { contentId } from './content-likes'
import { fetchDocumentBudget } from './project-media'
import type { ProjectMediaDocument } from './content-markdown'
import type { DraftImage } from './content-draft-store'

export const postImageBytes = 10_000_000
export const postImageLimit = 9

function id(value: unknown): string {
  if (!contentId(value)) throw new Error('Invalid post media identifier')
  return value
}

export function postImageOwner(projectId: string, documentId: string): ProjectMediaDocument {
  return { projectId: id(projectId), purpose: 'post', documentId: id(documentId) }
}

export function reservePostImages(project: string, csrf: CsrfProof) {
  return requestJson(`/api/v1/projects/${id(project)}/media/post/attempts`, decodeEnvelope(value => {
    if (!isRecord(value)) throw new Error('Invalid post image reservation')
    return id(value.postId)
  }), { method: 'POST', body: { confirmed: true }, csrf })
}

export function postImageCapacity(owner: ProjectMediaDocument) {
  return fetchDocumentBudget(owner)
}

export async function stagePostImage(owner: ProjectMediaDocument, image: DraftImage, csrf: CsrfProof, tag?: string) {
  if (owner.purpose !== 'post' || image.blob.size < 1 || image.blob.size > postImageBytes) {
    throw new Error('Invalid post image upload')
  }
  const root = `/api/v1/projects/${id(owner.projectId)}/media/post/${id(owner.documentId)}/uploads`
  const key = id(image.id)
  const read = decodeEnvelope(value => {
    if (!isRecord(value) || typeof value.available !== 'boolean' || !value.available && value.imageId != null) {
      throw new Error('Invalid post image receipt')
    }
    return value.available ? id(value.imageId) : null
  })
  const status = () => requestJson(`${root}/${key}${tag ? '' : '?staged=true'}`, read)
  const existing = await status()
  if (existing) return existing
  try {
    const result = await requestJson(`${root}?confirmed=true&size=${image.blob.size}${tag ? '' : '&staged=true'}`, read, {
      method: 'POST', headers: { 'Idempotency-Key': key, ...(tag ? { 'If-Match': tag } : {}) }, csrf, octetStream: image.blob,
    })
    if (!result) throw new Error('Missing staged post image')
    return result
  } catch (failure) {
    if (failure instanceof ApiFailure && (failure.kind === 'network' || failure.code === 'IDEMPOTENCY_CONFLICT')) {
      const accepted = await status()
      if (accepted) return accepted
    }
    throw failure
  }
}
