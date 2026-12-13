<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { issueMemberServerInvitation } from '~/utils/entry'
import type { InvitationIssue } from '~/utils/entry'
import { fetchManagedServers, fetchServer, normalizeServerText } from '~/utils/servers'
import type { ManagedServers, ServerDetail } from '~/utils/servers'
import { validateMemberGrants } from '~/utils/member-invitation-servers'

const session = useSession()
const managed = shallowRef<ManagedServers | null>(null)
const rows = ref<{ serverId: string; expiresAt: string; checked: ServerDetail | null }[]>([])
const days = ref(7)
const target = ref('')
const reason = ref('')
const confirmed = ref(false)
const result = shallowRef<InvitationIssue | null>(null)
const busy = ref(false)
const error = ref('')
let live = true
let generation = 0
let key: string | null = null
const grants = computed(() =>
  rows.value.map(row => ({
    serverId: row.serverId,
    expiresAt: row.expiresAt || null,
    expectedServerRevision: row.checked?.revision ?? '',
  })),
)
const valid = computed(() => {
  try {
    validateMemberGrants(grants.value)
    normalizeServerText(reason.value, 512, true, false)
    return (
      managed.value?.platformAdministrator === true &&
      rows.value.every(
        row => row.checked?.serverId === row.serverId && row.checked.state === 'ACTIVE' && !!row.checked.rules,
      ) &&
      reason.value.length <= 512 &&
      Number.isInteger(days.value) &&
      days.value >= 1 &&
      days.value <= 30 &&
      (!target.value || /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(target.value))
    )
  } catch {
    return false
  }
})

function invalidate() {
  generation++
  confirmed.value = false
  key = null
  result.value = null
}

function failure(value: unknown) {
  invalidate()
  rows.value.forEach(row => (row.checked = null))
  const code = value instanceof ApiFailure ? value.code : null
  error.value =
    code === 'RECENT_AUTHENTICATION_REQUIRED'
      ? '附带权益的成员邀请签发需要当前登录最近15分钟密码证据。认证返回后重新检查服务器并明确签发，不会自动执行。'
      : '成员邀请签发或服务器版本无法确认。请重新检查服务器、期限与权限；不会自动重试。'
}

async function load() {
  if (busy.value) return
  invalidate()
  managed.value = null
  busy.value = true
  error.value = ''
  const current = generation
  try {
    const response = await fetchManagedServers()
    if (live && current === generation) {
      if (!response.platformAdministrator) throw new Error('Platform administrator required')
      managed.value = response
    }
  } catch (value) {
    if (live && current === generation) failure(value)
  } finally {
    if (live) busy.value = false
  }
}

async function inspect(index: number) {
  const row = rows.value[index]
  if (busy.value || !row?.serverId || !managed.value?.items.some(item => item.serverId === row.serverId)) return
  invalidate()
  row.checked = null
  const current = generation
  const server = row.serverId
  busy.value = true
  error.value = ''
  try {
    const checked = await fetchServer(server)
    if (live && current === generation && rows.value[index]?.serverId === server) {
      if (checked.state !== 'ACTIVE' || !checked.rules) throw new Error('Active published rules required')
      rows.value[index]!.checked = checked
    }
  } catch (value) {
    if (live && current === generation) failure(value)
  } finally {
    if (live) busy.value = false
  }
}

async function issue() {
  if (busy.value || !valid.value || !confirmed.value) return
  const current = generation
  busy.value = true
  error.value = ''
  key ??= crypto.randomUUID()
  try {
    const response = await issueMemberServerInvitation(days.value, grants.value, reason.value, target.value, key)
    if (live && current === generation) result.value = response
  } catch (value) {
    if (live && current === generation) failure(value)
  } finally {
    if (live) {
      busy.value = false
      confirmed.value = false
    }
  }
}

watch(
  [days, target, reason, grants],
  () => {
    confirmed.value = false
    result.value = null
    key = null
  },
  { deep: true, flush: 'sync' },
)
watch(
  () => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null),
  () => {
    live = false
    invalidate()
    managed.value = null
    rows.value = []
    reason.value = ''
    target.value = ''
  },
)
onBeforeUnmount(() => {
  live = false
  invalidate()
  rows.value = []
  reason.value = ''
  target.value = ''
})
</script>

