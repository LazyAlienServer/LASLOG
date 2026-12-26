<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import {
  fetchProjectInvitation,
  fetchProjectInvitations,
  fetchProjectOperationByKey,
  respondProjectInvitation,
  revokeProjectInvitation,
} from '~/utils/project-invitations'
import type {
  ProjectInvitation,
  ProjectInvitations,
  ProjectReceipt,
  MembershipIntervention,
} from '~/utils/project-invitations'
import type { ProjectGovernance } from '~/utils/projects'
import { fetchProjectProfile } from '~/utils/project-profile'
import type { InterventionContext } from '~/utils/project-owners'
import { fetchInviteeBrief } from '~/utils/project-roster'
import type { ProjectInviteeBrief } from '~/utils/project-roster'
import { projectStatuses, projectTypes } from '~/utils/project-state'

const props = withDefaults(defineProps<{ targetInvitation?: string; projectId?: string; writable?: boolean; interventionGovernance?: ProjectGovernance; gallery?: boolean; joinAllowed?: boolean }>(), {
  targetInvitation: undefined, projectId: undefined, interventionGovernance: undefined, joinAllowed: true,
})
const emit = defineEmits<{ changed: [] }>()
const directoryCursor = defineModel<string | null>('directoryCursor', { default: null })
const invitationLabels = { PENDING: '待回应', ACCEPTED: '已接受', DECLINED: '已拒绝', REVOKED: '已撤销', EXPIRED: '已过期' }
const date = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' })

interface Command {
  checked: ProjectInvitation
  response: 'ACCEPT' | 'DECLINE' | 'REVOKE'
  intervention?: MembershipIntervention
  key: string
}

const page = shallowRef<ProjectInvitations | null>(null)
const checked = shallowRef<ProjectInvitation | null>(null)
const checkedName = ref<string | null>(null)
const brief = shallowRef<ProjectInviteeBrief | null>(null)
const briefUnavailable = ref(false)
const command = shallowRef<Command | null>(null)
const receipt = shallowRef<ProjectReceipt | null>(null)
const response = ref<'ACCEPT' | 'DECLINE'>(props.joinAllowed ? 'ACCEPT' : 'DECLINE')
const confirmed = ref(false)
const retryConfirmed = ref(false)
const busy = ref(false)
const error = ref('')
let generation = 0
const context = ref<InterventionContext>('OWNER_REQUEST')
const reason = ref('')
const canRespond = computed(() => checked.value?.state === 'PENDING' && (!props.projectId || props.writable))

function clearInspection() {
  checked.value = null
  checkedName.value = null
}

function invalidate() {
  generation++
  page.value = null
  clearInspection()
  command.value = null
  receipt.value = null
  confirmed.value = false
  retryConfirmed.value = false
  busy.value = false
  error.value = ''
}

function failed(value: unknown) {
  clearInspection()
  confirmed.value = false
  retryConfirmed.value = false
  if (value instanceof ApiFailure && value.kind === 'http' && value.status !== null && value.status < 500) {
    command.value = null
    page.value = null
    error.value = '当前请求被拒绝、邀请已到期或版本已变。请重新读取检查；失败不会自动接受、消耗或重放邀请。'
  } else error.value = '当前结果尚未确认，可能已提交。先按原操作键只读检查，或再次明确确认后仅重试保留的原命令。'
}

async function load(cursor: string | null = null) {
  if (busy.value || command.value) return
  const current = ++generation
  page.value = null
  clearInspection()
  confirmed.value = false
  busy.value = true
  error.value = ''
  try {
    const result = await fetchProjectInvitations(props.projectId, cursor)
    if (current === generation) {
      page.value = result
      if (props.gallery) directoryCursor.value = cursor
    }
  } catch {
    if (current === generation) error.value = cursor ? '暂时无法读取这一页邀请，请从第一页重读。' : '暂时无法读取项目邀请，请重试。'
  } finally {
    if (current === generation) busy.value = false
  }
}

