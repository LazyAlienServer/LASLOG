<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchCurrentBrowserSessionRef } from '~/utils/browser-sessions'
import { fetchProof } from '~/utils/csrf'
import { fetchLikers, setLike } from '~/utils/content-likes'
import type { LikeState, LikeTarget, Liker } from '~/utils/content-likes'

const props = defineProps<{ target: LikeTarget, state: LikeState, sessionRef: string | null }>()
const emit = defineEmits<{ invalidated: [] }>()
const value = shallowRef<LikeState | null>(props.state)
const busy = ref(false)
const people = shallowRef<Liker[] | null>(null)
const next = ref<string | null>(null)
const error = ref('')
const peopleId = useId()
let generation = 0

function reset() {
  generation++
  value.value = props.state
  busy.value = false
  people.value = null
  next.value = null
  error.value = ''
}
watch(() => [props.target.kind, props.target.id, props.sessionRef, props.state], reset, { flush: 'sync' })
onBeforeUnmount(() => { generation++ })

async function run(work: (active: () => boolean, expected: string) => Promise<void>) {
  if (busy.value || !props.sessionRef) return
  const expected = props.sessionRef
  const stamp = generation
  const active = () => generation === stamp
  busy.value = true
  error.value = ''
  try {
    await work(active, expected)
  } catch (failure) {
    if (active()) {
      people.value = null
      next.value = null
      error.value = '未能确认当前点赞状态，请重新读取。'
      if (failure instanceof ApiFailure && (failure.status === 403 || failure.status === 404)) {
        value.value = null
        emit('invalidated')
      }
    }
  } finally {
    if (active()) busy.value = false
  }
}

function toggle() {
  if (!value.value?.canLike) return
  const desired = !value.value.likedByMe
  void run(async (active, expected) => {
    const proof = await fetchProof()
    if (await fetchCurrentBrowserSessionRef() !== expected) {
      if (active()) emit('invalidated')
      return
    }
    if (!active()) return
    const result = await setLike(props.target, desired, proof)
    if (active()) {
      value.value = result
      people.value = null
      next.value = null
    }
  })
}

function loadPeople(cursor: string | null = null) {
  if (!value.value?.canSeePeople) return
  if (cursor === null && people.value !== null) { people.value = null; next.value = null; return }
  void run(async (active, expected) => {
    if (await fetchCurrentBrowserSessionRef() !== expected) {
      if (active()) emit('invalidated')
      return
    }
    if (!active()) return
    const result = await fetchLikers(props.target, cursor)
    if (active()) {
      const prior = cursor !== null ? people.value ?? [] : []
      const seen = new Set(prior.map(person => person.principalId))
      people.value = [...prior, ...result.items.filter(person => !seen.has(person.principalId))]
      next.value = result.nextCursor
    }
  })
}
</script>

<template>
  <div class="content-likes" :aria-busy="busy">
    <div v-if="value" class="actions">
      <button v-if="value.canLike && sessionRef" class="button secondary" type="button" :aria-pressed="value.likedByMe" :disabled="busy" @click="toggle()">
        <AppIcon name="heart" :size="18" /> {{ value.likedByMe ? '已点赞' : '点赞' }}
      </button>
      <button v-if="value.canSeePeople && sessionRef" class="button secondary" type="button" :aria-expanded="people !== null" :aria-controls="peopleId" :disabled="busy" @click="loadPeople()">{{ value.count }} 个赞 · 点赞人员</button>
      <span v-else class="caption">{{ value.count }} 个赞</span>
    </div>
    <div v-if="people" :id="peopleId" class="liker-list">
      <ul v-if="people.length">
        <li v-for="person in people" :key="person.principalId">{{ person.displayName ?? '@' + person.handle }}<span v-if="person.displayName"> · @{{ person.handle }}</span></li>
      </ul>
      <p v-else>没有可显示的点赞人员。</p>
      <button v-if="next" class="button secondary" type="button" :disabled="busy" @click="loadPeople(next)">更多点赞人员</button>
    </div>
    <p v-if="busy" role="status">正在检查点赞…</p>
    <p v-if="value?.canSeePeople && !sessionRef" class="caption">未确认当前登录的点赞操作权限。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </div>
</template>

<style scoped>
.content-likes button { min-height: 44px; }

.content-likes button[aria-pressed='true'] { color: var(--color-primary-hover); }

.liker-list { overflow-wrap: anywhere; }
</style>
