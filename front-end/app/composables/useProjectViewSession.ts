interface ProjectViewSession {
  path: string | null
  subject: string | null
  reference: string | null
  generation: number
  revision: number
}

// Client-only continuity evidence for retained views. Never stored in history or storage.
export function useProjectViewSession() {
  return useState<ProjectViewSession>('project-view-session', () => ({
    path: null, subject: null, reference: null, generation: 0, revision: 0,
  }))
}

export function useKeptSessionViewKey() {
  const view = useProjectViewSession()
  const { state } = useSession()
  return computed(() => `${state.value.status === 'authenticated' ? state.value.user.sub : ''}:${view.value.revision}`)
}
