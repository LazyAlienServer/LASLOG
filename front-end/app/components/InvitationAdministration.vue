<script setup lang="ts">
import { issueInvitation } from '~/utils/entry'
import type { InvitationIssue } from '~/utils/entry'

const kind = ref<'MEMBER_INVITATION' | 'BASIC_VISITOR'>('MEMBER_INVITATION')
const attachments = ref(false)
const maximum = ref(1)
const days = ref(7)
const target = ref('')
const issue = shallowRef<InvitationIssue | null>(null)
const busy = ref(false)
const error = ref('')
let requestKey: string | null = null
let live = true

watch([kind, attachments, maximum, days, target], () => {
  requestKey = null
  issue.value = null
  error.value = ''
}, { flush: 'sync' })
watch(kind, () => { attachments.value = false })
onBeforeUnmount(() => { live = false; issue.value = null })

async function create() {
  if (busy.value || issue.value) return
  busy.value = true
  error.value = ''
  try {
    requestKey ??= crypto.randomUUID()
    const result = await issueInvitation(kind.value, kind.value === 'MEMBER_INVITATION' || target.value ? 1 : maximum.value, days.value, requestKey, target.value)
    if (live) issue.value = result
  } catch {
    if (live) error.value = '签发结果未确认。请先查询历史；同一请求的重复响应不会交付邀请码。'
  } finally {
    if (live) busy.value = false
  }
}

function dismiss() {
  issue.value = null
  requestKey = null
}
</script>

<template>
  <section class="entry-panel" aria-label="签发邀请" :aria-busy="busy">
    <div class="entry-form">
      <label for="invitation-kind">邀请身份</label>
      <select id="invitation-kind" v-model="kind" :disabled="busy">
        <option value="MEMBER_INVITATION">正式成员</option>
        <option value="BASIC_VISITOR">访客</option>
      </select>
      <label class="checkbox-label">
        <input v-model="attachments" type="checkbox" :disabled="busy" />{{ kind === 'MEMBER_INVITATION' ? '附带服务器权益' : '附带指定资源的访客授权' }}
      </label>
    </div>
    <MemberInvitationAdministration v-if="attachments && kind === 'MEMBER_INVITATION'" />
    <ScopedInvitationAdministration v-else-if="attachments" />
    <template v-else>
      <form class="entry-form" @submit.prevent="create">
        <GovernancePersonPicker label="指定接收人（可选）" :selected-id="target" :disabled="busy" @selected="target = $event.principalId" />
        <button v-if="target" type="button" class="button secondary" :disabled="busy" @click="target = ''">清除指定接收人</button>
        <template v-if="kind === 'BASIC_VISITOR' && !target">
          <label for="invitation-maximum">最多兑换人数（1–1000）</label>
          <input id="invitation-maximum" v-model.number="maximum" type="number" min="1" max="1000" required :disabled="busy" />
        </template>
        <p v-else>此邀请只接受一名接收人。</p>
        <label for="invitation-days">有效天数（1–30）</label>
        <input id="invitation-days" v-model.number="days" type="number" min="1" max="30" required :disabled="busy" />
        <button class="button primary" :disabled="busy || !!issue">签发邀请</button>
      </form>
      <InvitationIssuedResult v-if="issue" :issue="issue" @dismiss="dismiss" />
      <p v-if="busy" role="status">正在签发邀请…</p>
      <p v-if="error" role="alert">{{ error }}</p>
    </template>
  </section>
</template>
