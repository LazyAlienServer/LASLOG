<script setup lang="ts">
import { fetchInvitationDetail, issueInvitation, revokeInvitation } from '~/utils/entry'
import type { InvitationIssue, InvitationView } from '~/utils/entry'

const kind = ref<'MEMBER_INVITATION' | 'BASIC_VISITOR'>('MEMBER_INVITATION')
const maximum = ref(1)
const days = ref(7)
const issue = shallowRef<InvitationIssue | null>(null)
const selected = shallowRef<InvitationView | null>(null)
const id = ref('')
const busy = ref(false)
const error = ref('')
const confirmRevoke = ref(false)
const revoked = ref(false)
const canRevoke = computed(
  () =>
    !revoked.value &&
    !!selected.value &&
    selected.value.state !== 'REVOKED' &&
    (selected.value.state === 'ACTIVE' || selected.value.grants.length > 0 || selected.value.memberServers.length > 0),
)
let requestKey: string | null = null
watch([kind, maximum, days], () => {
  requestKey = null
  issue.value = null
})
watch(id, () => {
  selected.value = null
  confirmRevoke.value = false
  revoked.value = false
})

async function create() {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    requestKey ??= crypto.randomUUID()
    issue.value = await issueInvitation(
      kind.value,
      kind.value === 'MEMBER_INVITATION' ? 1 : maximum.value,
      days.value,
      requestKey,
    )
    id.value = issue.value.invitationId
  } catch {
    error.value = '签发未能确认。请先查询或用同一请求重试；重复响应不会再次显示凭据。'
  } finally {
    busy.value = false
  }
}

async function inspect() {
  if (busy.value) return
  busy.value = true
  error.value = ''
  selected.value = null
  confirmRevoke.value = false
  revoked.value = false
  try {
    selected.value = await fetchInvitationDetail(id.value.trim())
  } catch {
    error.value = '无法读取此邀请，请检查引用及当前权限。'
  } finally {
    busy.value = false
  }
}

function newRequest() {
  requestKey = null
  issue.value = null
  error.value = ''
}

async function revoke() {
  const checked = selected.value
  if (!confirmRevoke.value || !checked || !canRevoke.value || busy.value) return
  busy.value = true
  error.value = ''
  confirmRevoke.value = false
  try {
    await revokeInvitation(checked.invitationId)
    revoked.value = true
    selected.value = null
    selected.value = await fetchInvitationDetail(checked.invitationId)
  } catch {
    error.value = revoked.value
      ? '已确认撤销，但无法重新读取邀请状态。'
      : '撤销尚未确认。若邀请已过期或耗尽，只有仍可撤销的待激活权益才会使撤销成功。请重新查询，不会自动重试。'
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <section class="entry-panel" aria-labelledby="invitation-admin-heading" :aria-busy="busy">
    <h3 id="invitation-admin-heading">基础邀请管理</h3>
    <p class="caption">签发与撤销由服务端重新检查平台管理员权限。本节提供无附加权益的成员邀请与基础访客链接；下方单独配置附带服务器权益的成员邀请。</p>
    <form class="entry-form" @submit.prevent="create">
      <label for="invitation-kind">邀请类型</label>
      <select id="invitation-kind" v-model="kind" :disabled="busy">
        <option value="MEMBER_INVITATION">单人成员邀请</option>
        <option value="BASIC_VISITOR">基础访客链接</option>
      </select>
      <label v-if="kind === 'BASIC_VISITOR'" for="invitation-maximum">最多兑换人数（1–1000）</label>
      <input
        v-if="kind === 'BASIC_VISITOR'"
        id="invitation-maximum"
        v-model.number="maximum"
        type="number"
        min="1"
        max="1000"
        required
        :disabled="busy"
      />
      <label for="invitation-days">有效天数（1–30）</label>
      <input id="invitation-days" v-model.number="days" type="number" min="1" max="30" required :disabled="busy" />
      <button class="button secondary" :disabled="busy">签发邀请</button>
    </form>
    <div v-if="issue" class="entry-confirm">
      <p>邀请引用：{{ issue.invitationId }}</p>
      <p v-if="issue.token" class="caption">凭据仅首次显示。请复制后通过可信渠道交付；此页面不会持久保存。</p>
      <label v-if="issue.token" for="issued-token">一次性交付凭据</label>
      <textarea v-if="issue.token" id="issued-token" :value="issue.token" readonly rows="3" />
      <p v-else>该请求已执行，重复响应不提供秘密。若首次响应丢失，可先撤销旧邀请，再显式创建新邀请。</p>
    </div>
    <button v-if="issue" class="button secondary" :disabled="busy" @click="newRequest">明确开始新的签发</button>
    <form class="entry-form" @submit.prevent="inspect">
      <label for="invitation-reference">查询邀请引用</label>
      <input id="invitation-reference" v-model="id" autocomplete="off" :disabled="busy" />
      <button class="button secondary" :disabled="busy || !id.trim()">查询邀请</button>
    </form>
    <div v-if="selected" class="entry-confirm">
      <p>状态：{{ selected.state }} · 剩余名额：{{ selected.remaining }}</p>
      <label v-if="canRevoke" class="checkbox-label">
        <input v-model="confirmRevoke" type="checkbox" :disabled="busy" />确认阻止后续兑换并关闭尚可撤销的待激活权益；不撤回已建立的关系或已激活权益。</label>
      <button v-if="canRevoke" class="button secondary" :disabled="busy || !confirmRevoke" @click="revoke">撤销邀请</button>
    </div>
    <p v-if="revoked" role="status">邀请撤销已确认；原来的耗尽或到期状态可能保留。</p>
    <p v-if="error" role="alert" class="caption">{{ error }}</p>
    <MemberInvitationAdministration />
  </section>
</template>
