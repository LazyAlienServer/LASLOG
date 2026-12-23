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
import type { InterventionContext } from '~/utils/project-owners'

const props = defineProps<{ targetInvitation?: string; projectId?: string; writable?: boolean; interventionGovernance?: ProjectGovernance }>()
const emit = defineEmits<{ changed: [] }>()

interface Command {
  checked: ProjectInvitation
  response: 'ACCEPT' | 'DECLINE' | 'REVOKE'
  intervention?: MembershipIntervention
  key: string
}

const page = shallowRef<ProjectInvitations | null>(null)
const checked = shallowRef<ProjectInvitation | null>(null)
const command = shallowRef<Command | null>(null)
const receipt = shallowRef<ProjectReceipt | null>(null)
const response = ref<'ACCEPT' | 'DECLINE'>('ACCEPT')
const confirmed = ref(false)
const retryConfirmed = ref(false)
const busy = ref(false)
const error = ref('')
let generation = 0
const context = ref<InterventionContext>('OWNER_REQUEST')
const reason = ref('')
const canRespond = computed(() => checked.value?.state === 'PENDING' && (!props.projectId || props.writable))

function invalidate() {
  generation++
  page.value = null
  checked.value = null
  command.value = null
  receipt.value = null
  confirmed.value = false
  retryConfirmed.value = false
  busy.value = false
  error.value = ''
}

function failed(value: unknown) {
  checked.value = null
  confirmed.value = false
  retryConfirmed.value = false
  if (value instanceof ApiFailure && value.kind === 'http' && value.status !== null && value.status < 500) {
    command.value = null
    page.value = null
    error.value = '当前请求被拒绝、邀请已到期或版本已变。请重新读取检查；失败不会自动接受、消耗或重放邀请。'
  } else error.value = '当前结果尚未确认，可能已提交。先按原操作键只读检查，或再次明确确认后仅重试保留的原命令。'
}

async function load(next = false) {
  if (busy.value || (next && !page.value?.nextCursor)) return
  const cursor = next ? page.value!.nextCursor : null
  const current = ++generation
  page.value = null
  checked.value = null
  confirmed.value = false
  busy.value = true
  error.value = ''
  try {
    const result = await fetchProjectInvitations(props.projectId, cursor)
    if (current === generation) page.value = result
  } catch (value) {
    if (current === generation) failed(value)
  } finally {
    if (current === generation) busy.value = false
  }
}

async function inspect(invitationId: string) {
  if (busy.value || command.value) return
  const current = ++generation
  busy.value = true
  checked.value = null
  confirmed.value = false
  error.value = ''
  try {
    const result = await fetchProjectInvitation(invitationId, props.projectId)
    if (current === generation) checked.value = result
  } catch (value) {
    if (current === generation) failed(value)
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
  checked.value = null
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
      checked.value = null
      page.value = null
      emit('changed')
    }
  } catch (value) {
    if (current === generation) {
      if (value instanceof ApiFailure && [401, 403].includes(value.status ?? 0)) {
        command.value = null
        checked.value = null
        page.value = null
        retryConfirmed.value = false
      }
      error.value = '原操作回执暂不可读或尚不存在；不代表原命令未提交。没有执行新的操作。'
    }
  } finally {
    if (current === generation) busy.value = false
  }
}

watch(response, () => {
  confirmed.value = false
})
watch([context, reason], () => {
  confirmed.value = false
})
watch(() => props.projectId, invalidate, { flush: 'sync' })
onMounted(() => { if (props.targetInvitation && !props.projectId) void inspect(props.targetInvitation) })
onBeforeUnmount(invalidate)
</script>

<template>
  <section class="entry-panel" aria-labelledby="project-invitations-heading" :aria-busy="busy">
    <h3 id="project-invitations-heading">{{ projectId ? '所选项目定向邀请' : '本人的项目定向邀请' }}</h3>
    <p>原有效期为7天；接受仅建立成员关系，不授予角色或负责人身份。访客不能接受加入，当前资格变化后可在原期限内重新明确检查。读取或登录返回不会自动回应。</p>
    <ProjectInterventionFields
      v-if="interventionGovernance"
      v-model:context="context"
      v-model:reason="reason"
      id-prefix="project-invitation-revoke"
      :disabled="busy || !!command"
    />
    <button v-if="!targetInvitation" class="button secondary" :disabled="busy" @click="load()">读取项目邀请第一页</button>
    <button v-else-if="!checked && !command && !receipt && !busy" class="button secondary" @click="inspect(targetInvitation)">重新检查邀请</button>
    <div v-if="page" class="entry-confirm">
      <p v-if="!page.items.length">当前没有可读邀请，无隐藏总数。</p>
      <div v-for="row in page.items" :key="row.invitationId">
        <p class="mono-value">{{ row.projectId }} · 邀请 {{ row.invitationId }} · {{ row.state }} · 原截止 {{ row.expiresAt }}</p>
        <button
          class="button secondary"
          :disabled="busy || !!command"
          @click="inspect(row.invitationId)"
        >检查邀请 {{ row.invitationId }}</button>
      </div>
      <button v-if="page.nextCursor" class="button secondary" :disabled="busy" @click="load(true)">读取下一页项目邀请</button>
    </div>
    <form v-if="checked && !command" class="entry-confirm" @submit.prevent="submit()">
      <p>已检查邀请 {{ checked.invitationId }} · 版本 {{ checked.revision }} · {{ checked.state }}。项目引用 {{ checked.projectId }}，原到期 {{ checked.expiresAt }}。</p>
      <template v-if="canRespond">
        <template v-if="!projectId">
          <label for="project-invitation-response">本人回应</label>
          <select id="project-invitation-response" v-model="response" :disabled="busy">
            <option value="ACCEPT">接受并建立成员关系</option>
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
      <p>保留的原邀请命令 {{ command.response }} · {{ command.checked.invitationId }}。只在内存，不把操作键放入URL或storage。</p>
      <button class="button secondary" :disabled="busy" @click="lookup">按原操作键只读检查邀请回执</button>
      <label class="checkbox-label">
        <input v-model="retryConfirmed" type="checkbox" :disabled="busy" />确认仅重试相同原邀请、版本、回应与操作键；不新建命令。</label>
      <button class="button secondary" :disabled="busy || !retryConfirmed" @click="submit(true)">明确重试原邀请命令</button>
      <button class="button secondary" :disabled="busy" @click="invalidate">放弃内存命令（不撤回已提交结果）</button>
    </div>
    <p
      v-if="receipt"
      role="status"
    >原操作回执 {{ receipt.action }} · {{ receipt.operationId }} · {{ receipt.repeated ? '原回执重读' : '已提交' }}。INTENT_RECORDED仅通知意图，不是已投递；回执不是当前项目详情。</p>
    <p v-if="busy" role="status">正在明确读取或提交邀请，请等待。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
