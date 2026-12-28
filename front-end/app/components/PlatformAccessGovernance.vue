<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { changePlatformAccess, fetchAccessImpact, impactLabel } from '~/utils/platform-access'
import type { AccessAction, AccessImpact } from '~/utils/platform-access'
import type { ExecutionReference } from '~/utils/game-execution'
import type { GovernancePerson } from '~/utils/people'
import { personName } from '~/utils/known-principals'
import type { ImpactItem } from '~/utils/operation-impact'

const props = defineProps<{ person: GovernancePerson; administratorId: string }>()
const emit = defineEmits<{ changed: []; execution: [checked: ExecutionReference] }>()
const action = ref<AccessAction>(props.person.suspended ? 'RESTORE_ACCESS' : 'SUSPEND')
const preview = shallowRef<AccessImpact | null>(null)
const reason = ref('')
const confirmed = ref(false)
const busy = ref(false)
const error = ref('')
const session = useSession()
const lifetime = new AbortController()
const live = () => !lifetime.signal.aborted
const lastAdministrator = computed(
  () =>
    preview.value?.target.active &&
    preview.value.action !== 'RESTORE_ACCESS' &&
    preview.value.remainingUsableAdministrators === '0' &&
    preview.value.impacts.length > 0,
)

const impactItems = computed<ImpactItem[]>(() => {
  if (!preview.value) return []
  const rows: ImpactItem[] = preview.value.impacts.map(row => ({
    key: `${row.domain}:${row.resourceId}:${row.effect}`,
    kind: 'CHANGE',
    label: `${impactLabel(row.effect)} · 所属 ${row.domain} · 资源 ${row.resourceId}`,
    count: null,
  }))
  const preserved = preview.value.action === 'DEMOTE'
    ? '保留资料、创作、历史及独立访客授权；再次成为成员仍需新邀请。'
    : '不变更现有成员关系、角色、资料和历史，也不重建已结束的关系。'
  rows.push({ key: 'preserved', kind: 'PRESERVED', label: preserved, count: null })
  rows.push({ key: 'unknown', kind: 'UNKNOWN', label: '其他独立来源的有效权限和游戏侧实际执行仍需分别确认。', count: null })
  return rows
})

async function run(work: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await work()
  } catch (failure) {
    if (!live()) return
    preview.value = null
    const code = failure instanceof ApiFailure ? failure.code : null
    error.value =
      code === 'RECENT_AUTHENTICATION_REQUIRED'
        ? '请完成当前浏览器的密码重新认证，再检查影响并明确提交。'
        : code === 'VERSION_CONFLICT' || code === 'STATE_CONFLICT'
          ? '平台状态或责任影响已变化，或将失去最后一位可用管理员。请重新检查影响，不会自动重试。'
          : '无法确认治理影响或当前权限。请检查服务与账号后重新查询。'
  } finally {
    busy.value = false
    confirmed.value = false
  }
}

async function inspect() {
  await run(async () => {
    preview.value = null
    const id = props.person.principalId
    const selected = action.value
    const result = await fetchAccessImpact(id, selected)
    if (
      live() &&
      props.person.principalId === id &&
      action.value === selected &&
      result.action === selected &&
      result.target.principalId === id
    )
      preview.value = result
  })
}

async function change() {
  if (!preview.value || preview.value.target.principalId !== props.person.principalId || !confirmed.value || !reason.value.trim() || lastAdministrator.value) return
  const checked = preview.value
  const text = reason.value.trim()
  await run(async () => {
    const current = await fetchAccessImpact(checked.target.principalId, checked.action)
    if (!live() || !confirmed.value || props.person.principalId !== checked.target.principalId
      || action.value !== checked.action || current.action !== checked.action
      || current.target.principalId !== checked.target.principalId || reason.value.trim() !== text) return
    preview.value = current
    if (current.revision !== checked.revision || current.impactDigest !== checked.impactDigest
      || current.remainingUsableAdministrators !== checked.remainingUsableAdministrators) {
      error.value = '治理影响已更新。请阅读当前结果，再明确确认。'
      return
    }
    if (lastAdministrator.value) return
    const result = await changePlatformAccess(checked, text, lifetime.signal)
    if (!live()) return
    emit('execution', { kind: 'PRINCIPAL', reference: checked.target.principalId, initialState: result.executionState })
    preview.value = null
    reason.value = ''
    emit('changed')
  })
}

watch([action, () => props.person.principalId, () => props.person.suspended, () => props.person.relationship], () => {
  preview.value = null
  confirmed.value = false
}, { flush: 'sync' })
watch(reason, () => {
  confirmed.value = false
}, { flush: 'sync' })
watch(
  () => session.state.value.status === 'authenticated' ? session.state.value.user.sub : null,
  () => {
    lifetime.abort()
    preview.value = null
    reason.value = ''
  },
  { flush: 'sync' },
)
onBeforeUnmount(() => lifetime.abort())
</script>

<template>
  <section class="entry-panel" aria-labelledby="platform-access-heading" :aria-busy="busy">
    <h3 id="platform-access-heading">平台访问与成员治理</h3>
    <p>暂停保留成员、角色与历史；降级结束成员及不允许访客持有的责任，保留资料。先检查完整影响，再明确确认。</p>
    <form class="entry-form" @submit.prevent="inspect">
      <p>治理目标：<strong>{{ personName(person) }}</strong><span v-if="person.principalId === administratorId">（本人）</span></p>
      <label for="access-action">治理动作</label>
      <select id="access-action" v-model="action" :disabled="busy">
        <option v-if="!person.suspended" value="SUSPEND">暂停平台访问</option>
        <option v-if="person.suspended" value="RESTORE_ACCESS">解除平台访问暂停</option>
        <option v-if="person.relationship === 'MEMBER'" value="DEMOTE">成员降为访客</option>
      </select>
      <button class="button secondary" :disabled="busy">检查治理影响</button>
    </form>
    <div v-if="preview" class="entry-confirm">
      <p>已验证目标：{{ personName(person) }}</p>
      <p>当前：{{ preview.target.member ? '平台成员' : '平台访客' }} · {{ preview.target.suspended ? '访问已暂停' : '访问未暂停' }} · {{ preview.target.active ? '有管理员分配' : '无管理员分配' }}</p>
      <p>平台版本：{{ preview.revision }} · 操作后剩余可用管理员：{{ preview.remainingUsableAdministrators }}</p>
      <OperationImpact :items="impactItems" />
      <p v-if="lastAdministrator" role="alert">此操作会失去最后一位可用管理员，必须先建立另一位可用管理员。</p>
      <label for="access-reason">治理原因</label>
      <textarea id="access-reason" v-model="reason" maxlength="512" rows="3" :disabled="busy" />
      <label class="checkbox-label">
        <input v-model="confirmed" type="checkbox" :disabled="busy || !!lastAdministrator" />确认以当前账号对上述主体执行所选动作，并理解列出的全部影响。</label>
      <button
        class="button primary"
        :disabled="busy || !confirmed || !reason.trim() || !!lastAdministrator"
        @click="change"
      >明确提交平台治理</button>
    </div>
    <p v-if="busy" role="status">正在检查或提交，请等待。</p>
    <p v-if="error" role="alert" class="caption">{{ error }}</p>
  </section>
</template>
