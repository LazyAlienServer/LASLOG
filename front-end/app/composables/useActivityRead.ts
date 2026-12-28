export function useActivityRead<T>(request: (signal: AbortSignal) => Promise<T> | undefined) {
  const { state, refresh } = useListQuery(request)
  return { state, retry: refresh }
}
