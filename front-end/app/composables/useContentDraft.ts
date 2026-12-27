import { onBeforeRouteLeave, onBeforeRouteUpdate } from 'vue-router'
import { ApiFailure } from '~/utils/api'
import { activeContentDrafts, draftLogoutPending, notifyContentSaved, onDraftEvent, readContentDraft, trackContentDraft, writeContentDraft } from '~/utils/content-draft-store'
import type { DraftData, DraftFields, DraftImage, DraftKey, DraftKind, DraftRead } from '~/utils/content-draft-store'
import { referencedDraftImages } from '~/utils/draft-images'

const closingWrites = new Map<string, Promise<boolean>>()

export type DraftBase = DraftData['base']
export interface DraftConflict {
  source: 'cloud' | 'tab'
  base: DraftFields
  mine: DraftFields
  latest: DraftFields
  proposal: DraftFields
  overlaps: string[]
  savedAt?: number | null
  latestAt?: string | number | null
}
function equal(left: DraftFields, right: DraftFields) {
  return Object.keys(left).length === Object.keys(right).length && Object.keys(left).every(key => left[key] === right[key])
}
export function compareDraftFields(base: DraftFields, mine: DraftFields, latest: DraftFields, source: DraftConflict['source']): DraftConflict {
  const proposal = { ...latest }
  const overlaps: string[] = []
  for (const key of Object.keys(mine)) {
    if (mine[key] === base[key]) continue
    proposal[key] = mine[key]!
    if (latest[key] !== base[key] && latest[key] !== mine[key]) overlaps.push(key)
  }
  return { source, base, mine, latest, proposal, overlaps }
}

