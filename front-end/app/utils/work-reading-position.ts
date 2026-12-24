const prefix = 'laslog:work-reading:v1:'
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/
export type WorkReadingPosition = { revision: string, chapter: string | null, offset: number }

export function workReadingKey(principal: string, workId: string) {
  return uuid.test(principal) && uuid.test(workId) ? `${prefix}${principal}:${workId}` : null
}

// Retain only an opaque, work/account-specific match key, never a heading slug or title.
export async function readingChapterKey(key: string, anchor: string) {
  const match = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(`${key}:${anchor}`))
  return Array.from(new Uint8Array(match), byte => byte.toString(16).padStart(2, '0')).join('')
}

export function readWorkPosition(key: string) {
  try {
    const raw = localStorage.getItem(key)
    if (raw === null) return { enabled: false, position: null }
    const value = JSON.parse(raw) as WorkReadingPosition | null
    const position = value && typeof value.offset === 'number' && Number.isSafeInteger(value.offset) && value.offset >= 0
      && typeof value.revision === 'string' && /^\d{1,19}$/.test(value.revision)
      && (value.chapter === null || (typeof value.chapter === 'string' && /^[\da-f]{64}$/.test(value.chapter))) ? value : null
    return { enabled: true, position }
  } catch { return { enabled: false, position: null } }
}

export function writeWorkPosition(key: string, position: WorkReadingPosition | null, enabled: boolean) {
  try {
    if (enabled) localStorage.setItem(key, JSON.stringify(position))
    else localStorage.removeItem(key)
    return true
  } catch { return false }
}

export function clearWorkReadingPositions(principal: string) {
  const owner = `${prefix}${principal}:`
  try {
    for (let i = localStorage.length - 1; i >= 0; i--) {
      const key = localStorage.key(i)
      if (key?.startsWith(owner)) localStorage.removeItem(key)
    }
  } catch { /* Unavailable browser storage cannot prevent logout. */ }
}
