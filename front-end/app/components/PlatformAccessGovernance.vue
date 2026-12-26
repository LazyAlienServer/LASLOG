<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { changePlatformAccess, fetchAccessImpact, impactLabel } from '~/utils/platform-access'
import type { AccessAction, AccessImpact } from '~/utils/platform-access'
import type { ExecutionReference } from '~/utils/game-execution'

const props = defineProps<{ initialTarget?: string }>()
const emit = defineEmits<{ changed: []; execution: [checked: ExecutionReference] }>()
const target = ref(props.initialTarget ?? '')
const action = ref<AccessAction>('SUSPEND')
const preview = shallowRef<AccessImpact | null>(null)
const reason = ref('')
const confirmed = ref(false)
const busy = ref(false)
const error = ref('')
const session = useSession()
let live = true
const lastAdministrator = computed(
  () =>
    preview.value?.target.active &&
    preview.value.action !== 'RESTORE_ACCESS' &&
    preview.value.remainingUsableAdministrators === '0' &&
    preview.value.impacts.length > 0,
)

async function run(work: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await work()
  } catch (failure) {
    if (!live) return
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
    const id = target.value.trim()
    const selected = action.value
    const result = await fetchAccessImpact(id, selected)
    if (
      live &&
      target.value.trim() === id &&
      action.value === selected &&
      result.action === selected &&
      result.target.principalId === id
    )
      preview.value = result
  })
}

async function change() {
  if (!preview.value || !confirmed.value || !reason.value.trim() || lastAdministrator.value) return
  const checked = preview.value
  await run(async () => {
    const result = await changePlatformAccess(checked, reason.value.trim())
    if (!live) return
    emit('execution', { kind: 'PRINCIPAL', reference: checked.target.principalId, initialState: result.executionState })
    preview.value = null
    reason.value = ''
    emit('changed')
  })
}

watch([target, action], () => {
  preview.value = null
  confirmed.value = false
})
watch(reason, () => {
  confirmed.value = false
})
watch(
  () => session.state.value.status,
  status => {
    if (status !== 'authenticated') {
      live = false
      preview.value = null
    }
  },
)
onBeforeUnmount(() => {
  live = false
})
</script>

<template>
  <section class="entry-panel" aria-labelledby="platform-access-heading" :aria-busy="busy">
    <h3 id="platform-access-heading">平台访问与成员治理</h3>
    <p>暂停保留成员、角色与历史；降级结束成员及不允许访客持有的责任，保留资料。先检查完整影响，再明确确认。</p>
    <form class="entry-form" @submit.prevent="inspect">
      <label for="access-target">治理目标的 LAS LOG 主体引用</label>
      <input id="access-target" v-model="target" autocomplete="off" spellcheck="false" :disabled="busy" />
      <label for="access-action">治理动作</label>
      <select id="access-action" v-model="action" :disabled="busy">
        <option value="SUSPEND">暂停平台访问</option>
        <option value="RESTORE_ACCESS">解除平台访问暂停</option>
        <option value="DEMOTE">成员降为访客</option>
      </select>
      <button class="button secondary" :disabled="busy || !target.trim()">检查治理影响</button>
    </form>
    <div v-if="preview" class="entry-confirm">
      <p>已验证目标：{{ preview.target.issuer }} · {{ preview.target.subject }}</p>
      <p>当前：{{ preview.target.member ? '平台成员' : '平台访客' }} · {{ preview.target.suspended ? '访问已暂停' : '访问未暂停' }} · {{ preview.target.active ? '有管理员分配' : '无管理员分配' }}</p>
      <p>平台版本：{{ preview.revision }} · 操作后剩余可用管理员：{{ preview.remainingUsableAdministrators }}</p>
      <ul v-if="preview.impacts.length">
        <li
          v-for="impact in preview.impacts"
          :key="`${impact.domain}:${impact.resourceId}:${impact.effect}`"
        >{{ impactLabel(impact.effect) }} · 所属 {{ impact.domain }} · 资源 {{ impact.resourceId }} · 版本 {{ impact.version }}</li>
      </ul>
      <p v-else>当前没有状态或责任变化；提交仍会检查当前权限和版本。</p>
      <p v-if="action === 'DEMOTE'">降级不会删除资料、创作或历史，也不会隐式删除独立访客授权。重新成为成员需要接受新的成员邀请。</p>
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
    <MemberContactPanel
      v-if="preview?.target.member && !preview.target.suspended"
      :key="preview.target.principalId"
      :target="preview.target.principalId"
      :disabled="busy"
    />
    <p v-if="busy" role="status">正在检查或提交，请等待。</p>
    <p v-if="error" role="alert" class="caption">{{ error }}</p>
  </section>
</template>
