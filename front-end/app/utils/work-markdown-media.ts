import { protectedImageUrl } from './content-markdown'

export type WorkMediaScope = { principal: string, workId: string }
export type WorkMediaResult = { state: 'ready', src: string } | { state: 'unavailable' }
type Observer = (value: WorkMediaResult) => void
type Flight = {
  key: string
  scope: string
  url: string
  request: string
  observers: Set<Observer>
  controller?: AbortController
  result?: WorkMediaResult
}

const displayable = /^image\/(?:png|jpeg|webp|gif)$/
const unavailable = { state: 'unavailable' } as const
const flights = new Map<string, Flight>()
const pending = new Set<Flight>()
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

async function load(flight: Flight, controller: AbortController) {
  try {
    const response = await fetch(flight.request, {
      credentials: 'same-origin', cache: 'no-store', redirect: 'error', referrerPolicy: 'no-referrer', signal: controller.signal,
    })
    if (controller.signal.aborted) return
    if ([401, 403, 404, 410].includes(response.status)) {
      // Explicit denial invalidates already-visible bytes as well as queued and running requests.
      const revoked = [...flights.values()].filter(other => other.scope === flight.scope
        && (response.status === 401 || response.status === 403 || other.url === flight.url))
      for (const other of revoked) discard(other)
      for (const other of revoked) finish(other, unavailable)
      return
    }
    if (!response.ok || !displayable.test(response.headers.get('content-type')?.split(';', 1)[0]?.trim().toLowerCase() ?? '')) {
      await response.body?.cancel()
      if (!controller.signal.aborted) finish(flight, unavailable)
      return
    }
    const blob = await response.blob()
    if (!controller.signal.aborted) finish(flight, blob.size ? { state: 'ready', src: URL.createObjectURL(blob) } : unavailable)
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

export function subscribeWorkMedia(scope: WorkMediaScope, destination: string, original: boolean, notify: Observer) {
  const url = protectedImageUrl(destination, scope.workId)
  if (!url || !scope.principal) throw new Error('Expected an authorized work image reference')
  const request = original ? url : `${url}&variant=preview`
  const identity = `${scope.principal}:${scope.workId}`
  const key = `${identity}:${request}`
  let entry = flights.get(key)
  if (!entry) {
    entry = { key, scope: identity, url, request, observers: new Set() }
    flights.set(key, entry)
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
