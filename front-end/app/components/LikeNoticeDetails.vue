<script setup lang="ts">
import { fetchCurrentBrowserSessionRef } from '~/utils/browser-sessions'
import { fetchLikeNotice } from '~/utils/content-likes'
import type { LikeNoticeKind } from '~/utils/content-likes'

const props = defineProps<{ kind: LikeNoticeKind, eventId: string, login: string }>()
const result = shallowRef<Awaited<ReturnType<typeof fetchLikeNotice>> | null>(null)
const busy = ref(false)
const unavailable = ref(false)
let generation = 0
onBeforeUnmount(() => { generation++ })

async function check() {
  const stamp = ++generation
  result.value = null
  busy.value = true
  unavailable.value = false
  try {
    if (await fetchCurrentBrowserSessionRef() !== props.login || stamp !== generation) throw new Error('Login changed')
    const checked = await fetchLikeNotice(props.kind, props.eventId)
    if (await fetchCurrentBrowserSessionRef() !== props.login || stamp !== generation) throw new Error('Login changed')
    result.value = checked
  } catch {
    if (stamp === generation) unavailable.value = true
  } finally {
    if (stamp === generation) busy.value = false
  }
}
</script>

<template>
  <div class="stack-cards" :aria-busy="busy">
    <div class="actions"><button type="button" class="button secondary" :disabled="busy" @click="check">检查点赞汇总</button></div>
    <p v-if="busy" role="status">正在检查当前访问权限…</p>
    <p v-if="unavailable" role="status">关联内容当前不可用。</p>
    <div v-if="result">
      <p role="status">当前点赞总数：{{ result.currentCount }}。该时段新增且仍有效的点赞：{{ result.windowCount }}。</p>
      <ul v-if="result.recent.length" aria-label="可见的最近点赞人员">
        <li v-for="person in result.recent" :key="person.handle">{{ person.displayName || '@' + person.handle }}</li>
      </ul>
      <div class="actions"><NuxtLink class="button secondary" :to="result.path">查看当前内容</NuxtLink></div>
    </div>
  </div>
</template>
