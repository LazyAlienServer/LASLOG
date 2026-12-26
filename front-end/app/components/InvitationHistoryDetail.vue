<script setup lang="ts">
import { activationReasons, activationStates, fetchAdminRedemptions } from '~/utils/admin-history'
import { fetchInvitationDetail, revokeInvitation } from '~/utils/entry'
import type { InvitationView } from '~/utils/entry'
import { protectedLocalTime } from '~/utils/protected-page'
import { visitorLabel } from '~/utils/visitor-assignments'

const props = defineProps<{ invitationId: string }>()
const emit = defineEmits<{ revoked: [] }>()
const page = shallowRef<Awaited<ReturnType<typeof fetchAdminRedemptions>> | null>(null)
const terms = shallowRef<InvitationView | null>(null)
const busy = ref(false)
const confirmed = ref(false)
const error = ref('')
const termsError = ref(false)
const revoked = ref(false)
const cursors = ref<(string | null)[]>([null])
const currentPage = ref(0)
let generation = 0

async function load(index = 0) {
  if (busy.value) return
  if (index === 0) cursors.value = [null]
  const checked = ++generation
  const cursor = cursors.value[index] ?? null
  const id = props.invitationId
  page.value = null
  terms.value = null
  error.value = ''
  termsError.value = false
  confirmed.value = false
  busy.value = true
  try {
    const response = await fetchAdminRedemptions(id, cursor)
    if (checked !== generation) return
    page.value = response
    currentPage.value = index
    if (response.nextCursor) cursors.value[index + 1] = response.nextCursor
    if (!response.invitation.hasAttachments) return
    try {
      const configuration = await fetchInvitationDetail(id)
      if (checked === generation) terms.value = configuration
    } catch {
      if (checked === generation) termsError.value = true
    }
  } catch {
    if (checked === generation) error.value = '无法读取邀请详情，请核对引用和权限后重新查询。'
  } finally {
    if (checked === generation) busy.value = false
  }
}

async function revoke() {
  if (busy.value || !confirmed.value || !page.value?.invitation.canRevoke) return
  const checked = ++generation
  busy.value = true
  confirmed.value = false
  error.value = ''
  try {
    await revokeInvitation(props.invitationId)
    if (checked !== generation) return
    revoked.value = true
    emit('revoked')
    busy.value = false
    await load()
  } catch {
    if (checked !== generation) return
    page.value = null
    terms.value = null
    error.value = '未能确认撤销结果。请重新查询，不会自动重试。'
  } finally {
    if (checked === generation) busy.value = false
  }
}

onMounted(() => { void load() })
onBeforeUnmount(() => { generation++ })
</script>

<template>
  <section class="entry-panel" aria-label="邀请详情与兑换记录" :aria-busy="busy">
    <NuxtLink to="/admin/invitations" class="text-link">返回邀请列表</NuxtLink>
    <button type="button" class="button secondary" :disabled="busy" @click="load()">重新检查邀请详情</button>
    <p v-if="busy" role="status">正在读取或处理邀请…</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="revoked" role="status">撤销已确认。已建立的关系和已经激活的独立权益不会撤回。</p>
    <template v-if="page">
      <InvitationHistorySummary :invitation="page.invitation" />
      <section v-if="page.invitation.hasAttachments" aria-label="附带授权配置">
        <h4>附带授权配置</h4>
        <p v-if="termsError" role="alert">原配置无法读取；这不代表附带权益不存在。</p>
        <ul v-if="terms">
          <li v-for="grant in terms.grants" :key="`${grant.capability}:${grant.scopeId}`">{{ visitorLabel(grant.capability) }} · {{ grant.scopeType }} {{ grant.scopeId }} · {{ grant.expiresAt ? protectedLocalTime(grant.expiresAt) : '无限期' }}</li>
          <li v-for="server in terms.memberServers" :key="server.serverId">{{ server.name ?? server.serverId }} · 独立成员权益 · {{ server.expiresAt ? protectedLocalTime(server.expiresAt) : '无限期' }}</li>
        </ul>
      </section>
      <section aria-label="兑换人员">
        <h4>兑换人员与激活结果</h4>
        <p>激活结果是历史事实；查询当前权限请进入对应业务管理。</p>
        <p v-if="!page.items.length">没有兑换记录。</p>
        <ul v-else>
          <li v-for="(row, index) in page.items" :key="`${row.redeemedAt}:${row.recipientPrincipalId ?? index}`" class="entry-confirm">
            <NuxtLink v-if="row.recipientPrincipalId" class="text-link" :to="{ path: '/admin/members', query: { principalId: row.recipientPrincipalId } }">{{ row.recipientHandle ? `@${row.recipientHandle}` : row.recipientPrincipalId }}</NuxtLink>
            <template v-else>人员资料不可显示</template>
            <span> · {{ row.relationship === 'MEMBER' ? '成员' : '访客' }} · {{ protectedLocalTime(row.redeemedAt) }}</span>
            <p>附带权益：{{ activationStates[row.activationState] }}<template v-if="row.activationReason && row.activationReason !== 'APPLIED'"> · {{ activationReasons[row.activationReason] }}</template></p>
            <p v-if="row.activateBefore">激活截止：{{ protectedLocalTime(row.activateBefore) }}</p>
            <p v-if="row.completedAt">处理时间：{{ protectedLocalTime(row.completedAt) }}</p>
          </li>
        </ul>
        <div v-if="currentPage || page.nextCursor" class="button-row">
          <button type="button" class="button secondary" :disabled="!currentPage || busy" @click="load(currentPage - 1)">上一页</button>
          <button type="button" class="button secondary" :disabled="!page.nextCursor || busy" @click="load(currentPage + 1)">下一页</button>
        </div>
      </section>
      <div v-if="page.invitation.canRevoke && !revoked" class="entry-confirm">
        <p>撤销阻止后续兑换，并关闭仍待激活的权益；它不会回收已经建立的关系或已发放的独立权益。</p>
        <label class="checkbox-label"><input v-model="confirmed" type="checkbox" :disabled="busy" />确认撤销这条邀请。</label>
        <button type="button" class="button secondary" :disabled="busy || !confirmed" @click="revoke">撤销邀请</button>
      </div>
    </template>
  </section>
</template>
