<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchAdminInvitations, invitationKinds, invitationStates } from '~/utils/admin-history'
import type { AdminInvitation, HistoryPage } from '~/utils/admin-history'
import { protectedLocalTime } from '~/utils/protected-page'

const props = defineProps<{ active: boolean; revision: number }>()
const filters = reactive({ kind: '', issuerPrincipalId: '', state: '', createdFrom: '', createdBefore: '' })
const quick = shallowRef<AdminInvitation | null>(null)
const page = shallowRef<HistoryPage<AdminInvitation> | null>(null)
const filtersAtRead = shallowRef({ ...filters })
const cursors = ref<(string | null)[]>([null])
const currentPage = ref(0)
const busy = ref(false)
const error = ref('')
let generation = 0
let checkedRevision = -1

async function load(index = 0) {
  if (busy.value || !props.active) return
  checkedRevision = props.revision
  if (index === 0) {
    filtersAtRead.value = { ...filters }
    cursors.value = [null]
  }
  const checked = ++generation
  const cursor = cursors.value[index] ?? null
  page.value = null
  error.value = ''
  busy.value = true
  try {
    const result = await fetchAdminInvitations(filtersAtRead.value, cursor)
    if (generation !== checked) return
    page.value = result
    currentPage.value = index
    if (result.nextCursor) cursors.value[index + 1] = result.nextCursor
  } catch (failure) {
    if (generation !== checked) return
    error.value = failure instanceof ApiFailure && failure.status === 403
      ? '当前账号没有管理邀请的权限。'
      : '无法读取邀请。请检查筛选项、当前权限或服务，再从第一页查询。'
  } finally {
    if (generation === checked) busy.value = false
  }
}

watch(filters, () => { generation++; busy.value = false; page.value = null; error.value = ''; quick.value = null })
function refreshIfNeeded() {
  if (props.active && checkedRevision !== props.revision) void load()
  if (!props.active) quick.value = null
}
watch(() => [props.active, props.revision], refreshIfNeeded)
onMounted(refreshIfNeeded)
onBeforeUnmount(() => { generation++ })
</script>

<template>
  <section class="entry-panel" aria-label="邀请历史" :aria-busy="busy">
    <form class="entry-form" @submit.prevent="load()">
      <label for="history-kind">历史类别</label>
      <select id="history-kind" v-model="filters.kind"><option value="">不限</option><option v-for="(label, kind) in invitationKinds" :key="kind" :value="kind">{{ label }}</option></select>
      <label for="history-state">邀请状态</label>
      <select id="history-state" v-model="filters.state"><option value="">不限</option><option v-for="(label, state) in invitationStates" :key="state" :value="state">{{ label }}</option></select>
      <GovernancePersonPicker label="选择签发人（可选）" :selected-id="filters.issuerPrincipalId" :disabled="busy" @selected="filters.issuerPrincipalId = $event.principalId" />
      <button v-if="filters.issuerPrincipalId" type="button" class="button secondary" @click="filters.issuerPrincipalId = ''">清除签发人筛选</button>
      <label for="history-from">创建起点（包含，UTC）</label>
      <input id="history-from" v-model="filters.createdFrom" placeholder="2026-12-01T00:00:00Z" autocomplete="off" />
      <label for="history-before">创建终点（不包含，UTC）</label>
      <input id="history-before" v-model="filters.createdBefore" placeholder="2027-01-01T00:00:00Z" autocomplete="off" />
      <button class="button secondary" :disabled="busy">查询邀请历史</button>
    </form>
    <p v-if="busy" role="status">正在读取邀请历史…</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="page && !page.items.length">当前条件下没有邀请记录。</p>
    <ul v-if="page?.items.length" class="history-rows">
      <li v-for="row in page.items" :key="row.invitationId" class="entry-confirm">
        <h4>{{ invitationKinds[row.kind] }} · {{ invitationStates[row.state] }}</h4>
        <p>{{ row.redeemedCount }} / {{ row.maxRedemptions }} 已兑换 · {{ protectedLocalTime(row.createdAt) }}</p>
        <div class="button-row">
          <button type="button" class="button secondary" @click="quick = row">快速查看</button>
          <NuxtLink class="text-link" :to="{ path: '/admin/invitations', query: { invitation: row.invitationId } }">查看邀请详情</NuxtLink>
        </div>
      </li>
    </ul>
    <div v-if="page && (currentPage || page.nextCursor)" class="button-row">
      <button type="button" class="button secondary" :disabled="!currentPage || busy" @click="load(currentPage - 1)">上一页</button>
      <span>第 {{ currentPage + 1 }} 页</span>
      <button type="button" class="button secondary" :disabled="!page.nextCursor || busy" @click="load(currentPage + 1)">下一页</button>
    </div>
    <CommunityDialog v-if="quick" class="invitation-drawer" title="快速查看邀请" @close="quick = null">
      <InvitationHistorySummary :invitation="quick" />
      <NuxtLink class="text-link" :to="{ path: '/admin/invitations', query: { invitation: quick.invitationId } }" @click="quick = null">打开完整详情</NuxtLink>
    </CommunityDialog>
  </section>
</template>

<style scoped>
.history-rows {
  display: grid;
  gap: 1rem;
  padding: 0;
  list-style: none;
}

.button-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: .75rem;
}

dialog.invitation-drawer {
  position: fixed;
  inset: 0 0 0 auto;
  width: min(100%, 36rem);
  max-height: 100dvh;
  height: 100dvh;
  margin: 0;
  border-radius: 0;
}
</style>
