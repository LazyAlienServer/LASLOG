<script setup lang="ts">
import { describeWorkError, submitWorkOperation } from '~/utils/works'
import { fetchOwnWorkCredits, fetchWorkCredit, fetchWorkCreditRequest } from '~/utils/works-attribution'
import type { OwnCredit } from '~/utils/works-attribution'
import { useWorkOperation } from '~/utils/works-operation'
import { protectedLocalTime } from '~/utils/protected-page'

type CreditRow = Omit<OwnCredit, 'ownerType'> & { ownerType?: OwnCredit['ownerType'] }
const props = defineProps<{ principal: string, target?: { workId: string, requestId: string } }>()
const emit = defineEmits<{ changed: [] }>()
const inbox = ref(true)
const loading = ref(false)
const rows = shallowRef<CreditRow[] | null>(null)
const next = ref<string | null>(null)
const error = ref('')
const labels = { AUTHOR: '作者', CONTRIBUTOR: '贡献者' }
let generation = 0
onBeforeUnmount(() => { generation++ })
const { busy, blocked, message, problem, unresolved, run, lookup, dismiss } = useWorkOperation(async () => {
  emit('changed')
  await load()
})
async function load(cursor: string | null = null) {
  const stamp = ++generation
  loading.value = true; rows.value = null; next.value = null; error.value = ''
  try {
    if (props.target) {
      const detail = await fetchWorkCreditRequest(props.target.workId, props.target.requestId)
      if (stamp !== generation) return
      if (detail.principalId !== props.principal) throw new Error('Wrong invitation recipient')
      rows.value = detail.state === 'PENDING' && Date.parse(detail.expiresAt) > Date.now()
        ? [{ workId: detail.workId, requestId: detail.requestId, type: detail.type, deadline: detail.expiresAt, attributionId: null, acceptedAt: null }]
        : []
      return
    }
    const result = await fetchOwnWorkCredits(inbox.value, cursor)
    if (stamp === generation) { rows.value = result.items; next.value = result.nextCursor }
  }
  catch (failure) { if (stamp === generation) error.value = describeWorkError(failure) }
  finally { if (stamp === generation) loading.value = false }
}
async function act(row: CreditRow, action: 'ACCEPT' | 'REJECT' | 'WITHDRAW') {
  if (!rows.value?.includes(row) || loading.value || blocked.value) return
  const stamp = generation
  loading.value = true; error.value = ''
  try {
    if (action !== 'WITHDRAW' && row.requestId) {
      const checked = await fetchWorkCreditRequest(row.workId, row.requestId)
      if (stamp !== generation) return
      loading.value = false
      if (checked.principalId !== props.principal || checked.type !== row.type || checked.state !== 'PENDING' || checked.expiresAt !== row.deadline || Date.parse(checked.expiresAt) <= Date.now()) { error.value = '邀请已变更或过期，请重新读取。'; return }
      const authorEditConfirmed = action === 'ACCEPT' && checked.authorEditDisclosed
      const prompt = authorEditConfirmed
        ? `${checked.authorEditFor ? '确认现有作者署名的协作权限？原署名不会改变。' : '确认接受作者署名及协作权限？'}仅在这次项目成员关系仍有效时，可协作编辑这件作品的文字、封面和附件，不允许发布、删除草稿或管理署名。`
        : `确认${action === 'ACCEPT' ? '同意' : '拒绝'}此${labels[row.type]}署名邀请？`
      if (!window.confirm(prompt)) return
      await run({ action: action === 'ACCEPT' ? 'WORK_ATTRIBUTION_ACCEPTED' : 'WORK_ATTRIBUTION_REJECTED', work: row.workId, target: row.requestId }, operation => submitWorkOperation(`/api/v1/works/${row.workId}/attribution-requests/${row.requestId}/response`, 'POST', operation, { requestVersion: checked.revision, decision: action, ...(authorEditConfirmed ? { authorEditConfirmed } : {}) }, checked.revision))
    }
    else if (action === 'WITHDRAW' && row.attributionId) {
      const checked = await fetchWorkCredit(row.workId, row.attributionId)
      if (stamp !== generation) return
      loading.value = false
      if (checked.principalId !== props.principal || checked.type !== row.type) { error.value = '此署名已变更，请重新读取。'; return }
      if (!window.confirm('退出此作品的本人署名？')) return
      await run({ action: 'WORK_ATTRIBUTION_WITHDRAWN', work: row.workId, target: row.attributionId }, operation => submitWorkOperation(`/api/v1/works/${row.workId}/attributions/${row.attributionId}`, 'DELETE', operation, { attributionVersion: checked.revision }, checked.revision))
    }
  }
  catch (failure) { if (stamp === generation) error.value = describeWorkError(failure) }
  finally { if (stamp === generation) loading.value = false }
}
onMounted(() => { void load() })
</script>

<template>
  <WorkspaceCard title="我的署名与邀请" icon="user">
    <p>署名本身不授予项目成员资格。只有同时具备有效项目成员关系且明确接受协作权限的作者可以编辑作品；不可读作品不会在这里展示标题或正文。</p>
    <button v-if="target" class="button secondary" :disabled="loading || blocked" @click="load()">重新检查署名邀请</button>
    <div v-else class="actions">
      <button class="button secondary" :disabled="loading || blocked" @click="inbox = true; load()">查看待回应邀请</button>
      <button class="button secondary" :disabled="loading || blocked" @click="inbox = false; load()">查看当前署名</button>
    </div>
    <p v-if="loading || busy" role="status">正在处理…</p>
    <p v-if="message" role="status">{{ message }}</p>
    <p v-if="error || problem" role="alert">{{ error || problem }}</p>
    <div v-if="unresolved" class="actions"><button class="button secondary" :disabled="busy" @click="lookup">查询原操作</button><button class="button secondary" :disabled="busy" @click="dismiss">结束查证</button></div>
    <p v-if="rows?.length === 0">{{ inbox ? '没有待回应的署名邀请。' : '没有当前署名。' }}</p>
    <ul v-if="rows?.length" class="work-credit-list">
      <li v-for="row in rows" :key="row.requestId ?? row.attributionId ?? row.workId">
        <span v-if="row.ownerType">{{ row.ownerType === 'PERSONAL' ? '个人作品' : '项目作品' }} · </span>{{ labels[row.type] }}
        <NuxtLink class="text-link" :to="`/works/${row.workId}`" :prefetch="false">尝试查看作品</NuxtLink>
        <p v-if="row.deadline">回应截止 {{ protectedLocalTime(row.deadline) }}</p>
        <p v-if="row.acceptedAt">确认于 {{ protectedLocalTime(row.acceptedAt) }}</p>
        <div class="actions">
          <template v-if="row.requestId"><button class="button secondary" :disabled="loading || blocked" @click="act(row, 'ACCEPT')">同意署名</button><button class="button secondary" :disabled="loading || blocked" @click="act(row, 'REJECT')">拒绝邀请</button></template>
          <button v-else class="button secondary" :disabled="loading || blocked" @click="act(row, 'WITHDRAW')">退出署名</button>
        </div>
      </li>
    </ul>
    <button v-if="next" class="button secondary" :disabled="loading || blocked" @click="load(next)">下一页</button>
  </WorkspaceCard>
</template>

<style scoped>
.work-credit-list {
  display: grid;
  gap: .75rem;
  padding-inline-start: 1.4rem;
}
</style>
