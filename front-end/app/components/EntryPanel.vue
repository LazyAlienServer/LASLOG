<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchEntry, inspectInvitation, redeemInvitation } from '~/utils/entry'
import type { EntryState, InvitationView } from '~/utils/entry'
import { memberConsents } from '~/utils/member-invitation-servers'
import { visitorLabel } from '~/utils/visitor-assignments'

const redeemed = ref(false)
const successTitle = useTemplateRef('successTitle')
const entry = shallowRef<EntryState | null>(null)
const invitation = shallowRef<InvitationView | null>(null)
const token = ref('')
const receiptRef = ref('')
const confirmed = ref(false)
const serverAgreements = ref<Record<string, boolean>>({})
const offers = computed(() => invitation.value?.memberServers ?? [])
const serversReady = computed(() =>
  offers.value.every(
    server =>
      server.usable &&
      serverAgreements.value[server.serverId] &&
      (!server.expiresAt || Date.parse(server.expiresAt) > Date.now()),
  ),
)
const busy = ref(false)
const error = ref('')
const message = ref('')
const session = useSession()
let live = true
const label = computed(() =>
  entry.value?.relationship === 'MEMBER'
    ? '平台成员'
    : entry.value?.relationship === 'VISITOR'
      ? '平台访客'
      : '尚未入站',
)

function resetPreview() {
  invitation.value = null
  confirmed.value = false
  serverAgreements.value = {}
}

function report(failure: unknown) {
  if (!live) return
  const code = failure instanceof ApiFailure ? failure.code : null
  if (code === 'SSO_ACCESS_DENIED' || code === 'SESSION_EXPIRED' || code === 'PLATFORM_ACCESS_SUSPENDED') {
    entry.value = null
    redeemed.value = false
    token.value = ''
    receiptRef.value = ''
    resetPreview()
  }
  error.value =
    code === 'SSO_ACCESS_DENIED'
      ? 'SSO 账号当前无法使用此服务，请重新检查会话。'
      : code === 'SESSION_EXPIRED'
        ? '浏览器会话已结束。请重新登录。'
        : code === 'PLATFORM_ACCESS_SUSPENDED'
          ? 'LAS LOG 平台访问已暂停。'
          : code === 'INVITATION_EXPIRED'
            ? '邀请已过期，请联系签发者获取新的邀请。'
            : code === 'INVITATION_UNAVAILABLE'
              ? '此邀请不可用于当前账号。'
              : ['VERSION_CONFLICT', 'CURRENT_RULES_ACCEPTANCE_REQUIRED', 'PRECONDITION_FAILED'].includes(code ?? '')
                ? '暂时无法确认入站或邀请状态：附加服务器版本或规则已变化，请重新检查邀请并逐服确认；不会自动重试。'
                : code === 'SERVER_BANNED'
                  ? '某附加服务器存在当前封禁，整次邀请未兑换、名额未消耗。请检查本人封禁状态。'
                  : code === 'APPLICATION_ALREADY_PENDING'
                    ? '某附加服务器已有待审申请，不能通过邀请绕过审核；整次邀请未兑换。'
                    : '暂时无法确认入站或邀请状态。如已提交兑换，请先读取本人回执，不会自动再次兑换。'
}

async function readEntry() {
  entry.value = null
  try {
    const result = await fetchEntry()
    if (live) entry.value = result
  } catch (failure) {
    report(failure)
  }
}

async function refresh() {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await readEntry()
  } finally {
    busy.value = false
  }
}

async function inspect() {
  if (busy.value || !token.value.trim()) return
  busy.value = true
  error.value = ''
  message.value = ''
  resetPreview()
  try {
    const result = await inspectInvitation(token.value.trim())
    if (!live) return
    if (result.alreadyRedeemed) {
      token.value = ''
      receiptRef.value = result.invitationId
      message.value = '此账号已兑换过该邀请。请读取本人兑换回执；不会重复兑换。'
    } else invitation.value = result
  } catch (failure) {
    report(failure)
  } finally {
    busy.value = false
  }
}