async function inspect(invitationId: string) {
  if (busy.value || command.value) return
  const current = ++generation
  busy.value = true
  clearInspection()
  confirmed.value = false
  error.value = ''
  try {
    const result = await fetchProjectInvitation(invitationId, props.projectId)
    if (current !== generation) return
    if (props.gallery) {
      // An invitation does not grant project visibility; use the normal authorized reader.
      const project = await fetchProjectProfile(result.projectId).catch(() => null)
      if (current !== generation) return
      checkedName.value = project?.name ?? null
    }
    checked.value = result
  } catch {
    if (current === generation) error.value = '暂时无法确认当前邀请。请重新检查；没有提交回应。'
  } finally {
    if (current === generation) busy.value = false
  }
}

async function submit(retry = false) {
  if (busy.value) return
  let original: Command
  if (retry) {
    if (!command.value || !retryConfirmed.value) return
    original = command.value
  } else {
    if (!checked.value || !canRespond.value || !confirmed.value || command.value) return
    original = {
      checked: checked.value,
      response: props.projectId ? 'REVOKE' : response.value,
      intervention: props.interventionGovernance
        ? { checked: props.interventionGovernance, context: context.value, reason: reason.value }
        : undefined,
      key: crypto.randomUUID(),
    }
  }
  const current = ++generation
  command.value = original
  clearInspection()
  page.value = null
  receipt.value = null
  busy.value = true
  error.value = ''
  emit('changed')
  try {
    const result =
      original.response === 'REVOKE'
        ? await revokeProjectInvitation(original.checked, original.key, original.intervention)
        : await respondProjectInvitation(original.checked, original.response, original.key)
    if (current === generation) {
      receipt.value = result
      command.value = null
      emit('changed')
    }
  } catch (value) {
    if (current === generation) failed(value)
  } finally {
    if (current === generation) {
      busy.value = false
      confirmed.value = false
      retryConfirmed.value = false
    }
  }
}

async function lookup() {
  if (busy.value || !command.value) return
  const original = command.value
  const current = ++generation
  busy.value = true
  error.value = ''
  try {
    const result = await fetchProjectOperationByKey(original.key)
    const action =
      original.response === 'REVOKE'
        ? original.intervention
          ? 'PROJECT_MEMBER_INVITATION_REVOKED'
          : 'INVITATION_REVOKED'
        : original.response === 'ACCEPT'
          ? 'INVITATION_ACCEPTED'
          : 'INVITATION_DECLINED'
    if (
      result.projectId !== original.checked.projectId ||
      result.targetId !== original.checked.invitationId ||
      result.action !== action
    )
      throw new Error('Foreign original operation')
    if (current === generation) {
      receipt.value = result
      command.value = null
      clearInspection()
      page.value = null
      emit('changed')
    }
  } catch (value) {
    if (current === generation) {
      if (value instanceof ApiFailure && [401, 403].includes(value.status ?? 0)) {
        command.value = null
        clearInspection()
        page.value = null
        retryConfirmed.value = false
      }
      error.value = '原操作回执暂不可读或尚不存在；不代表原命令未提交。没有执行新的操作。'
    }
  } finally {
    if (current === generation) busy.value = false
  }
}

watch(checked, async (row, _old, cleanup) => {
  brief.value = null
  briefUnavailable.value = false
  if (!row || props.projectId || row.state !== 'PENDING' || Date.parse(row.expiresAt) <= Date.now()) return
  let current = true
  const clear = setTimeout(() => {
    current = false
    brief.value = null
    briefUnavailable.value = false
  }, Date.parse(row.expiresAt) - Date.now())
  cleanup(() => {
    current = false
    clearTimeout(clear)
  })
  try {
    const result = await fetchInviteeBrief(row)
    if (current) brief.value = result
  } catch {
    if (current) briefUnavailable.value = true
  }
}, { flush: 'sync' })
watch(response, () => {
  confirmed.value = false
}, { flush: 'sync' })
watch(() => props.joinAllowed, allowed => {
  if (!allowed) response.value = 'DECLINE'
}, { flush: 'sync' })
watch([context, reason], () => {
  confirmed.value = false
})
watch(() => props.projectId, invalidate, { flush: 'sync' })
onMounted(() => {
  if (props.targetInvitation && !props.projectId) void inspect(props.targetInvitation)
  else if (props.gallery) void load(directoryCursor.value)
})
onBeforeUnmount(invalidate)
</script>

