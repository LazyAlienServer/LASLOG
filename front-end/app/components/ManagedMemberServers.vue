<script setup lang="ts">
import { fetchMemberEntitlements, fetchMemberServerRecords } from '~/utils/managed-members'
import { fetchCooldown } from '~/utils/extension-cooldown'
import type { CheckedCooldown } from '~/utils/extension-cooldown'
import { protectedLocalTime } from '~/utils/protected-page'

type View = 'entitlements' | 'applications' | 'bans' | 'appeals'
const props = defineProps<{ principalId: string; penalties: boolean; suspended: boolean }>()
const view = ref<View>(props.penalties ? 'bans' : 'entitlements')
const choices = computed(() => props.penalties
  ? [{ key: 'bans' as const, label: '服务器封禁' }, { key: 'appeals' as const, label: '申诉记录' }]
  : [{ key: 'entitlements' as const, label: '当前白名单权益' }, { key: 'applications' as const, label: '白名单申请' }])
const cooldown = shallowRef<CheckedCooldown | null>(null)
const server = ref<string | null>(null)
const error = ref(false)
const busy = ref(false)
let generation = 0

function change(next: View) {
  if (next === view.value) return
  generation++
  busy.value = false
  error.value = false
  cooldown.value = null
  server.value = null
  view.value = next
}

async function inspect(serverId: string, name: string) {
  const request = ++generation
  server.value = name
  busy.value = true
  error.value = false
  cooldown.value = null
  try {
    const result = await fetchCooldown(serverId, props.principalId)
    if (request === generation) cooldown.value = result
  } catch {
    if (request === generation) error.value = true
  } finally {
    if (request === generation) busy.value = false
  }
}

function full(serverId?: string) {
  const query = { principalId: props.principalId, ...(serverId ? { serverId } : {}) }
  if (view.value === 'entitlements') return { path: '/manage/server-entitlements', query }
  if (view.value === 'applications') return { path: '/manage/whitelist', query }
  return { path: '/manage/server-moderation', query: { ...query, tab: view.value } }
}

function records() {
  const selected = view.value
  if (selected === 'entitlements') throw new Error('Wrong record view')
  return fetchMemberServerRecords(props.principalId, selected)
}

onBeforeUnmount(() => { generation++ })
</script>

<template>
  <section class="entry-panel" :aria-label="penalties ? '处罚记录' : '服务器资格'">
    <p v-if="penalties">当前平台访问：<strong>{{ suspended ? '已暂停' : '未暂停' }}</strong>。平台状态不等于服务器封禁；历史平台变更见治理记录。</p>
    <p v-else>此处读取所属服务器当前有权查看的记录。期限是已知白名单来源的期限，不等于当前游戏准入。</p>
    <div class="member-choice">
      <button v-for="choice in choices" :key="choice.key" type="button" class="button secondary" :aria-pressed="view === choice.key" @click="change(choice.key)">{{ choice.label }}</button>
    </div>
    <ManagedMemberWindow v-if="view === 'entitlements'" :load="() => fetchMemberEntitlements(principalId)" empty="当前可见范围没有可用白名单来源。" preview>
      <template #default="{ rows }">
        <ul class="entry-form">
          <li v-for="row in rows" :key="row.serverId">
            <NuxtLink class="text-link" :to="full(row.serverId)" no-prefetch>{{ row.serverName }}</NuxtLink> · {{ row.effectiveUntil ? `记录期限至 ${protectedLocalTime(row.effectiveUntil)}` : '至少一项来源无固定期限' }}
            <button type="button" class="button secondary" @click="inspect(row.serverId, row.serverName)">核对该服申请冷却</button>
          </li>
        </ul>
      </template>
    </ManagedMemberWindow>
    <ManagedMemberWindow v-else :key="view" :load="records" empty="当前可见范围没有此类记录。" preview>
      <template #default="{ rows }">
        <ul class="entry-form">
          <li v-for="row in rows" :key="row.id">
            <NuxtLink class="text-link" :to="full(row.serverId)" no-prefetch>{{ row.serverName }}</NuxtLink> · {{ row.state }}<template v-if="row.renewal"> · 延长已知来源</template> · {{ protectedLocalTime(row.at) }}
            <span v-if="row.expiresAt"> · 期限至 {{ protectedLocalTime(row.expiresAt) }}</span>
            <button v-if="view === 'applications'" type="button" class="button secondary" @click="inspect(row.serverId, row.serverName)">核对该服申请冷却</button>
          </li>
        </ul>
      </template>
    </ManagedMemberWindow>
    <div v-if="server" class="entry-confirm" aria-live="polite">
      <p><strong>{{ server }}</strong> · 该人员的申请冷却</p>
      <p v-if="busy">正在核对该服冷却…</p>
      <p v-else-if="error" role="alert">无法核对这个服务器的当前冷却，不代表没有冷却。</p>
      <p v-else-if="cooldown">{{ cooldown.cooldownUntil ? `当前冷却截至 ${protectedLocalTime(cooldown.cooldownUntil)}` : '未发现该服当前申请冷却' }}</p>
    </div>
    <NuxtLink class="text-link" :to="full()" no-prefetch>前往该人员的完整管理列表</NuxtLink>
  </section>
</template>

<style scoped>
.member-choice {
  display: flex;
  flex-wrap: wrap;
  gap: .5rem;
}

.member-choice .button[aria-pressed="true"] {
  border-color: var(--color-primary);
  font-weight: 600;
}
</style>
