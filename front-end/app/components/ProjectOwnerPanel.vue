<script setup lang="ts">
import { personName } from '~/utils/known-principals'
import { ApiFailure } from '~/utils/api'
import { fetchEntry } from '~/utils/entry'
import { fetchProjectMembers } from '~/utils/projects'
import type { ProjectGovernance, ProjectMembers } from '~/utils/projects'
import { fetchProjectOwners, fetchOwnerProposals, fetchOwnerProposal, proposeProjectOwner, respondProjectOwner, exitProjectOwner, fetchOwnerOperationByKey } from '~/utils/project-owners'
import type { ProjectOwner, OwnerProposal, OwnerProposalDetail, OwnerReceipt, OwnerAction } from '~/utils/project-owners'
const props = defineProps<{ checked: ProjectGovernance, disabled?: boolean, readOnly?: boolean }>()
const emit = defineEmits<{ changed: [] }>()
interface Command { checked: ProjectGovernance, action: 'PROPOSE' | 'APPROVE' | 'REJECT' | 'CANCEL' | 'EXIT', target: string, detail: OwnerProposalDetail | null, key: string }
const owners = shallowRef<{ items: ProjectOwner[], nextCursor: string | null } | null>(null)
const proposals = shallowRef<{ items: OwnerProposal[], nextCursor: string | null } | null>(null)
const members = shallowRef<ProjectMembers | null>(null); const detail = shallowRef<OwnerProposalDetail | null>(null)
const ownPrincipal = ref(''); const candidate = ref(''); const action = ref<Command['action']>('PROPOSE')
const command = shallowRef<Command | null>(null); const receipt = shallowRef<OwnerReceipt | null>(null)
const confirmed = ref(false); const retryConfirmed = ref(false); const busy = ref(false); const error = ref(''); let generation = 0
function clear() { generation++; owners.value = null; proposals.value = null; members.value = null; detail.value = null; command.value = null; receipt.value = null; ownPrincipal.value = ''; candidate.value = ''; confirmed.value = false; retryConfirmed.value = false; busy.value = false; error.value = '' }
async function read(kind: 'OWNERS' | 'PROPOSALS' | 'MEMBERS', next = false) {
  if (busy.value || command.value || props.disabled) return
  const cursor = next ? (kind === 'OWNERS' ? owners.value?.nextCursor : kind === 'PROPOSALS' ? proposals.value?.nextCursor : members.value?.nextCursor) : null
  if (next && !cursor) return
  const current = ++generation; confirmed.value = false; detail.value = null; candidate.value = ''; busy.value = true; error.value = ''
  try {
    const entry = await fetchEntry(); if (!entry.principalId) throw new Error('Missing local principal')
    if (kind === 'OWNERS') { const result = await fetchProjectOwners(props.checked.projectId, cursor); if (current === generation) owners.value = result }
    else if (kind === 'PROPOSALS') { const result = await fetchOwnerProposals(props.checked.projectId, cursor); if (current === generation) proposals.value = result }
    else { const result = await fetchProjectMembers(props.checked.projectId, cursor); if (current === generation) members.value = result }
    if (current === generation) ownPrincipal.value = entry.principalId
  }
  catch { if (current === generation) { owners.value = null; proposals.value = null; members.value = null; error.value = '当前负责人／提案或成员范围不可确认，请重新检查项目；没有取得可重用许可。' } }
  finally { if (current === generation) busy.value = false }
}
async function inspect(row: OwnerProposal) {
  if (busy.value || command.value || props.disabled) return
  const current = ++generation; detail.value = null; confirmed.value = false; busy.value = true; error.value = ''
  try { const result = await fetchOwnerProposal(props.checked.projectId, row.proposalId); if (current === generation) detail.value = result }
  catch { if (current === generation) error.value = '当前提案或其强版本未确认，请重新读取；旧同意不能用于新负责人集合。' }
  finally { if (current === generation) busy.value = false }
}
function expectedAction(original: Command): OwnerAction { return original.action === 'PROPOSE' ? 'OWNER_PROPOSE' : original.action === 'EXIT' ? 'OWNER_EXIT' : original.action === 'APPROVE' ? 'OWNER_APPROVE' : original.action === 'REJECT' ? 'OWNER_REJECT' : 'OWNER_CANCEL' }
async function submit(retry = false) {
  if (busy.value) return
  let original = command.value
  if (retry) { if (!original || !retryConfirmed.value) return }
  else {
    if (props.disabled || props.readOnly || !confirmed.value || command.value) return
    const target = action.value === 'PROPOSE' ? candidate.value : action.value === 'EXIT' ? ownPrincipal.value : detail.value?.proposal.proposalId
    if (!target || (action.value === 'PROPOSE' && !members.value?.items.some(row => row.principalId === target))) return
    original = { checked: props.checked, action: action.value, target, detail: detail.value, key: crypto.randomUUID() }
  }
  if (!original) return
  const current = ++generation; command.value = original; confirmed.value = false; retryConfirmed.value = false; busy.value = true; error.value = ''; receipt.value = null; emit('changed')
  try {
    const result = original.action === 'PROPOSE' ? await proposeProjectOwner(original.checked, original.target, original.key) : original.action === 'EXIT' ? await exitProjectOwner(original.checked, original.target, original.key) : original.detail ? await respondProjectOwner(original.checked, original.detail, original.action, original.key) : null
    if (!result) throw new Error('Missing proposal inspection')
    if (current === generation) { receipt.value = result; command.value = null; owners.value = null; proposals.value = null; members.value = null; detail.value = null }
  }
  catch (value) { if (current === generation) { detail.value = null; if (value instanceof ApiFailure && value.kind === 'http' && value.status !== null && value.status < 500) { command.value = null; error.value = value.code === 'RECENT_AUTHENTICATION_REQUIRED' ? '每次同意新增负责人需要本次登录近期密码；认证后必须重查、重新确认，不自动重放。' : '当前集合、提案、最后负责人或权限拒绝此操作，请重查并重新确认。' } else error.value = '负责人操作结果未知，可能已提交；先原键只读检查或明确重试原命令。' } }
  finally { if (current === generation) busy.value = false }
}
async function lookup() {
  if (!command.value || busy.value) return
  const original = command.value; const current = ++generation; busy.value = true; error.value = ''
  try { const result = await fetchOwnerOperationByKey(original.key, original.checked.projectId, expectedAction(original), original.action === 'PROPOSE' ? undefined : original.target); if (current === generation) { receipt.value = result; command.value = null; emit('changed') } }
  catch (value) { if (current === generation) { if (value instanceof ApiFailure && [401, 403].includes(value.status ?? 0)) command.value = null; error.value = '原负责人回执暂不可读，不代表未提交；没有自动执行。' } }
  finally { if (current === generation) busy.value = false }
}
watch([candidate, action], () => { confirmed.value = false })
watch(() => props.checked, clear, { flush: 'sync' })
onBeforeUnmount(clear)
</script>

