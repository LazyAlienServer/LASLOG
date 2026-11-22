<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchEntry, inspectInvitation, redeemInvitation } from '~/utils/entry'
import type { EntryState } from '~/utils/entry'
import { visitorLabel } from '~/utils/visitor-assignments'
import { memberConsents } from '~/utils/member-invitation-servers'
import { qqPattern } from '~/utils/profile'
const emit = defineEmits<{ state: [value: EntryState | null] }>()
const entry = shallowRef<EntryState | null>(null)
const invitation = shallowRef<Awaited<ReturnType<typeof inspectInvitation>> | null>(null)
const token = ref('')
const qq = ref('')
const qqReady = computed(() => !invitation.value?.qqRequired || qqPattern.test(qq.value))
const confirmed = ref(false)
const serverAgreements = ref<Record<string, boolean>>({})
const needServerConsent = computed(() => !!invitation.value?.memberServers.length && !invitation.value.alreadyMember && !invitation.value.alreadyRedeemed)
const serversReady = computed(() => !needServerConsent.value || invitation.value!.memberServers.every(server => server.usable && serverAgreements.value[server.serverId] && (!server.expiresAt || Date.parse(server.expiresAt) > Date.now())))
const busy = ref(false)
const error = ref('')
const message = ref('')
const session = useSession()
let live = true
const label = computed(() => entry.value?.relationship === 'MEMBER' ? '平台成员' : entry.value?.relationship === 'VISITOR' ? '平台访客' : '尚未入站')
function report(failure: unknown) {
  if (!live) return
  const code = failure instanceof ApiFailure ? failure.code : null
  if (code === 'SSO_ACCESS_DENIED' || code === 'SESSION_EXPIRED' || code === 'PLATFORM_ACCESS_SUSPENDED') {
    entry.value = null
    emit('state', null)
    invitation.value = null
    qq.value = ''
    confirmed.value = false
  }
  error.value = code === 'SSO_ACCESS_DENIED' ? 'SSO 账号当前无法使用此服务，请重新检查会话。'
    : code === 'PLATFORM_ACCESS_SUSPENDED' ? 'LAS LOG 平台访问已暂停。'
      : code === 'INVITATION_EXPIRED' ? '邀请已过期，请联系签发者获取新的邀请。'
        : code === 'INVITATION_UNAVAILABLE' ? '此邀请不可用于当前账号。'
          : code === 'VALIDATION_FAILED' && qq.value ? '无法接受提供的 QQ。请重新检查邀请，按提示输入 5–12 位数字（首位不能为 0）。'
          : ['VERSION_CONFLICT', 'CURRENT_RULES_ACCEPTANCE_REQUIRED'].includes(code ?? '') ? '暂时无法确认入站或邀请状态：附加服务器版本或规则已变化，请重新检查邀请并逐服确认；不会自动重试。'
            : code === 'SERVER_BANNED' ? '某附加服务器存在当前封禁，整次邀请未兑换、名额未消耗。请检查本人封禁状态。'
              : code === 'APPLICATION_ALREADY_PENDING' ? '某附加服务器已有待审申请，不能通过邀请绕过审核；整次邀请未兑换。'
                : '暂时无法确认入站或邀请状态。请检查服务后重试。'
}
async function refresh() {
  if (busy.value) return
  busy.value = true
  error.value = ''
  entry.value = null
  emit('state', null)
  try { const result = await fetchEntry(); if (live) { entry.value = result; emit('state', result) } }
  catch (failure) { report(failure) }
  finally { busy.value = false }
}
async function inspect() {
  if (busy.value) return
  busy.value = true
  error.value = ''
  message.value = ''
  invitation.value = null
  qq.value = ''
  serverAgreements.value = {}
  confirmed.value = false
  try { const result = await inspectInvitation(token.value.trim()); if (live) invitation.value = result }
  catch (failure) { report(failure) }
  finally { busy.value = false }
}
async function redeem() {
  if (busy.value || !confirmed.value || !invitation.value || !serversReady.value || !qqReady.value) return
  busy.value = true
  error.value = ''
  try {
    const result = await redeemInvitation(token.value.trim(), needServerConsent.value ? memberConsents(invitation.value.memberServers) : [], invitation.value.qqRequired ? qq.value : undefined)
    if (!live) return
    message.value = result.repeated ? '已读取先前兑换结果，未再次消耗名额。' : '已确认入站关系。具体业务能力仍按所属服务检查。'
    if (result.entitlementIds.length) message.value += ` 独立权益引用：${result.entitlementIds.join('、')}。原访客来源未转换或覆盖；请在本人权益中检查各来源，记录不是游戏准入回执。`
    token.value = ''
    invitation.value = null
    qq.value = ''
    entry.value = null
    emit('state', null)
    const current = await fetchEntry()
    if (live) { entry.value = current; emit('state', current) }
  }
  catch (failure) { invitation.value = null; report(failure); qq.value = ''; confirmed.value = false }
  finally { busy.value = false }
}
watch(token, () => { invitation.value = null; qq.value = ''; confirmed.value = false; serverAgreements.value = {} }, { flush: 'sync' })
watch(qq, () => { confirmed.value = false }, { flush: 'sync' })
watch(serverAgreements, () => { confirmed.value = false }, { deep: true, flush: 'sync' })
watch(() => session.state.value.status === 'authenticated' ? session.state.value.user.sub : null, () => { live = false; invitation.value = null; token.value = ''; qq.value = ''; confirmed.value = false; serverAgreements.value = {}; entry.value = null; emit('state', null) }, { flush: 'sync' })
onMounted(() => { void refresh() })
onBeforeUnmount(() => { live = false; token.value = ''; qq.value = ''; invitation.value = null })
</script>