async function redeem() {
  const checked = invitation.value
  if (
    busy.value ||
    !confirmed.value ||
    !checked ||
    checked.alreadyMember ||
    checked.alreadyRedeemed ||
    checked.state !== 'ACTIVE' ||
    !serversReady.value
  )
    return
  busy.value = true
  error.value = ''
  message.value = ''
  // The checked reference is not the invitation credential; it can be used for read-only recovery if the response is lost.
  receiptRef.value = checked.invitationId
  try {
    const result = await redeemInvitation(
      token.value.trim(),
      checked.invitationId,
      memberConsents(checked.memberServers),
    )
    if (!live) return
    token.value = ''
    if (result.redeemedAt === null) {
      receiptRef.value = ''
      message.value = '此账号已经是成员，未消耗邀请名额，没有新的兑换回执。'
    } else {
      message.value = result.repeated
        ? '先前兑换已确认，未再次消耗名额。'
        : result.relationship === 'MEMBER'
          ? '已确认平台成员关系。'
          : '已确认平台访客关系。'
      if (result.deferredState === 'PENDING') message.value += '附带权益待激活，请单独读取本人兑换回执。'
      else if (result.deferredState === 'CLOSED') message.value += '附带权益已关闭，请读取本人兑换回执查看原因。'
      else if (result.deferredState === 'APPLIED') message.value += '附带权益已激活，原访客来源未转换或覆盖。'
      if (result.entitlementIds.length)
        message.value += ` 独立权益引用：${result.entitlementIds.join('、')}。记录不是游戏准入回执。`
    }
    await readEntry()
    if (live && result.redeemedAt && entry.value?.relationship === result.relationship) {
      redeemed.value = true
      await nextTick()
      successTitle.value?.focus()
    }
  } catch (failure) {
    report(failure)
  } finally {
    resetPreview()
    busy.value = false
  }
}

watch(token, resetPreview, { flush: 'sync' })
watch(
  serverAgreements,
  () => {
    confirmed.value = false
  },
  { deep: true, flush: 'sync' },
)
watch(
  () => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null),
  () => {
    live = false
    redeemed.value = false
    token.value = ''
    receiptRef.value = ''
    entry.value = null
    message.value = ''
    resetPreview()
  },
  { flush: 'sync' },
)
onMounted(refresh)
onBeforeUnmount(() => {
  live = false
  token.value = ''
  resetPreview()
})
</script>