<template>
  <section class="entry-panel" aria-labelledby="project-owner-heading" :aria-busy="busy">
    <p v-if="readOnly">当前只读，可以检查负责人和提案；不开放新增、同意、拒绝或退出提交。</p>
    <h3 id="project-owner-heading">负责人共识与独立退出</h3><p>新增负责人必须全体当前负责人逐一明确同意，每次同意需要本次登录最近15分钟密码。集合变化使旧同意失效；页面不自行计算足够票数或授予所有权。</p><RecentPasswordPanel return-to="/workspace" />
    <div class="actions"><button class="button secondary" :disabled="busy || disabled || !!command" @click="read('OWNERS')">读取当前负责人第一页</button><button class="button secondary" :disabled="busy || disabled || !!command" @click="read('PROPOSALS')">读取负责人提案第一页</button><button class="button secondary" :disabled="busy || disabled || !!command" @click="read('MEMBERS')">读取负责人候选成员第一页</button></div>
    <div v-if="owners" class="entry-confirm"><p v-for="row in owners.items" :key="row.principalId">负责人 {{ row.principalId }} · {{ row.source }} · {{ row.establishedAt }}</p><button v-if="owners.nextCursor" class="button secondary" :disabled="busy || disabled" @click="read('OWNERS', true)">读取下一页负责人</button><p>负责人列表有界，不能仅凭此页数量判断最后负责人；服务端重新保护最后负责人。</p></div>
    <div v-if="proposals" class="entry-confirm"><div v-for="row in proposals.items" :key="row.proposalId"><p>候选 {{ row.candidatePrincipalId }} · {{ row.state }} · 集合版本 {{ row.ownerSetVersion }}</p><button class="button secondary" :disabled="busy || disabled || !!command" @click="inspect(row)">检查负责人提案 {{ row.proposalId }}</button></div><button v-if="proposals.nextCursor" class="button secondary" :disabled="busy || disabled" @click="read('PROPOSALS', true)">读取下一页负责人提案</button></div>
    <div v-if="members" class="entry-confirm"><div v-for="row in members.items" :key="row.membershipId"><p v-if="row.displayName && row.handle">@{{ row.handle }}</p><button class="button secondary" :disabled="busy || disabled || !!command" @click="candidate = row.principalId; action = 'PROPOSE'; confirmed = false">选择新增负责人候选 {{ personName(row) }}</button></div><button v-if="members.nextCursor" class="button secondary" :disabled="busy || disabled" @click="read('MEMBERS', true)">读取下一页负责人候选成员</button></div>
    <div v-if="detail" class="entry-confirm"><p>已检查提案 {{ detail.proposal.proposalId }} · 版本 {{ detail.proposal.revision }} · {{ detail.proposal.state }} · 绑定负责人集合 {{ detail.proposal.ownerSetVersion }}</p><p v-for="answer in detail.responses" :key="answer.principalId">{{ answer.principalId }} · {{ answer.response }} · {{ answer.respondedAt }}</p><button class="button secondary" :disabled="busy || disabled || detail.proposal.state !== 'PENDING'" @click="action = 'APPROVE'">选择本人同意提案</button><button class="button secondary" :disabled="busy || disabled || detail.proposal.state !== 'PENDING'" @click="action = 'REJECT'">选择本人拒绝提案</button><button v-if="detail.proposal.proposerId === ownPrincipal" class="button secondary" :disabled="busy || disabled || detail.proposal.state !== 'PENDING'" @click="action = 'CANCEL'">选择撤回本人提案</button></div>
    <button class="button secondary" :disabled="busy || disabled || !ownPrincipal" @click="action = 'EXIT'">选择仅退出本人负责人身份</button><p v-if="action === 'EXIT'">此操作只结束所有权，不结束项目成员关系、转移角色或删除共享内容；最后负责人不能退出。本人要结束成员关系须另行检查提交。</p>
    <div v-if="!readOnly">
    <form v-if="!command && ((action === 'PROPOSE' && candidate) || (action === 'EXIT' && ownPrincipal) || (detail && ['APPROVE', 'REJECT', 'CANCEL'].includes(action)))" class="entry-confirm" @submit.prevent="submit()"><p>当前选择 {{ action }} · {{ action === 'PROPOSE' ? personName(members?.items.find(row => row.principalId === candidate) ?? null) : action === 'EXIT' ? ownPrincipal : detail?.proposal.proposalId }}</p><label class="checkbox-label"><input v-model="confirmed" type="checkbox" :disabled="busy || disabled" />确认对已检查的精确项目、负责人集合及提案执行所选动作；不自动转移所有权。</label><button class="button secondary" :disabled="busy || disabled || !confirmed">明确提交所选负责人操作</button></form>
    </div>
    <div v-if="command" class="entry-confirm"><p>原负责人命令 {{ command.action }} · {{ command.target }}，只在内存。</p><button class="button secondary" :disabled="busy" @click="lookup">按原操作键只读检查负责人回执</button><label class="checkbox-label"><input v-model="retryConfirmed" type="checkbox" :disabled="busy" />确认只重试同一原目标、集合、提案版本与操作键。</label><button class="button secondary" :disabled="busy || !retryConfirmed" @click="submit(true)">明确重试原负责人命令</button><button class="button secondary" :disabled="busy" @click="clear">放弃内存负责人命令（不撤回已提交结果）</button></div>
    <p v-if="receipt" role="status">原负责人回执 {{ receipt.action }} · {{ receipt.outcome }} · {{ receipt.operationId }}。PENDING是等待共识，不是已获所有权；通知意图不等投递。请重查当前治理。</p><p v-if="busy" role="status">正在检查或提交负责人操作。</p><p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
