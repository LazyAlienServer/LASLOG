import type { InjectionKey } from 'vue'
import { protectedImageUrl, protectedProjectImageUrl } from './content-markdown'
import type { ProjectImageOwner } from './content-markdown'
import { ApiFailure, isRecord } from './api'
import { fetchWorkAuthority, fetchWorkFile } from './works'

export type WorkMediaScope = { principal: string } & ({ workId: string } | (ProjectImageOwner & { thumbnail?: boolean }))
export type WorkMediaResult =
  | { state: 'ready', src: string, animated?: boolean }
  | { state: 'unavailable' }
  | { state: 'retryable', animated?: true }
type Observer = (value: WorkMediaResult) => void
export type ImageViewerEntry = {
  src?: string
  width: number
  height: number
  alt: string
  caption: string
  animated?: boolean
  loadOriginal?: (notify: Observer) => () => void
  authorizeDownload?: () => Promise<string | undefined>
  download?: (notify: Observer) => () => void
}
export const displayedImages: InjectionKey<Map<HTMLElement, ImageViewerEntry>> = Symbol('displayed body images')
type Flight = {
  key: string
  scope: string
  workId?: string
  url: string
  request: string
  mode: 'preview' | 'inline' | 'download'
  observers: Set<Observer>
  controller?: AbortController
  result?: WorkMediaResult
}

const displayable = /^image\/(?:png|jpeg|webp|gif)$/
const unavailable = { state: 'unavailable' } as const
const flights = new Map<string, Flight>()
const pending = new Set<Flight>()
const checkingWork = new Map<string, Promise<void>>()
let running = 0

function finish(flight: Flight, result: WorkMediaResult) {
  flight.result = result
  for (const notify of flight.observers) notify(result)
}

function discard(flight: Flight) {
  pending.delete(flight)
  if (flights.get(flight.key) === flight) flights.delete(flight.key)
  flight.controller?.abort()
  if (flight.result?.state === 'ready') URL.revokeObjectURL(flight.result.src)
}

function revoke(scope: string, url?: string) {
  const revoked = [...flights.values()].filter(other => other.scope === scope && (!url || other.url === url))
  for (const other of revoked) discard(other)
  for (const other of revoked) finish(other, unavailable)
}

function recheckWork(scope: string, workId: string) {
  if (checkingWork.has(scope)) return
  const current = [...flights.values()].filter(other => other.scope === scope)
  if (!current.length) return
  const check = fetchWorkAuthority(workId).then(() => {}, () => {
    // A late answer from a previous view cannot invalidate a newly opened view.
    if (current.some(other => flights.get(other.key) === other)) revoke(scope)
  }).finally(() => checkingWork.delete(scope))
  checkingWork.set(scope, check)
}

async function load(flight: Flight, controller: AbortController) {
  try {
    const response = await fetch(flight.request, {
      credentials: 'same-origin', cache: 'no-store', redirect: 'error', referrerPolicy: 'no-referrer', signal: controller.signal,
    })
    if (controller.signal.aborted) return
    if (response.status === 401 || (response.status === 403 && flight.mode !== 'download')) {
      revoke(flight.scope)
      await response.body?.cancel()
      return
    }
    if ([403, 404, 410].includes(response.status)) {
      // A hidden 404 may concern the whole work or only this file/purpose.
      if (flight.mode !== 'download') revoke(flight.scope, flight.url)
      else finish(flight, unavailable)
      if (flight.workId) recheckWork(flight.scope, flight.workId)
      await response.body?.cancel()
      return
    }
    const media = response.headers.get('content-type')?.split(';', 1)[0]?.trim().toLowerCase() ?? ''
    const download = flight.mode === 'download'
    const animated = response.headers.get('X-Image-Animated') === 'true'
    if (response.status === 503 && flight.mode === 'preview') {
      let error: unknown
      if (media === 'application/json') error = await response.json().catch(() => undefined)
      else await response.body?.cancel()
      const confirmed = isRecord(error) && isRecord(error.error) && error.error.code === 'ANIMATED_PREVIEW_UNAVAILABLE'
      if (!controller.signal.aborted) finish(flight, confirmed ? { state: 'retryable', animated: true } : { state: 'retryable' })
      return
    }
    if (!response.ok || !(download ? media === 'application/octet-stream' : displayable.test(media)) || (flight.mode === 'preview' && media === 'image/gif')) {
      await response.body?.cancel()
      if (!controller.signal.aborted) finish(flight, unavailable)
      return
    }
    const blob = await response.blob()
    if (!controller.signal.aborted) finish(flight, blob.size ? { state: 'ready', src: URL.createObjectURL(blob), animated } : unavailable)
  } catch {
    if (!controller.signal.aborted) finish(flight, unavailable)
  } finally {
    running--
    pump()
  }
}