<template>
  <AccessFrame :scene="redeemed ? 'tower' : 'community'">
    <section class="entry-panel admission" aria-labelledby="entry-heading" :aria-busy="busy">
      <template v-if="redeemed">
        <img class="success-mark" src="/brand/success.svg" alt="" width="62" height="62" />
        <h1 id="entry-heading" ref="successTitle" tabindex="-1">{{ entry?.initialization.state === 'READY' ? '入站成功' : '邀请兑换成功' }}</h1>
      </template>
      <h1 v-else id="entry-heading">入站与邀请</h1>
      <p v-if="entry" class="entry-account">
        <span v-if="session.state.value.status === 'authenticated'">{{ session.state.value.user.username }}</span>
        <span class="status-tag">{{ label }}</span> <span v-if="entry.administrator" class="status-tag positive">平台管理员</span>
      </p>
      <p v-else-if="busy" role="status">正在确认当前账号的入站状态。</p>
      <p v-else>入站状态尚未确认。</p>
      <p v-if="entry?.initialization.state === 'PENDING_INITIALIZATION'" class="notice">
        关系已建立，资料待初始化。尚缺：{{ entry.initialization.missing.map(field => field === 'HANDLE' ? 'handle' : 'QQ').join('、') }}。
        <NuxtLink :class="redeemed ? 'button primary' : 'text-link'" to="/me/profile">前往本人资料初始化</NuxtLink>
      </p>
      <p v-else-if="entry?.initialization.state === 'READY'">本人资料已就绪。</p>
      <template v-if="!redeemed">
        <p v-if="entry?.relationship === 'VISITOR'" class="caption">接受成员邀请后，已有访客授权与权益仍保持独立。</p>
        <p v-else-if="entry?.relationship === 'UNENTERED'" class="caption">请先核对邀请和当前 SSO 账号，再确认接受。</p>
        <form class="entry-form" @submit.prevent="inspect">
          <label for="invitation-token">邀请凭据</label>
          <input
            id="invitation-token"
            v-model="token"
            type="text"
            autocomplete="off"
            spellcheck="false"
            :disabled="busy"
            placeholder="粘贴签发者提供的邀请凭据"
          />
          <button class="button access-submit" :disabled="busy || !token.trim()">检查邀请</button>
        </form>
        <div v-if="invitation" class="entry-confirm">
          <p>邀请类型：{{ invitation.kind === 'MEMBER_INVITATION' ? '单人成员邀请' : invitation.kind === 'SCOPED_VISITOR' ? '附带资源授权的访客链接' : '基础访客链接（无附加权限）' }}</p>
          <p>有效至：{{ invitation.expiresAt }} · 剩余名额：{{ invitation.remaining }}</p>
          <p v-if="invitation.alreadyMember">当前已是成员，此成员邀请不会被消耗，不会新建附带权益。</p>
          <template v-else-if="invitation.state === 'ACTIVE'">
            <ul v-if="invitation.grants.length">
              <li
                v-for="grant in invitation.grants"
                :key="`${grant.capability}:${grant.scopeId}`"
              >{{ visitorLabel(grant.capability) }} · {{ grant.capability }} · {{ grant.scopeType }} / {{ grant.scopeId }} · 授权截止 {{ grant.expiresAt ?? '无限期' }}</li>
            </ul>
            <div v-for="server in offers" :key="server.serverId" class="entry-confirm">
              <p>成员邀请附加服务器：{{ server.name ?? '当前不可用' }} · {{ server.serverId }} · 独立权益截止 {{ server.expiresAt ?? '无限期' }}</p>
              <p v-if="!server.usable">此附加服务器或期限当前不可用，不能部分兑换。请联系签发者并重新检查。</p>
              <template v-else>
                <p>当前服务器版本 {{ server.serverRevision }} · 当前规则版本 {{ server.rulesVersion }}</p>
                <p class="member-rules">{{ server.rules }}</p>
                <label class="checkbox-label">
                  <input v-model="serverAgreements[server.serverId]" type="checkbox" :disabled="busy" />我已阅读并接受 {{ server.name }} 当前规则版本 {{ server.rulesVersion }}，明确新增这份独立成员权益。</label>
              </template>
            </div>
            <p v-if="invitation.grants.length || offers.length">附带权益必须整组通过检查。资料尚未就绪时，兑换只建立关系和待激活回执；初始化后服务会重新核验并尝试激活，不会转换或延长旧权益。</p>
            <p class="caption">如需更换 SSO 账号，请先退出当前浏览器会话，再以正确账号登录并重新检查邀请。</p>
            <label class="checkbox-label">
              <input v-model="confirmed" type="checkbox" :disabled="busy" />确认以当前 SSO 账号 {{ session.state.value.status === 'authenticated' ? session.state.value.user.username : '' }} 接受；成功结果不能转移。</label>
            <button class="button primary" :disabled="busy || !confirmed || !serversReady" @click="redeem">确认兑换</button>
          </template>
          <p v-else>当前邀请不可兑换。</p>
        </div>
      </template>
      <p v-if="error" role="alert" class="notice warning">{{ error }}</p>
      <p v-if="message" role="status" class="caption entry-result">{{ message }}</p>
      <div class="actions">
        <NuxtLink v-if="entry?.initialization.state === 'READY'" class="button primary" to="/workspace">进入工作台</NuxtLink>
        <button v-if="redeemed" class="button secondary" :disabled="busy" @click="redeemed = false; message = ''">检查其他邀请</button>
        <button v-else class="button secondary" :disabled="busy" @click="refresh">重新检查入站状态</button>
      </div>
    </section>
    <details class="receipts">
      <summary>查看本人兑换回执与附带权益</summary>
      <InvitationReceiptPanel :latest-reference="receiptRef" />
    </details>
    <template #navigation>
      <NuxtLink to="/me/security">切换账号</NuxtLink>
      <NuxtLink to="/setup">首次主机设置</NuxtLink>
    </template>
  </AccessFrame>
</template>

<style scoped>
.admission {
  border: 0;
  padding: 0;
  margin: 0;
}

.entry-account, .admission .actions {
  display: flex;
  gap: 0.75rem;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  margin-top: 1rem;
}

.admission .entry-form {
  grid-template-columns: minmax(0, 1fr);
  margin-bottom: 0;
}

.admission .entry-form input {
  background: none;
  padding-inline: 0.25rem;
  border-width: 0 0 1px;
  border-radius: 0;
  border-color: var(--color-border-accent);
}

.success-mark {
  display: block;
  margin: 0 auto 1rem;
}

.receipts summary {
  cursor: pointer;
  color: var(--color-primary-hover);
  padding-block: 0.75rem;
  font-size: 0.875rem;
}

.member-rules {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.entry-result { overflow-wrap: anywhere; }
</style>
