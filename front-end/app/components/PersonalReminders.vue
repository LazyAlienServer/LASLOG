<script setup lang="ts">
import type { EntryState } from '~/utils/entry'
import { fetchServerAccess, serverAccessLabel } from '~/utils/server-rules'

type Access = Awaited<ReturnType<typeof fetchServerAccess>>
const props = defineProps<{ entry: EntryState }>()
const expires = shallowRef<Access['items']>([])
const selected = shallowRef<Access['items'][number] | null>(null)
const observedAt = ref(0)
const loading = ref(false)
const error = ref(false)
let generation = 0
async function refresh() {
  const stamp = ++generation
  selected.value = null
  expires.value = []
  error.value = false
  if (props.entry.initialization.state !== 'READY') return
  loading.value = true
  try {
    const result = await fetchServerAccess()
    if (stamp !== generation) return
    if (props.entry.relationship === 'VISITOR' && !result.qualificationOwnerAvailable) {
      error.value = true
      return
    }
    observedAt.value = Date.parse(result.observedAt)
    expires.value = result.items.filter(row => row.status === 'EXPIRING'
      || (row.status === 'RENEWING' && row.supportedUntil && Date.parse(row.supportedUntil) <= observedAt.value + 30 * 86400000))
  } catch { if (stamp === generation) error.value = true }
  finally { if (stamp === generation) loading.value = false }
}
onMounted(refresh)
onBeforeUnmount(() => { generation++ })
</script>

<template>
  <div class="reminders">
    <div v-if="entry.initialization.state === 'PENDING_INITIALIZATION'" class="reminder">
      <span>完善本人资料后可以使用更多社区功能。</span>
      <NuxtLink class="text-link" to="/me/profile">完善资料</NuxtLink>
    </div>
    <p v-else-if="loading" role="status">正在核对到期时间…</p>
    <p v-else-if="error" role="alert">暂时无法确认到期提醒。<button type="button" @click="refresh">重试</button></p>
    <p v-else-if="!expires.length">当前没有 30 天内到期的白名单提醒。</p>
    <div v-for="row in expires" :key="row.serverId" class="reminder">
      <span>
        {{ row.name }} · 白名单{{ serverAccessLabel('EXPIRING', row.supportedUntil, observedAt).text }}
        <small v-if="row.status === 'RENEWING'">续期待审，原到期日不变</small>
      </span>
      <button type="button" @click="selected = row">{{ row.status === 'RENEWING' ? '查看续期' : '申请续期' }}</button>
    </div>
    <CommunityDialog v-if="selected" :title="selected.name" @close="refresh">
      <ServerRulesPanel :initial-server="selected.serverId" :initial-status="selected.status" />
    </CommunityDialog>
  </div>
</template>

<style scoped>
.reminders {
  margin-block-start: 12px;
  font-size: .9375rem;
}

.reminder {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
  padding-block: 6px;
  overflow-wrap: anywhere;
}
.reminder + .reminder { border-top: 1px solid var(--color-border); }

.reminders button, .reminder a {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  padding: 0;
  border: 0;
  background: none;
  color: var(--color-primary-hover);
  font-size: .875rem;
  flex-shrink: 0;
}

.reminder small {
  display: block;
  color: var(--color-muted);
}
</style>