<template>
  <section :class="gallery ? 'gallery-invitations' : 'entry-panel'" aria-labelledby="project-invitations-heading" :aria-busy="busy">
    <component :is="gallery ? 'h2' : 'h3'" id="project-invitations-heading">{{ gallery ? '项目邀请' : projectId ? '所选项目定向邀请' : '本人的项目定向邀请' }}</component>
    <p v-if="gallery">查看收到的邀请。接受后加入项目，不会获得管理权限。</p>
    <p v-else>原有效期为7天；接受仅建立成员关系，不授予角色或负责人身份。访客不能接受加入，当前资格变化后可在原期限内重新明确检查。读取或登录返回不会自动回应。</p>
    <ProjectInterventionFields
      v-if="interventionGovernance"
      v-model:context="context"
      v-model:reason="reason"
      id-prefix="project-invitation-revoke"
      :disabled="busy || !!command"
    />
    <button v-if="!targetInvitation && (!gallery || (!page && !checked && !command && !busy))" class="button secondary" :disabled="busy || !!command" @click="load()">{{ gallery ? '刷新邀请' : '读取项目邀请第一页' }}</button>
    <button v-else-if="targetInvitation && !checked && !command && !receipt && !busy" class="button secondary" @click="inspect(targetInvitation)">重新检查邀请</button>
    <div v-if="page" :class="gallery ? 'invitation-results' : 'entry-confirm'">
      <p v-if="!page.items.length" role="status">{{ gallery ? '还没有可查看的项目邀请。' : '当前没有可读邀请，无隐藏总数。' }}</p>
      <div v-for="row in page.items" :key="row.invitationId" :class="gallery ? 'invitation-row' : undefined">
        <p v-if="gallery"><strong>{{ invitationLabels[row.state] }}</strong> · 截止 {{ date.format(new Date(row.expiresAt)) }}</p>
        <p v-else class="mono-value">{{ row.projectId }} · 邀请 {{ row.invitationId }} · {{ row.state }} · 原截止 {{ row.expiresAt }}</p>
        <button class="button secondary" :disabled="busy || !!command" @click="inspect(row.invitationId)">{{ gallery ? '查看邀请' : `检查邀请 ${row.invitationId}` }}</button>
      </div>
      <div v-if="gallery && (directoryCursor || page.nextCursor)" class="actions">
        <button v-if="directoryCursor" class="button secondary" :disabled="busy || !!command" @click="load()">第一页</button>
        <button v-if="page.nextCursor" class="button secondary" :disabled="busy || !!command" @click="load(page.nextCursor)">下一页</button>
      </div>
      <button v-else-if="!gallery && page.nextCursor" class="button secondary" :disabled="busy || !!command" @click="load(page.nextCursor)">读取下一页项目邀请</button>
    </div>
    <form v-if="checked && !command" :class="gallery ? 'invitation-details' : 'entry-confirm'" @submit.prevent="submit()">
      <template v-if="gallery">
        <h3>{{ checkedName ?? '项目邀请' }}</h3>
        <p>{{ invitationLabels[checked.state] }} · 截止 {{ date.format(new Date(checked.expiresAt)) }}</p>
        <details v-if="!checkedName">
          <summary>核对邀请编号</summary>
          <p>目前无法读取项目名称。回应前，可向发出邀请的人核对这条邀请。</p>
          <p class="mono-value">{{ checked.invitationId }}</p>
        </details>
      </template>
      <p v-else>已检查邀请 {{ checked.invitationId }} · 版本 {{ checked.revision }} · {{ checked.state }}。项目引用 {{ checked.projectId }}，原到期 {{ checked.expiresAt }}。</p>
      <section v-if="brief" aria-labelledby="invitee-brief-heading">
        <h4 id="invitee-brief-heading">{{ brief.name }}</h4>
        <ProjectInviteeThumbnail v-if="brief.coverThumbnail" :key="brief.coverThumbnail" :url="brief.coverThumbnail" />
        <p>{{ brief.projectType ? projectTypes[brief.projectType] : '项目尚未分类' }} · {{ brief.businessStatus ? projectStatuses[brief.businessStatus] : '无业务状态' }} · {{ brief.memberCount }} 位成员</p>
        <p v-if="brief.summary">{{ brief.summary }}</p>
        <p v-if="brief.owners.length">负责人：{{ brief.owners.map(person => person.displayName || `@${person.handle}`).join('、') }}{{ brief.moreOwners ? ' 等' : '' }}</p>
        <p v-if="brief.inviter">邀请人：{{ brief.inviter.displayName || `@${brief.inviter.handle}` }}</p>
        <p><time :datetime="checked.issuedAt">邀请于 {{ new Date(checked.issuedAt).toLocaleString() }}</time></p>
        <p>此处只显示本次待回应邀请的简介，不授予项目内容访问权限。</p>
      </section>
      <p v-else-if="briefUnavailable">当前无法读取邀请简介；可以继续检查或按现有权限回应这份邀请。</p>
      <template v-if="canRespond">
        <template v-if="!projectId">
          <label for="project-invitation-response">本人回应</label>
          <select id="project-invitation-response" v-model="response" :disabled="busy">
            <option v-if="joinAllowed" value="ACCEPT">接受并建立成员关系</option>
            <option value="DECLINE">明确拒绝邀请</option>
          </select>
        </template>
        <label class="checkbox-label">
          <input v-model="confirmed" type="checkbox" :disabled="busy" />确认仅对已检查的精确邀请版本{{ projectId ? '撤销' : response === 'ACCEPT' ? '接受加入' : '拒绝' }}，不授角色／负责人。</label>
        <button
          class="button secondary"
          :disabled="busy || !confirmed"
        >{{ projectId ? '明确撤销所选邀请' : '明确提交本人回应' }}</button>
      </template>
      <p v-else>此邀请已终态、过期或当前只读，不能提交回应。</p>
    </form>
    <div v-if="command" class="entry-confirm">
      <p v-if="gallery">回应结果尚未确认。可以查询原回执，不会重新提交。</p>
      <p v-else>保留的原邀请命令 {{ command.response }} · {{ command.checked.invitationId }}。只在内存，不把操作键放入URL或storage。</p>
      <button class="button secondary" :disabled="busy" @click="lookup">按原操作键只读检查邀请回执</button>
      <label class="checkbox-label">
        <input v-model="retryConfirmed" type="checkbox" :disabled="busy" />确认仅重试相同原邀请、版本、回应与操作键；不新建命令。</label>
      <button class="button secondary" :disabled="busy || !retryConfirmed" @click="submit(true)">明确重试原邀请命令</button>
      <button class="button secondary" :disabled="busy" @click="invalidate">放弃内存命令（不撤回已提交结果）</button>
    </div>
    <p
      v-if="receipt"
      role="status"
    >{{ gallery ? (receipt.action === 'INVITATION_ACCEPTED' ? '已接受邀请。' : '已拒绝邀请。') : `原操作回执 ${receipt.action} · ${receipt.operationId} · ${receipt.repeated ? '原回执重读' : '已提交'}。通知尚未确认送达。` }}</p>
    <NuxtLink v-if="gallery && receipt?.action === 'INVITATION_ACCEPTED'" class="text-link" :to="`/projects/${receipt.projectId}`">打开项目</NuxtLink>
    <p v-if="busy" role="status">正在明确读取或提交邀请，请等待。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>

<style scoped>
.gallery-invitations {
  display: grid;
  justify-items: start;
  gap: .65rem;
  padding: 1rem;
  border: 1px solid var(--color-border);
  border-radius: .85rem;
  background: var(--color-surface);
}
.gallery-invitations h2 { font-size: 1.2rem; }
.gallery-invitations p { color: var(--color-muted); }

.invitation-results, .invitation-details {
  display: grid;
  inline-size: 100%;
  gap: .65rem;
}

.invitation-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: .5rem;
  padding-block: .5rem;
  border-block-end: 1px solid var(--color-border);
}
.invitation-details { justify-items: start; }

.invitation-details select {
  min-block-size: 2.75rem;
  width: 100%;
}
</style>
