<script setup lang="ts">
import { decodeEnvelope, isRecord, onSessionInvalidated, requestJson } from '~/utils/api'
import type { BacklinkSource } from '~/utils/resource-references'
import type { ResourceKind } from '~/utils/resource-picker'
import { backlinkKey, backlinkLocation, decodeBacklinkSource } from '~/utils/resource-references'
import { protectedCursor } from '~/utils/protected-page'

const props = defineProps<{ kind: ResourceKind, id: string, revision: string, projectId?: string }>()
const details = useTemplateRef('details')
const items = shallowRef<readonly BacklinkSource[]>()
const session = useSession()
const cursor = ref<string | null>(null)
const error = ref(false)
const pending = ref(false)
const owners = { user: 'profiles', project: 'projects', work: 'works', server: 'servers', announcement: 'announcements', poll: 'polls' } as const
const uuid = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/i
let active: AbortController | undefined

function reset() {
  active?.abort()
  active = undefined
  items.value = undefined
  cursor.value = null
  pending.value = error.value = false
}

async function load(next: string | null = null) {
  if (pending.value || !details.value?.open) return
  const request = new AbortController()
  active = request
  pending.value = true
  error.value = false
  try {
    if (!uuid.test(props.id)) throw new Error('Invalid backlink owner')
    const query = new URLSearchParams()
    if (next) query.set('cursor', next)
    let scope: string
    if (props.kind === 'task' || props.kind === 'stage' || props.kind === 'milestone') {
      if (!props.projectId || !uuid.test(props.projectId)) throw new Error('Invalid project owner')
      scope = `projects/${props.projectId}/${props.kind === 'task' ? 'tasks' : 'progress/stages'}`
      if (props.kind !== 'task') query.set('kind', props.kind)
    } else scope = owners[props.kind]
    const page = await requestJson(`/api/v1/${scope}/${props.id}/referenced-by${query.size ? `?${query}` : ''}`, decodeEnvelope(value => {
      if (!isRecord(value) || !Array.isArray(value.items) || value.items.length > 20) throw new Error('Invalid backlink page')
      return { items: value.items.map(decodeBacklinkSource), next: protectedCursor(value.nextCursor) }
    }), { signal: request.signal })
    if (active !== request) return
    const reachable = new Map((next ? items.value ?? [] : []).map(item => [backlinkKey(item), item]))
    for (const item of page.items) reachable.set(backlinkKey(item), item)
    items.value = Array.from(reachable.values())
    cursor.value = page.next
  } catch {
    if (active === request) { items.value = undefined; cursor.value = null; error.value = true }
  } finally {
    if (active === request) { pending.value = false; active = undefined }
  }
}

const links = computed(() => items.value?.flatMap(value => {
  const route = backlinkLocation(value)
  return route ? [{ value, ...route }] : []
}))

function toggle() {
  if (details.value?.open) void load()
  else reset()
}
function invalidate() {
  reset()
  if (details.value) details.value.open = false
}
watch([() => props.kind, () => props.id, () => props.revision, () => props.projectId,
  () => session.state.value.status === 'authenticated' ? session.state.value.user.sub : null], invalidate, { flush: 'sync' })
const stopSession = onSessionInvalidated(invalidate)
onBeforeUnmount(() => { stopSession(); reset() })
</script>

<template>
  <details ref="details" @toggle="toggle">
    <summary>被引用</summary>
    <p v-if="pending" role="status">正在读取引用…</p>
    <p v-if="error" role="alert">当前无法读取引用。 <button type="button" @click="load()">重试</button></p>
    <p v-else-if="links?.length === 0">没有可显示的引用。</p>
    <ul v-else-if="links?.length">
      <li v-for="{ value, href, label } in links" :key="backlinkKey(value)">{{ label }} · <a :href="href">{{ value.title }}</a></li>
    </ul>
    <button v-if="cursor" type="button" :disabled="pending" @click="load(cursor)">显示更多</button>
  </details>
</template>
