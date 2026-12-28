<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { issueScopedInvitation } from '~/utils/entry'
import type { InvitationIssue } from '~/utils/entry'
import { fetchVisitorCatalog, visitorLabel } from '~/utils/visitor-assignments'
import type { VisitorCapability } from '~/utils/visitor-assignments'

const catalog = shallowRef<VisitorCapability[] | null>(null)
const rows = ref([{ capability: '', scopeId: '', expiresAt: '' }])
const maximum = ref(1)
const target = ref('')
const days = ref(7)
const confirmed = ref(false)
const busy = ref(false)
const error = ref('')
const issued = shallowRef<InvitationIssue | null>(null)
let requestKey: string | null = null
let live = true
const available = computed(
  () =>
    !!catalog.value &&
    rows.value.length >= 1 &&
    rows.value.length <= 10 &&
    rows.value.every(g => g.scopeId.trim() && catalog.value!.some(c => c.key === g.capability && c.ownerAvailable)),
)

async function load() {
  if (busy.value) return
  busy.value = true
  catalog.value = null
  error.value = ''
  confirmed.value = false
  try {
    const checked = await fetchVisitorCatalog()
    if (live) catalog.value = checked
  } catch {
    if (live) error.value = '无法确认能力与资源所属领域，请检查当前权限与服务。'
  } finally {
    busy.value = false
  }
}

async function create() {
  if (busy.value || !confirmed.value || !available.value) return
  busy.value = true
  error.value = ''
  try {
    const grants = rows.value.map(g => ({
      capability: g.capability,
      scopeId: g.scopeId.trim(),
      expiresAt: g.expiresAt.trim() || null,
    }))
    requestKey ??= crypto.randomUUID()
    const result = await issueScopedInvitation(target.value ? 1 : maximum.value, days.value, grants, requestKey, target.value)
    if (live) issued.value = result
  } catch (failure) {
    if (!live) return
    issued.value = null
    const code = failure instanceof ApiFailure ? failure.code : null
    error.value =
      code === 'RECENT_AUTHENTICATION_REQUIRED'
        ? '请完成本浏览器的密码重新认证，再检查并明确签发。'
        : '签发结果尚未确认，请先检查状态；同一请求重试不会再次提供秘密，不会自动重试。'
  } finally {
    busy.value = false
    confirmed.value = false
  }
}

watch(
  [rows, maximum, days, target],
  () => {
    requestKey = null
    issued.value = null
    confirmed.value = false
  },
  { deep: true, flush: 'sync' },
)
onBeforeUnmount(() => {
  live = false
  issued.value = null
  rows.value = []
})
</script>

<template>
  <section class="entry-panel" aria-labelledby="scoped-invite-heading" :aria-busy="busy">
    <h3 id="scoped-invite-heading">附带资源授权的访客邀请</h3>
    <p>快照最多 10 条，只添加独立访客能力，不授成员、管理员、白名单或游戏准入。签发需要近期密码，创建后配置不可变。</p>
    <button class="button secondary" :disabled="busy" @click="load">检查邀请可用能力</button>
    <p v-if="catalog && catalog.every(c => !c.ownerAvailable)">当前资源领域尚未接入，不能签发附带资源授权的链接。</p>
    <form v-if="catalog" class="entry-form" @submit.prevent="create">
      <div v-for="(row, index) in rows" :key="index" class="entry-confirm">
        <label :for="`scoped-invite-cap-${index}`">快照能力 {{ index + 1 }}</label>
        <select :id="`scoped-invite-cap-${index}`" v-model="row.capability" :disabled="busy">
          <option value="">请选择已接入能力</option>
          <option
            v-for="cap in catalog"
            :key="cap.key"
            :value="cap.key"
            :disabled="!cap.ownerAvailable"
          >{{ visitorLabel(cap.key) }} · {{ cap.key }} · {{ cap.scopeType }}</option>
        </select>
        <label :for="`scoped-invite-scope-${index}`">快照资源引用 {{ index + 1 }}</label>
        <input :id="`scoped-invite-scope-${index}`" v-model="row.scopeId" autocomplete="off" :disabled="busy" />
        <label :for="`scoped-invite-expiry-${index}`">授权绝对截止 UTC {{ index + 1 }}（留空无限期）</label>
        <input
          :id="`scoped-invite-expiry-${index}`"
          v-model="row.expiresAt"
          placeholder="2026-12-31T00:00:00Z"
          :disabled="busy"
        />
        <button
          type="button"
          class="button secondary"
          :disabled="busy || rows.length <= 1"
          @click="rows.splice(index, 1)"
        >移除此快照行</button>
      </div>
      <button
        type="button"
        class="button secondary"
        :disabled="busy || rows.length >= 10"
        @click="rows.push({ capability: '', scopeId: '', expiresAt: '' })"
      >添加授权快照行</button>
      <GovernancePersonPicker label="指定接收人（可选）" :selected-id="target" :disabled="busy" @selected="target = $event.principalId" />
      <button v-if="target" type="button" class="button secondary" :disabled="busy" @click="target = ''">清除指定接收人</button>
      <label v-if="!target" for="scoped-invite-capacity">访客链接最多兑换人数（1–1000）</label>
      <input
        v-if="!target"
        id="scoped-invite-capacity"
        v-model.number="maximum"
        type="number"
        min="1"
        max="1000"
        required
        :disabled="busy"
      />
      <label for="scoped-invite-days">链接可兑换天数（1–30）</label>
      <input id="scoped-invite-days" v-model.number="days" type="number" min="1" max="30" required :disabled="busy" />
      <p>授权截止与链接兑换期限独立。首次接受时任何资源或授权期限不可用，整个兑换失败且不消耗名额。</p>
      <label class="checkbox-label">
        <input v-model="confirmed" type="checkbox" :disabled="busy || !available" />确认保存上述不可变授权快照，并签发访客链接；不修改成员或角色。</label>
      <button class="button primary" :disabled="busy || !confirmed || !available">明确签发授权访客邀请</button>
    </form>
    <InvitationIssuedResult v-if="issued" :issue="issued" @dismiss="issued = null; requestKey = null" />
    <p v-if="error" role="alert" class="caption">{{ error }}</p>
  </section>
</template>
