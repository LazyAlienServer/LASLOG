import { decodeEnvelope, isRecord, onSessionInvalidated, requestJson } from '~/utils/api'
import { fetchCurrentBrowserSessionRef } from '~/utils/browser-sessions'
import { onDraftEvent } from '~/utils/content-draft-store'
import { contentId } from '~/utils/content-likes'
import { pageInstant } from '~/utils/protected-page'

interface PostSubmission {
  key: string
  body: string
  imageIds: string[]
  stagedPostId?: string
  clearDraft: () => Promise<void>
}

export default defineNuxtPlugin({
  enforce: 'post',
  setup(nuxtApp) {
    const session = nuxtApp.$session
    const submissions = shallowReactive(new Map<string, PostSubmission>())
    const login = shallowRef<{ reference: string, resume: number } | null>(null)
    let subject: string | null = null
    let generation = 0
    function clear() {
      generation++
      login.value = null
      submissions.clear()
    }
    function observe(reference: string | null) {
      if (reference === null) return
      if (login.value?.reference !== reference) clear()
      login.value = { reference, resume: session.resumeRevision.value }
    }
    function current(reference: string) {
      return session.state.value.status === 'authenticated' && !session.resuming.value
        && login.value?.reference === reference && login.value.resume === session.resumeRevision.value
    }
    watch(session.state, state => {
      if (state.status === 'checking') return
      const account = state.status === 'authenticated' ? state.user.sub : null
      if (subject !== account || account === null) clear()
      subject = account
    }, { flush: 'sync', immediate: true })
    watch(session.resumeRevision, async () => {
      if (!submissions.size) return
      const stamp = generation, resume = session.resumeRevision.value
      const reference = await fetchCurrentBrowserSessionRef().catch(() => null)
      if (stamp === generation && resume === session.resumeRevision.value) observe(reference)
    })
    const stopInvalidation = onSessionInvalidated(clear)
    const stopDraftEvents = onDraftEvent(event => { if ('logout' in event && event.logout === subject) clear() })
    nuxtApp.vueApp.onUnmount(() => { clear(); stopInvalidation(); stopDraftEvents() })

    return { provide: { projectPostRecovery: {
      observe,
      get: (reference: string, project: string) => current(reference) ? submissions.get(project) : undefined,
      retain(reference: string, project: string, command: PostSubmission) {
        if (!current(reference) || submissions.has(project)) return false
        submissions.set(project, command)
        return true
      },
      remove(reference: string, project: string, command: PostSubmission) {
        if (login.value?.reference !== reference || submissions.get(project) !== command) return false
        submissions.delete(project)
        return true
      },
      lookup(project: string, command: PostSubmission) {
        return requestJson('/api/v1/me/project-operations/by-key', decodeEnvelope((value, response) => {
          if (!isRecord(value) || response?.headers.has('ETag') || value.projectId !== project || value.action !== 'PROJECT_POST_CREATED'
            || value.outcome !== 'SUCCEEDED' || !contentId(value.operationId) || !contentId(value.targetId) || !pageInstant(value.acceptedAt)
            || value.repeated !== true || value.notificationStatus !== 'NOT_REQUIRED'
            || (command.stagedPostId && value.targetId !== command.stagedPostId)) throw new Error('Wrong project post receipt')
        }), { headers: { 'Idempotency-Key': command.key } })
      },
    } } }
  },
})
