<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import {
  fetchProjectInvitationTargets,
  fetchProjectOperationByKey,
  issueProjectInvitation,
} from '~/utils/project-invitations'
import type { ProjectReceipt, MembershipIntervention } from '~/utils/project-invitations'
import type { ProjectGovernance } from '~/utils/projects'
import { personName } from '~/utils/known-principals'
import type { KnownPrincipals, KnownPrincipal } from '~/utils/known-principals'
import type { InterventionContext } from '~/utils/project-owners'

const props = defineProps<{ checked: ProjectGovernance; disabled?: boolean; intervention?: boolean }>()
const emit = defineEmits<{ changed: [] }>()
const targets = shallowRef<KnownPrincipals | null>(null)
const selected = shallowRef<KnownPrincipal | null>(null)
const command = shallowRef<{
  checked: ProjectGovernance
  target: KnownPrincipal
  intervention?: MembershipIntervention
  key: string
} | null>(null)
const receipt = shallowRef<ProjectReceipt | null>(null)
const confirmed = ref(false)
const retryConfirmed = ref(false)
const busy = ref(false)
const error = ref('')
let generation = 0
const context = ref<InterventionContext>('OWNER_REQUEST')
const reason = ref('')
const query = ref('')
let activeQuery = ''

function clear() {
  generation++
  targets.value = null
  selected.value = null
  command.value = null
  confirmed.value = false
  retryConfirmed.value = false
  receipt.value = null
  error.value = ''
  busy.value = false
}

async function load(next = false) {
  if (busy.value || props.disabled || command.value || (next && !targets.value?.nextCursor)) return
  if (!next) activeQuery = query.value.trim()
  const cursor = next ? targets.value!.nextCursor : null
  const current = ++generation
  targets.value = null
  selected.value = null
  confirmed.value = false
  busy.value = true
  error.value = ''
  try {
    const result = await fetchProjectInvitationTargets(props.checked.projectId, cursor, activeQuery)
    if (current === generation) targets.value = result
  } catch {
    if (current === generation) {
      command.value = null
      error.value = '当前项目邀请目的的本地主体尚不可读，不能用服务器grant目录或SSO搜索替代。'
    }
  } finally {
    if (current === generation) busy.value = false
  }
}

async function submit(retry = false) {
  if (busy.value) return
  if (!retry && props.disabled) return
  const original = retry
    ? command.value
    : selected.value && confirmed.value && !command.value
      ? {
          checked: props.checked,
          target: selected.value,
          intervention: props.intervention
            ? { checked: props.checked, context: context.value, reason: reason.value }
            : undefined,
          key: crypto.randomUUID(),
        }
      : null
  if (!original || (retry && !retryConfirmed.value)) return
  const current = ++generation
  command.value = original
  selected.value = null
  targets.value = null
  confirmed.value = false
  retryConfirmed.value = false
  busy.value = true
  receipt.value = null
  error.value = ''
  emit('changed')
  try {
    const result = await issueProjectInvitation(
      original.checked,
      original.target.principalId,
      original.key,
      original.intervention,
    )
    if (current === generation) {
      receipt.value = result
      command.value = null
      emit('changed')
    }
  } catch (value) {
    if (current === generation) {
      if (value instanceof ApiFailure && value.kind === 'http' && value.status !== null && value.status < 500) {
        command.value = null
        error.value = '当前权限、目标或版本拒绝本次邀请；请重查项目并重新确认，不自动重发。'
      } else error.value = '签发结果尚未确认，可能已提交。只能只读检查原操作键或明确重试原命令，不能自动新建邀请。'
    }
  } finally {
    if (current === generation) busy.value = false
  }
}

async function lookup() {
  if (!command.value || busy.value) return
  const original = command.value
  const current = ++generation
  busy.value = true
  error.value = ''
  try {
    const result = await fetchProjectOperationByKey(original.key)
    if (
      result.projectId !== original.checked.projectId ||
      result.action !== (original.intervention ? 'PROJECT_MEMBER_INVITATION_ISSUED' : 'INVITATION_ISSUED')
    )
      throw new Error('Wrong original issue receipt')
    if (current === generation) {
      receipt.value = result
      command.value = null
      emit('changed')
    }
  } catch (value) {
    if (current === generation) {
      if (value instanceof ApiFailure && [401, 403].includes(value.status ?? 0)) {
        command.value = null
        selected.value = null
        targets.value = null
        retryConfirmed.value = false
      }
      error.value = '未取得原签发回执，不代表未签发；没有新建或重放邀请。'
    }
  } finally {
    if (current === generation) busy.value = false
  }
}

