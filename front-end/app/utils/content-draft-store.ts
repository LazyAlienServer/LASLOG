export type DraftKind = 'work' | 'project' | 'project-description' | 'project-post' | 'project-completion' | 'task' | 'task-completion' | 'stage' | 'milestone' | 'announcement' | 'poll'
export type DraftFields = Record<string, string>
export type DraftKey = [principalId: string, kind: DraftKind, resourceId: string]
export interface DraftImage {
  id: string
  name: string
  blob: Blob
  fileId?: string
}
export interface DraftData {
  base: { version: string, fields: DraftFields, updatedAt?: string }
  fields: DraftFields
  images: DraftImage[]
}
interface DraftRow {
  key: DraftKey
  account: string
  generation: string
  expires: number
  activeUntil?: number
  data?: DraftData
}
export interface DraftRead {
  epoch: string | null
  generation: string | null
  data: DraftData | null
  savedAt: number | null
}
type DraftEvent = { key: DraftKey, cloud?: boolean } | { logout: string }
const retention = 30 * 24 * 60 * 60 * 1000
const listeners = new Set<(event: DraftEvent) => void>()
const loggedOut = new Set<string>()
let editors = 0
let channel: BroadcastChannel | undefined
let connection: Promise<IDBDatabase> | undefined

function receive(event: DraftEvent) {
  if ('logout' in event) loggedOut.add(event.logout)
  for (const listener of listeners) listener(event)
}
function broadcast() {
  if (!channel && typeof BroadcastChannel !== 'undefined') {
    channel = new BroadcastChannel('laslog-content-drafts')
    channel.onmessage = ({ data }: MessageEvent<DraftEvent>) => receive(data)
  }
  return channel
}
export function onDraftEvent(listener: (event: DraftEvent) => void) {
  broadcast()
  listeners.add(listener)
  return () => { listeners.delete(listener) }
}
function notify(event: DraftEvent) {
  receive(event)
  broadcast()?.postMessage(event)
}
export function draftLogoutPending(principal: string) { return loggedOut.has(principal) }
export function notifyContentSaved(key: DraftKey) { broadcast()?.postMessage({ key, cloud: true }) }
export function hasOpenContentDraft() { return editors > 0 }
export function trackContentDraft(open: boolean) { editors += open ? 1 : -1 }

function openDrafts() {
  if (connection) return connection
  const { promise, resolve, reject } = Promise.withResolvers<IDBDatabase>()
  connection = promise.catch((error: unknown) => { connection = undefined; throw error })
  try {
    const request = indexedDB.open('laslog-content-drafts', 1)
    request.onupgradeneeded = () => {
      const db = request.result
      const drafts = db.createObjectStore('drafts', { keyPath: 'key' })
      drafts.createIndex('expiry', ['account', 'expires'])
      drafts.createIndex('active', ['account', 'activeUntil'])
      db.createObjectStore('accounts')
    }
    request.onsuccess = () => {
      const db = request.result
      db.onversionchange = () => { db.close(); connection = undefined }
      db.onclose = () => { connection = undefined }
      resolve(db)
    }
    request.onerror = () => reject(request.error)
    request.onblocked = () => {
      request.onsuccess = () => request.result.close()
      reject(new Error('Draft storage is blocked'))
    }
  } catch (error) { reject(error) }
  return connection
}

async function transaction<T>(mode: IDBTransactionMode, action: (drafts: IDBObjectStore, accounts: IDBObjectStore, result: (value: T) => void) => void) {
  const db = await openDrafts()
  const { promise, resolve, reject } = Promise.withResolvers<T>()
  const tx = db.transaction(['drafts', 'accounts'], mode)
  let output: T
  tx.oncomplete = () => resolve(output)
  tx.onabort = () => reject(tx.error)
  action(tx.objectStore('drafts'), tx.objectStore('accounts'), value => { output = value })
  return promise
}
function getDraft(drafts: IDBObjectStore, accounts: IDBObjectStore, key: DraftKey, result: (state: DraftRead) => void) {
  const epoch = accounts.get(key[0])
  const record = drafts.get(key)
  record.onsuccess = () => {
    const row: DraftRow | undefined = record.result
    const data = row && row.expires > Date.now() ? row.data ?? null : null
    result({ epoch: epoch.result ?? null, generation: row?.generation ?? null, data, savedAt: data && row ? row.expires - retention : null })
  }
}
export function readContentDraft(key: DraftKey) {
  return transaction<DraftRead>('readonly', (drafts, accounts, result) => getDraft(drafts, accounts, key, result))
}
export async function writeContentDraft(key: DraftKey, expected: DraftRead, data: DraftData | null) {
  const write = await transaction<{ state: DraftRead, committed: boolean }>('readwrite', (drafts, accounts, result) => {
    getDraft(drafts, accounts, key, (state) => {
      if (loggedOut.has(key[0]) || state.epoch !== expected.epoch || state.generation !== expected.generation) {
        result({ state, committed: false })
        return
      }
      const generation = crypto.randomUUID()
      const savedAt = Date.now()
      const expires = savedAt + retention
      const row: DraftRow = { key, account: key[0], generation, expires, ...(data ? { data, activeUntil: expires } : {}) }
      drafts.put(row)
      result({ state: { ...state, generation, data, savedAt: data ? savedAt : null }, committed: true })
    })
  })
  if (write.committed) notify({ key })
  return write
}
export function activeContentDrafts(principal: string) {
  return transaction<DraftKey[]>('readwrite', (drafts, _accounts, result) => {
    const now = Date.now()
    const expired = drafts.index('expiry').openKeyCursor(IDBKeyRange.bound([principal, 0], [principal, now]))
    expired.onsuccess = () => {
      const row = expired.result
      if (row) { drafts.delete(row.primaryKey); row.continue() }
    }
    const active = drafts.index('active').getAllKeys(IDBKeyRange.bound([principal, now], [principal, Infinity], true))
    active.onsuccess = () => result(active.result as DraftKey[])
  })
}
export async function clearContentDraftsForLogout(principal: string) {
  await transaction<undefined>('readwrite', (drafts, accounts, result) => {
    drafts.delete(IDBKeyRange.bound([principal], [principal, []]))
    accounts.put(crypto.randomUUID(), principal)
    result(undefined)
  })
  notify({ logout: principal })
}