<template>
  <section class="entry-panel" aria-labelledby="entry-heading" :aria-busy="busy">
    <h3 id="entry-heading">平台入站</h3>
    <p v-if="entry"><span class="status-tag">{{ label }}</span> <span v-if="entry.administrator" class="status-tag positive">平台管理员</span></p>
    <p v-else-if="busy">正在确认当前账号的入站状态。</p>
    <p v-else>入站状态尚未确认。</p>
    <p class="caption">SSO 登录不自动建立成员关系。需要有效的 LAS LOG 邀请并由你明确接受。</p>
    <form class="entry-form" @submit.prevent="inspect">
      <label for="invitation-token">邀请凭据</label>
      <input id="invitation-token" v-model="token" type="text" autocomplete="off" spellcheck="false" :disabled="busy" placeholder="粘贴签发者提供的邀请凭据" />
      <button class="button secondary" :disabled="busy || !token.trim()">检查邀请</button>
    </form>
    <div v-if="invitation" class="entry-confirm">
      <p>邀请类型：{{ invitation.kind === 'MEMBER_INVITATION' ? '单人成员邀请' : invitation.kind === 'SCOPED_VISITOR' ? '附带资源授权的访客链接' : '基础访客链接（无附加权限）' }}</p>
      <p>有效至：{{ invitation.expiresAt }} · 剩余名额：{{ invitation.remaining }}</p>
      <ul v-if="invitation.grants.length"><li v-for="grant in invitation.grants" :key="`${grant.capability}:${grant.scopeId}`">{{ visitorLabel(grant.capability) }} · {{ grant.capability }} · {{ grant.scopeType }} / {{ grant.scopeId }} · 授权截止 {{ grant.expiresAt ?? '无限期' }}</li></ul>
      <p v-if="invitation.grants.length">快照只添加独立授权，不修改现有成员或角色，也不替代所属资源准入。已接受后重复提交不会续期或恢复后来结束的授权。</p>
      <p v-if="invitation.alreadyRedeemed">此账号已兑换过该邀请，重复提交不会再次延长或消耗名额。</p>
      <p v-if="invitation.alreadyMember">当前已是成员，此成员邀请不会被消耗。</p>
      <div v-if="invitation.qqRequired" class="entry-form">
        <label for="invitation-qq">QQ 号码（成为成员必填）</label>
        <input id="invitation-qq" v-model="qq" inputmode="numeric" autocomplete="off" maxlength="12" required :disabled="busy" :aria-invalid="!!qq && !qqReady" aria-describedby="invitation-qq-help" />
        <p id="invitation-qq-help" class="caption">输入 5–12 位数字，首位不能为 0。QQ 仅本人及授权联络员可查看，仅用于成员联络，不验证号码归属。</p>
      </div>
      <div v-for="server in invitation.memberServers" :key="server.serverId" class="entry-confirm">
        <p>成员邀请附加服务器：{{ server.name ?? '当前不可用' }} · {{ server.serverId }} · 独立权益截止 {{ server.expiresAt ?? '无限期' }}</p>
        <p v-if="!server.usable">此附加服务器或期限当前不可用，不能部分兑换。请联系签发者并重新检查。</p>
        <template v-else><p>当前服务器版本 {{ server.serverRevision }} · 当前规则版本 {{ server.rulesVersion }}</p><p class="member-rules">{{ server.rules }}</p><label v-if="needServerConsent" class="checkbox-label"><input v-model="serverAgreements[server.serverId]" type="checkbox" :disabled="busy" />我已阅读并接受 {{ server.name }} 当前规则版本 {{ server.rulesVersion }}，明确新增这份独立成员权益。</label></template>
      </div>
      <p v-if="invitation.memberServers.length">成员关系、规则接受和全部附加权益同事务提交；封禁、待审申请、规则变化或某服不可用会整体拒绝、不消耗名额。已有来源不覆盖、不续期；已是成员不领取附加权益。</p>
      <p class="caption">如需更换 SSO 账号，请先退出当前浏览器会话，再以正确账号登录并重新检查邀请。</p>
      <label class="checkbox-label"><input v-model="confirmed" type="checkbox" :disabled="busy" />确认以当前 SSO 账号 {{ session.state.value.status === 'authenticated' ? session.state.value.user.username : '' }} 接受；成功结果不能转移。</label>
      <button class="button primary" :disabled="busy || !confirmed || !serversReady || !qqReady" @click="redeem">确认兑换</button>
    </div>
    <p v-if="error" role="alert" class="caption">{{ error }}</p>
    <p v-if="message" role="status" class="caption">{{ message }}</p>
    <button class="button secondary" :disabled="busy" @click="refresh">重新检查入站状态</button>
  </section>
</template>

<style scoped>
.member-rules {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
</style>