function pump() {
  for (const flight of pending) {
    if (running === 4) break
    pending.delete(flight)
    const controller = new AbortController()
    flight.controller = controller
    running++
    void load(flight, controller)
  }
}

export async function workImageDownloadName(scope: WorkMediaScope, fileId: string) {
  if (!('workId' in scope)) return
  try {
    const file = await fetchWorkFile(scope.workId, fileId)
    return file.uses.includes('DOWNLOAD_ATTACHMENT') ? file.name : undefined
  } catch (error) {
    if (error instanceof ApiFailure) {
      const identity = `${scope.principal}:${scope.workId}`
      if (error.status === 401) revoke(identity)
      else if (error.status === 403 || error.status === 404 || error.status === 410) recheckWork(identity, scope.workId)
    }
    return undefined
  }
}

export function subscribeWorkMedia(scope: WorkMediaScope, destination: string, mode: Flight['mode'], notify: Observer) {
  const project = 'projectId' in scope
  const url = project ? protectedProjectImageUrl(destination, scope.projectId, scope.purpose, scope.documentId) : protectedImageUrl(destination, scope.workId)
  if (!url || !scope.principal || (project && mode === 'download')) throw new Error('Expected an authorized document image reference')
  const strict = project && scope.purpose === 'cover' && scope.thumbnail
  const request = strict ? url.replace(/\/content\?disposition=inline$/, '/thumbnail') : mode === 'preview' ? `${url}&variant=preview`
    : mode === 'download' ? url.replace('?disposition=inline', '?disposition=attachment&purpose=DOWNLOAD_ATTACHMENT') : url
  const identity = project ? `${scope.principal}:project:${scope.projectId}:${scope.purpose}:${scope.documentId ?? ''}` : `${scope.principal}:${scope.workId}`
  return subscribe(identity, url, request, mode, notify, project ? undefined : scope.workId)
}

export function subscribeInviteeThumbnail(principal: string, url: string, notify: Observer) {
  const match = /^\/api\/v1\/me\/project-invitations\/([0-9a-f-]{36})\/brief\/cover\/(0|[1-9][0-9]{0,18})\/[0-9a-f-]{36}\/thumbnail$/.exec(url)
  if (!principal || !match) throw new Error('Expected an exact pending invitation cover')
  return subscribe(`${principal}:invitation:${match[1]}:${match[2]}`, url, url, 'preview', notify)
}

function subscribe(identity: string, url: string, request: string, mode: Flight['mode'], notify: Observer, workId?: string) {
  const key = `${identity}:${request}`
  let entry = flights.get(key)
  if (!entry) {
    entry = { key, scope: identity, workId, url, request, mode, observers: new Set() }
    flights.set(key, entry)
    pending.add(entry)
  } else if (entry.result?.state === 'retryable') {
    entry.result = undefined
    pending.add(entry)
  }
  const flight = entry
  flight.observers.add(notify)
  if (flight.result) notify(flight.result)
  pump()
  return () => {
    flight.observers.delete(notify)
    if (!flight.observers.size) discard(flight)
  }
}

const visibleCallbacks = new Map<Element, () => void>()
let visibilityObserver: IntersectionObserver | undefined

export function observeWorkMedia(element: Element, visible: () => void) {
  visibilityObserver ??= new IntersectionObserver((changed) => {
    for (const entry of changed) {
      if (!entry.isIntersecting) continue
      const callback = visibleCallbacks.get(entry.target)
      visibleCallbacks.delete(entry.target)
      visibilityObserver!.unobserve(entry.target)
      callback?.()
    }
  }, { rootMargin: '160px 0px' })
  visibleCallbacks.set(element, visible)
  visibilityObserver.observe(element)
  return () => {
    visibleCallbacks.delete(element)
    visibilityObserver?.unobserve(element)
  }
}