watch(() => props.checked, clear, { flush: 'sync' })
watch([context, reason], () => {
  confirmed.value = false
})
watch(
  query,
  () => {
    targets.value = null
    selected.value = null
    confirmed.value = false
    error.value = ''
  },
  { flush: 'sync' },
)
onBeforeUnmount(clear)
</script>

<template>
  <section class="entry-panel" aria-labelledby="project-invitation-issue-heading" :aria-busy="busy">
    <h3 id="project-invitation-issue-heading">签发7天定向成员邀请</h3>
    <p>选择此项目邀请目的可用的已知本地主体，包括访客；只有接受时的当前平台成员才能加入。签发不建立成员关系或角色，不转移邀请。</p>
    <ProjectInterventionFields
      v-if="intervention"
      v-model:context="context"
      v-model:reason="reason"
      id-prefix="project-invitation-issue"
      :disabled="busy || disabled || !!command"
    />
    <form class="entry-form" @submit.prevent="load()">
      <label for="project-invitation-query">按 @handle 或昵称查找项目邀请目标</label>
      <input
        id="project-invitation-query"
        v-model="query"
        maxlength="64"
        autocomplete="off"
        :disabled="busy || disabled || !!command"
      />
      <button class="button secondary" :disabled="busy || disabled || !!command">搜索项目邀请目标</button>
    </form>
    <div v-if="targets" class="entry-confirm">
      <p v-if="!targets.items.length" role="status">当前项目没有匹配的可邀请人员。</p>
      <div v-for="target in targets.items" :key="target.principalId">
        <p>{{ target.kind === 'MEMBER' ? '成员' : '访客' }}<template v-if="target.displayName && target.handle"> · @{{ target.handle }}</template>
        </p>
        <button
          class="button secondary"
          :disabled="busy || disabled || !!command"
          @click="selected = target; confirmed = false"
        >选择邀请主体 {{ personName(target) }}</button>
      </div>
      <button
        v-if="targets.nextCursor"
        class="button secondary"
        :disabled="busy || disabled"
        @click="load(true)"
      >读取下一页可邀请主体</button>
    </div>
    <form v-if="selected && !command" class="entry-confirm" @submit.prevent="submit()">
      <p>已选本地主体 {{ personName(selected) }}<template v-if="selected.displayName && selected.handle"> · @{{ selected.handle }}</template> · 所选项目 {{ checked.projectId }} · 治理版本 {{ checked.managementVersion }}</p>
      <label class="checkbox-label">
        <input v-model="confirmed" type="checkbox" :disabled="busy || disabled" />确认只向此已知主体签发7天定向邀请，不授予成员关系或角色。</label>
      <button class="button secondary" :disabled="busy || disabled || !confirmed">明确签发项目成员邀请</button>
    </form>
    <div v-if="command" class="entry-confirm">
      <p>原签发目标 {{ personName(command.target) }}，原治理版本 {{ command.checked.managementVersion }}；命令仅在内存。</p>
      <button class="button secondary" :disabled="busy" @click="lookup">按原操作键只读检查签发回执</button>
      <label class="checkbox-label">
        <input v-model="retryConfirmed" type="checkbox" :disabled="busy" />确认仅重试相同原目标、版本及操作键，不新建命令。</label>
      <button class="button secondary" :disabled="busy || !retryConfirmed" @click="submit(true)">明确重试原邀请签发</button>
      <button class="button secondary" :disabled="busy" @click="clear">放弃内存签发命令（不撤回已提交结果）</button>
    </div>
    <p
      v-if="receipt"
      role="status"
    >签发原回执 {{ receipt.operationId }} · 邀请引用 {{ receipt.targetId }}。只记录通知意图，不是当前详情或通知已投递。</p>
    <p v-if="busy" role="status">正在检查或签发，请等待。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