export function useContentDraft(options: {
  key: () => DraftKey | null,
  fields: () => DraftFields,
  apply: (fields: DraftFields) => void,
  readRemote: () => Promise<DraftBase | null>,
  requireReviewOnVersionChange?: boolean,
}) {
  const session = useSession()
  const base = shallowRef<DraftBase | null>(null)
  const images = shallowRef<DraftImage[]>([])
  const conflict = shallowRef<DraftConflict | null>(null)
  const error = ref('')
  const ready = ref(false)
  const opening = ref(false)
  const writing = ref(false)
  const unsynced = computed(() => base.value !== null && !equal(base.value.fields, options.fields()))
  let key: DraftKey | null = null
  let subject: string | null = null
  let saved: DraftRead | null = null
  let cloud: DraftBase | null = null
  let original: DraftFields | null = null
  let otherImages: DraftImage[] = []
  let timer: ReturnType<typeof setTimeout> | undefined
  let revision = 0
  let generation = 0
  let flight: Promise<boolean> | null = null
  let applying = false
  let disposed = false
  let refreshPending = false
  let cloudRefreshPending = false
  let sharedReady = false
  let submission: { expected: DraftRead | null } | null = null
  const foreground = () => !session.resuming.value && document.visibilityState === 'visible'
  const identity = () => session.state.value.status === 'authenticated' ? session.state.value.user.sub : null
  const authorized = () => key !== null && subject !== null && identity() === subject && !draftLogoutPending(key[0])

  function fill(fields: DraftFields, nextImages: DraftImage[]) {
    applying = true
    options.apply(fields)
    images.value = nextImages
    applying = false
  }
  function hide() {
    generation++
    clearTimeout(timer)
    timer = undefined
    ready.value = false; opening.value = false; writing.value = false
    saved = null; cloud = null; original = null; key = null; subject = null; flight = null; submission = null
    refreshPending = false; cloudRefreshPending = false; sharedReady = false
    conflict.value = null; otherImages = []; base.value = null
    fill({}, [])
  }
  function review(remote: DraftBase) {
    cloud = remote
    const originalBase = base.value
    if (!originalBase || conflict.value?.source === 'tab' || originalBase.version === remote.version && equal(originalBase.fields, remote.fields)) return
    const mine = options.fields()
    const versionNeedsReview = options.requireReviewOnVersionChange && originalBase.version !== remote.version
    if (!versionNeedsReview && equal(originalBase.fields, remote.fields) && !equal(mine, remote.fields)) {
      // A representation version can also advance for changes outside these
      // fields (for example, editing a different stage in the project).
      base.value = remote
      conflict.value = null
      schedule()
      return
    }
    if (equal(mine, originalBase.fields) || equal(mine, remote.fields)) {
      base.value = remote; conflict.value = null
      fill(remote.fields, [])
      if (saved?.data) schedule()
      return
    }
    conflict.value = { ...compareDraftFields(originalBase.fields, mine, remote.fields, 'cloud'), savedAt: saved?.savedAt, latestAt: remote.updatedAt }
  }
  async function open(remote: DraftBase) {
    const scope = options.key(), account = identity()
    if (disposed || !scope || !account || draftLogoutPending(scope[0])) return false
    const stamp = ++generation, resume = session.resumeRevision.value
    opening.value = true; error.value = ''; ready.value = false; sharedReady = false
    key = scope; subject = account; cloud = remote; saved = null
    conflict.value = null; otherImages = []; base.value = remote; original = remote.fields
    let restored: DraftRead | null = null
    try {
      await closingWrites.get(JSON.stringify(scope))
      if (stamp !== generation || !authorized()) return false
      restored = await readContentDraft(scope)
    }
    catch { if (stamp === generation) error.value = '无法读取本地草稿。此设备上的修改可能无法保留。' }
    if (disposed || stamp !== generation) return false
    if (!authorized() || resume !== session.resumeRevision.value) { hide(); return false }
    saved = restored
    if (saved?.data) {
      // Older drafts may not contain a field now covered by the same editor.
      // Use its checked value rather than initializing it to empty on restore.
      const { data } = saved
      base.value = { ...data.base, fields: { ...remote.fields, ...data.base.fields } }
      original = { ...base.value.fields, ...data.fields }
      fill(original, data.images)
      review(remote)
    } else fill(remote.fields, [])
    sharedReady = foreground()
    opening.value = false; ready.value = true
    if (saved?.data && !unsynced.value) schedule()
    return true
  }
  async function refreshRemote() {
    if (!authorized()) return null
    const stamp = generation, resume = session.resumeRevision.value
    try {
      const remote = await options.readRemote()
      if (stamp !== generation || resume !== session.resumeRevision.value || !authorized()) return null
      if (!remote) { hide(); error.value = '当前编辑权限已失效。本地草稿不会显示或提交。'; return null }
      review(remote)
      return remote
    } catch (cause) {
      if (stamp === generation && resume === session.resumeRevision.value) {
        if (cause instanceof ApiFailure && [401, 403, 404, 410].includes(cause.status ?? 0)) {
          hide(); error.value = '当前编辑权限已失效。本地草稿不会显示或提交。'
        } else error.value = '暂无法核验云端版本。未提交修改仍可留在此设备；请联网后重新读取。'
      }
      return null
    }
  }
  async function refreshForeground() {
    if (!ready.value || !authorized() || !foreground()) return
    if (submission) { cloudRefreshPending = true; return }
    const resume = session.resumeRevision.value
    if (!await refreshRemote() || !foreground() || session.resumeRevision.value !== resume) return
    sharedReady = true
    await refreshShared(true)
  }
  function acceptShared(next: DraftRead, remoteChecked = false) {
    if (!authorized() || !sharedReady) return
    if (saved && saved.epoch !== next.epoch) { hide(); return }
    const old = saved
    if (old && old.generation === next.generation) return
    saved = next
    const mine = options.fields()
    if (!next.data) {
      if (old?.data && original && equal(mine, original)) {
        if (cloud) { base.value = cloud; fill(cloud.fields, []); original = cloud.fields }
        conflict.value = null; otherImages = []
      }
      if (old?.data && !remoteChecked) void refreshRemote()
      return
    }
    const nextBase = { ...next.data.base, fields: { ...cloud?.fields, ...next.data.base.fields } }
    const nextFields = { ...nextBase.fields, ...next.data.fields }
    if (original && (equal(mine, original) || equal(mine, nextFields))) {
      base.value = nextBase
      original = nextFields
      conflict.value = null; otherImages = []
      fill(nextFields, next.data.images)
      if (cloud) review(cloud)
      return
    }
    conflict.value = { ...compareDraftFields(original ?? nextBase.fields, mine, nextFields, 'tab'), savedAt: old?.savedAt, latestAt: next.savedAt }
    otherImages = next.data.images
  }
  async function refreshShared(remoteChecked = false) {
    const scope = key
    if (!scope || !authorized() || !ready.value || !sharedReady || !foreground()) return
    if (flight || submission) { refreshPending = true; return }
    const stamp = generation, resume = session.resumeRevision.value, before = saved
    try {
      const latest = await readContentDraft(scope)
      if (stamp === generation && resume === session.resumeRevision.value && foreground() && !flight && !submission && saved === before) acceptShared(latest, remoteChecked)
    } catch { if (stamp === generation) error.value = '无法检查其他标签页保存的草稿。' }
  }
  async function persist() {
    const scope = key, currentBase = base.value
    if (!scope || !currentBase || !ready.value || !authorized() || conflict.value?.source === 'tab') return false
    const stamp = generation
    const fields = options.fields()
    const expected = saved
    const local = !equal(fields, currentBase.fields)
    const kept = referencedDraftImages(fields, images.value)
    if (!local && !expected?.data) return true
    if (local && expected?.data && expected.data.base === currentBase && equal(fields, expected.data.fields) && kept.every((image, i) => image === expected.data?.images[i]) && kept.length === expected.data.images.length) return true
    writing.value = true
    try {
      // If the first storage read failed, check again before any write rather than assuming an empty slot.
      if (!expected) {
        acceptShared(await readContentDraft(scope))
        if (stamp !== generation || conflict.value || !equal(fields, options.fields())) return false
      }
      if (!saved || stamp !== generation || !authorized()) return false
      const before = saved
      const result = await writeContentDraft(scope, before, local ? { base: currentBase, fields, images: kept } : null)
      if (stamp !== generation) return false
      if (!result.committed) {
        if (!sharedReady || !foreground()) refreshPending = true
        else acceptShared(result.state)
        return false
      }
      if (submission?.expected === before) submission.expected = result.state
      saved = result.state; original = fields; error.value = ''
      if (equal(fields, options.fields())) images.value = kept
      return true
    } catch (cause) {
      if (stamp === generation) error.value = cause instanceof DOMException && cause.name === 'QuotaExceededError'
        ? '设备空间不足，本次修改未保存至本地。请同步云端或清理设备空间。'
        : '本地保存失败。请勿关闭页面；可手动同步云端或复制修改。'
      return authorized() && !conflict.value
    }
  }
  function flush() {
    clearTimeout(timer)
    timer = undefined
    if (flight) return flight
    const stamp = generation
    const drain = async () => {
      let result: boolean, attempted: number
      do {
        attempted = revision
        clearTimeout(timer)
        timer = undefined
        result = await persist()
      } while (stamp === generation && result && attempted !== revision)
      return stamp === generation && result
    }
    const pending = drain().finally(() => {
      if (flight !== pending) return
      flight = null
      writing.value = timer !== undefined
      if (refreshPending) { refreshPending = false; void refreshShared() }
    })
    flight = pending
    return pending
  }
  function schedule() {
    if (disposed) return
    revision++
    writing.value = true
    clearTimeout(timer)
    timer = setTimeout(() => { void flush() }, 350)
  }
  async function prepareCommit() {
    if (!ready.value || !authorized() || conflict.value) return false
    if (flight) await flight
    if (!await flush() || !ready.value || !authorized() || conflict.value) return false
    submission = { expected: saved }
    return true
  }
  function captureSubmission() {
    const scope = key, expected = submission?.expected
    return async () => {
      // A receipt may be recovered by a replacement editor. Clear only the
      // exact local generation that was used for this command.
      if (!scope || !expected?.data) return
      await writeContentDraft(scope, expected, null)
      notifyContentSaved(scope)
    }
  }
  function finishSubmission() {
    submission = null
    if (cloudRefreshPending) {
      cloudRefreshPending = false; refreshPending = false
      void refreshForeground()
    } else if (refreshPending) { refreshPending = false; void refreshShared() }
  }
  async function markSynced(fields: DraftFields, version: string | null, discard = false) {
    if (!authorized() || !base.value) return
    if (flight) await flight
    const scope = key, expected = discard ? saved : submission?.expected, stamp = generation
    if (!scope || !authorized() || expected === undefined) return
    try {
      if (expected?.data) {
        const result = await writeContentDraft(scope, expected, null)
        if (stamp !== generation) return
        if (!result.committed) { acceptShared(result.state); return }
        saved = result.state
      }
      if (stamp !== generation) return
      if (version === null) { hide(); error.value = ''; return }
      const latest = { fields, version }
      base.value = latest; cloud = latest; original = fields; conflict.value = null
      fill(fields, []); error.value = ''
    } catch { if (stamp === generation) error.value = '云端已确认保存，但无法清理此设备的草稿。' }
    finally {
      finishSubmission()
      if (!discard) notifyContentSaved(scope)
    }
  }
  function resolve(fields: DraftFields) {
    if (!authorized() || !conflict.value) return
    const side = conflict.value.source
    fill(fields, referencedDraftImages(fields, [...images.value, ...otherImages]))
    conflict.value = null; otherImages = []
    if (side === 'cloud' && cloud) base.value = cloud
    if (side === 'tab' && saved?.data) {
      // A sibling's newer base does not acknowledge the version for merged local edits.
      if (!options.requireReviewOnVersionChange || base.value?.version === cloud?.version) {
        base.value = { ...saved.data.base, fields: { ...cloud?.fields, ...saved.data.base.fields } }
      }
      if (cloud) review(cloud)
    }
    schedule()
  }
  async function discard() {
    if (!authorized() || !window.confirm('放弃此设备上的本地修改？云端内容不会改变。')) return
    const remote = await refreshRemote()
    if (remote && ready.value) await markSynced(remote.fields, remote.version, true)
  }
  function hasUnpersisted() {
    if (!ready.value || !authorized() || !base.value) return false
    const fields = options.fields()
    const local = saved?.data
    if (options.requireReviewOnVersionChange && local && local.base.version !== base.value.version) return true
    if (!equal(fields, local ? { ...base.value.fields, ...local.fields } : base.value.fields)) return true
    const current = referencedDraftImages(fields, images.value)
    return current.length !== (local?.images.length ?? 0) || current.some((image, i) => image !== local?.images[i])
  }
  async function confirmLeave() {
    if (!hasUnpersisted() && !flight) return true
    await flush()
    return !hasUnpersisted() || window.confirm('此编辑器中的部分修改未保存到本地。仍要离开吗？')
  }
  async function close() {
    const stamp = generation
    if (await confirmLeave() && stamp === generation) hide()
  }
  onBeforeRouteLeave(confirmLeave)
  onBeforeRouteUpdate(confirmLeave)
  function beforeUnload(event: BeforeUnloadEvent) {
    if (!hasUnpersisted()) return
    event.preventDefault()
    event.returnValue = true
  }
  watch(options.fields, () => { if (!applying && ready.value && authorized()) schedule() }, { flush: 'sync' })
  watch(identity, account => { if (subject && account !== subject) hide() }, { flush: 'sync' })
  watch(session.resuming, paused => { if (paused) sharedReady = false }, { flush: 'sync' })
  watch(session.resumeRevision, () => { void refreshForeground() })
  const stopTracking = watch(ready, trackContentDraft, { flush: 'sync' })
  const stop = onDraftEvent((event) => {
    if ('logout' in event) {
      if (key?.[0] === event.logout) { hide(); session.reset() }
    } else if (key && sharedReady && foreground() && event.key.every((part, i) => part === key?.[i])) {
      if (event.cloud) void refreshForeground()
      else void refreshShared()
    }
  })
  const pageHide = () => {
    if (hasUnpersisted() || flight) void flush()
  }
  onMounted(() => {
    window.addEventListener('pagehide', pageHide)
    window.addEventListener('beforeunload', beforeUnload)
  })
  onBeforeUnmount(() => {
    disposed = true
    if (key && (hasUnpersisted() || flight)) {
      const scope = JSON.stringify(key), pending = flush()
      closingWrites.set(scope, pending)
      void pending.finally(() => { if (closingWrites.get(scope) === pending) closingWrites.delete(scope) })
    }
    stop(); stopTracking(); clearTimeout(timer)
    if (ready.value) trackContentDraft(false)
    window.removeEventListener('pagehide', pageHide)
    window.removeEventListener('beforeunload', beforeUnload)
  })
  return { base, images, conflict, error, ready, opening, writing, unsynced, open, close, hide, flush, prepareCommit, captureSubmission, finishSubmission, markSynced, refreshRemote, review, resolve, discard, authorized, confirmLeave }
}

export function useContentDraftMarks(principal: () => string | null, kind: DraftKind) {
  const session = useSession()
  const ids = shallowRef(new Set<string>())
  let generation = 0
  async function refresh() {
    const stamp = ++generation
    const account = principal()
    ids.value = new Set()
    if (!account || session.state.value.status !== 'authenticated' || draftLogoutPending(account)) return
    try {
      const keys = await activeContentDrafts(account)
      if (stamp === generation) ids.value = new Set(keys.filter(key => key[1] === kind).map(key => key[2]))
    } catch { /* Draft badges are optional when browser storage is unavailable. */ }
  }
  watch([principal, () => session.state.value.status], () => { void refresh() }, { flush: 'sync' })
  const visible = () => { if (document.visibilityState === 'visible') void refresh() }
  const stop = onDraftEvent(event => {
    if ('logout' in event ? event.logout === principal() : event.key[0] === principal() && event.key[1] === kind) void refresh()
  })
  onMounted(() => { void refresh(); document.addEventListener('visibilitychange', visible) })
  onBeforeUnmount(() => { generation++; stop(); document.removeEventListener('visibilitychange', visible) })
  return ids
}