<template>
  <section class="entry-panel member-invitation" aria-labelledby="member-server-invitation-heading" :aria-busy="busy">
    <h4 id="member-server-invitation-heading">附带服务器权益的成员邀请</h4>
    <p>仅平台管理员、签发需发起登录最近15分钟密码。单人单次邀请可附带1–10服；每服新增独立成员来源，不覆盖已有访客来源。接收者须逐服确认当前规则，整体成功才建立成员并消耗名额。</p>
    <button class="button secondary" :disabled="busy" @click="load">读取可附加的受管服务器</button>
    <form v-if="managed" class="entry-form" @submit.prevent="issue">
      <fieldset v-for="(row, index) in rows" :key="index" class="entry-confirm">
        <legend>附加成员服务器 {{ index + 1 }}</legend>
        <label :for="`member-server-${index}`">附加服务器 {{ index + 1 }}</label>
        <select :id="`member-server-${index}`" v-model="row.serverId" :disabled="busy" @change="row.checked = null">
          <option value="">请选择</option>
          <option
            v-for="server in managed.items"
            :key="server.serverId"
            :value="server.serverId"
          >{{ server.name }} · {{ server.serverId }}</option>
        </select>
        <button
          type="button"
          class="button secondary"
          :disabled="busy || !row.serverId"
          @click="inspect(index)"
        >检查附加服务器 {{ index + 1 }}</button>
        <p v-if="row.checked">已检查 {{ row.checked.name }} · 服务器版本 {{ row.checked.revision }} · 规则版本 {{ row.checked.rulesVersion }}</p>
        <label :for="`member-expiry-${index}`">附加权益截止 {{ index + 1 }}（可选，绝对UTC Z）</label>
        <input :id="`member-expiry-${index}`" v-model="row.expiresAt" :disabled="busy" autocomplete="off" />
        <p>留空无限期；权益期限独立于邀请有效期，不在兑换时重新起算。</p>
        <button
          type="button"
          class="button secondary"
          :disabled="busy"
          @click="rows.splice(index, 1)"
        >移除附加服务器 {{ index + 1 }}</button>
      </fieldset>
      <button
        type="button"
        class="button secondary"
        :disabled="busy || rows.length >= 10"
        @click="rows.push({ serverId: '', expiresAt: '', checked: null })"
      >添加成员服务器权益</button>
      <label for="member-invitation-days">附加成员邀请有效天数（1–30）</label>
      <input id="member-invitation-days" v-model.number="days" type="number" min="1" max="30" :disabled="busy" />
      <label for="member-invitation-target">附加成员邀请目标（可选，已知LAS LOG主体引用）</label>
      <input id="member-invitation-target" v-model="target" :disabled="busy" autocomplete="off" />
      <p>留空可由一名尚未入站者接受；不搜索SSO账号。</p>
      <label for="member-invitation-reason">附加成员权益签发理由（必填，最多512字符）</label>
      <input id="member-invitation-reason" v-model="reason" :disabled="busy" autocomplete="off" />
      <p v-if="!valid">请检查每台服务器的当前版本、无重复范围、未来UTC截止、邀请天数与理由。</p>
      <label class="checkbox-label">
        <input v-model="confirmed" type="checkbox" :disabled="busy || !valid" />确认封存这些成员服务器权益、期限和理由，签发单人成员邀请。</label>
      <button class="button primary" :disabled="busy || !valid || !confirmed">明确签发附加成员权益邀请</button>
    </form>
    <div v-if="result" class="entry-confirm">
      <p>附加成员邀请引用：{{ result.invitationId }}</p>
      <template v-if="result.token">
        <p>凭据仅首次显示，请通过可信渠道交付，不会在浏览器持久保存。</p>
        <label for="member-invitation-token">附加成员邀请首次交付凭据</label>
        <textarea id="member-invitation-token" :value="result.token" readonly rows="3" />
      </template>
      <p v-else>已确认原签发结果，未再次提供秘密；可通过上方基础管理按引用查询／撤销。</p>
    </div>
    <p v-if="busy" role="status">正在检查或签发成员邀请，请等待。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>

<style scoped>
.member-invitation { overflow-wrap: anywhere; }
.member-invitation fieldset { min-width: 0; }
</style>
