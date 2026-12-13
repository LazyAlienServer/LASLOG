<script setup lang="ts">
import { personName } from '~/utils/known-principals'
import { ApiFailure } from '~/utils/api'
import { fetchProjectRemovalImpact, fetchProjectOperationByKey, removeProjectMember } from '~/utils/project-invitations'
import type { ProjectRemovalImpact, ProjectReceipt, MembershipIntervention } from '~/utils/project-invitations'
import type { ProjectGovernance, ProjectAuthority, ProjectMember } from '~/utils/projects'
import { normalizeServerText } from '~/utils/servers'
import type { InterventionContext } from '~/utils/project-owners'

const props = defineProps<{
  checked: ProjectGovernance
  authority: ProjectAuthority
  member: ProjectMember
  disabled?: boolean
  intervention?: boolean
}>()
const emit = defineEmits<{ changed: [] }>()
const impact = shallowRef<ProjectRemovalImpact | null>(null)
const command = shallowRef<{
  impact: ProjectRemovalImpact
  revoke: boolean
  reason: string | null
  intervention?: MembershipIntervention
  key: string
} | null>(null)
const receipt = shallowRef<ProjectReceipt | null>(null)
const reason = ref('')
const revoke = ref(false)
const confirmed = ref(false)
const retryConfirmed = ref(false)
const busy = ref(false)
const error = ref('')
let generation = 0
const context = ref<InterventionContext>('OWNER_REQUEST')

function clear() {
  generation++
  impact.value = null
  command.value = null
  receipt.value = null
  reason.value = ''
  revoke.value = false
  confirmed.value = false
  retryConfirmed.value = false
  busy.value = false
  error.value = ''
}

async function inspect() {
  if (busy.value || command.value || props.disabled) return
  const current = ++generation
  impact.value = null
  confirmed.value = false
  busy.value = true
  error.value = ''
  try {
    const result = await fetchProjectRemovalImpact(props.checked.projectId, props.member.principalId)
    if (
      result.membershipId !== props.member.membershipId ||
      result.managementVersion !== props.checked.managementVersion ||
      result.ownerSetVersion !== props.checked.ownerSetVersion
    )
      throw new Error('Changed removal target')
    if (current === generation) impact.value = result
  } catch {
    if (current === generation) error.value = '目标影响或当前治理版本已变化，请重新检查项目；不提供未经检查的移除。'
  } finally {
    if (current === generation) busy.value = false
  }
}

async function submit(retry = false) {
  if (busy.value) return
  let original = command.value
  if (retry) {
    if (!original || !retryConfirmed.value) return
  } else {
    if (
      props.disabled ||
      !impact.value?.removable ||
      !confirmed.value ||
      command.value ||
      (!props.intervention &&
        (!props.authority.memberManage || !props.authority.mutable || props.authority.platformReview))
    )
      return
    let normalized: string | null
    try {
      normalized = normalizeServerText(reason.value, 512, !props.authority.owner, false)
    } catch {
      error.value = '受委派管理员移除必须给出理由，最多512个Unicode码点的单行纯文本。'
      return
    }
    if (impact.value.requiresAdministratorRevocation && !revoke.value) return
    original = {
      impact: impact.value,
      revoke: revoke.value,
      reason: normalized,
      intervention: props.intervention
        ? { checked: props.checked, context: context.value, reason: normalized ?? '' }
        : undefined,
      key: crypto.randomUUID(),
    }
  }
  if (!original) return
  const current = ++generation
  command.value = original
  impact.value = null
  receipt.value = null
  busy.value = true
  error.value = ''
  emit('changed')
  try {
    const result = await removeProjectMember(
      original.impact,
      original.revoke,
      original.reason,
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
        error.value = '移除被拒绝或版本已变化，请重查项目及目标后重新确认；没有自动重放。'
      } else error.value = '移除结果尚未确认，可能已提交。请只读检查原操作键或明确重试原命令。'
    }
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
    if (
      result.action !== (original.intervention ? 'PROJECT_MEMBER_REMOVED' : 'MEMBER_REMOVED') ||
      result.projectId !== original.impact.projectId ||
      result.targetId !== original.impact.membershipId
    )
      throw new Error('Foreign removal receipt')
    if (current === generation) {
      receipt.value = result
      command.value = null
      emit('changed')
    }
  } catch (value) {
    if (current === generation) {
      if (value instanceof ApiFailure && [401, 403].includes(value.status ?? 0)) {
        command.value = null
        impact.value = null
        retryConfirmed.value = false
      }
      error.value = '没有取得原移除回执，不代表原移除未提交；未执行新命令。'
    }
  } finally {
    if (current === generation) busy.value = false
  }
}

watch([reason, revoke], () => {
  confirmed.value = false
})
watch(context, () => {
  confirmed.value = false
})
watch(() => props.member, clear, { flush: 'sync' })
onBeforeUnmount(clear)
</script>

<template>
  <section class="entry-panel" aria-labelledby="project-member-removal-heading" :aria-busy="busy">
    <h3 id="project-member-removal-heading">精确成员移除检查</h3>
    <p>目标主体 {{ personName(member) }}<template v-if="member.displayName && member.handle"> · @{{ member.handle }}</template> · 成员关系 {{ member.membershipId }}。负责人不走普通成员移除；受委派管理员不能移除本人、管理员同级或负责人。</p>
    <ProjectInterventionFields
      v-if="intervention"
      v-model:context="context"
      v-model:reason="reason"
      id-prefix="project-member-removal"
      :disabled="busy || disabled || !!command"
    />
    <button class="button secondary" :disabled="busy || disabled || !!command" @click="inspect">检查所选成员移除影响</button>
    <form v-if="impact && !command" class="entry-confirm" @submit.prevent="submit()">
      <p>可移除 {{ impact.removable ? '是' : '否' }} · 管理员 {{ impact.administrator ? '是' : '否' }} · 负责人 {{ impact.owner ? '是' : '否' }}。</p>
      <template v-if="impact.removable">
        <p>结束成员关系会同时结束其依赖的普通角色与管理员分配。</p>
        <label v-if="impact.requiresAdministratorRevocation" class="checkbox-label">
          <input v-model="revoke" type="checkbox" :disabled="busy || disabled" />确认同一事务先撤销管理员分配，再结束此成员关系。</label>
        <template v-if="!intervention">
          <label for="project-member-removal-reason">移除理由（受委派管理员必填，负责人普通移除可不填）</label>
          <input id="project-member-removal-reason" v-model="reason" :disabled="busy || disabled" autocomplete="off" />
        </template>
        <label class="checkbox-label">
          <input v-model="confirmed" type="checkbox" :disabled="busy || disabled" />确认只移除已检查版本的此成员关系及其依赖分配，不移转负责人或共享内容。</label>
        <button
          class="button secondary"
          :disabled="busy || disabled || !confirmed || (impact.requiresAdministratorRevocation && !revoke)"
        >明确移除所选项目成员</button>
      </template>
    </form>
    <div v-if="command" class="entry-confirm">
      <p>保留原移除命令的成员关系 {{ command.impact.membershipId }}，只在内存。</p>
      <button class="button secondary" :disabled="busy" @click="lookup">按原操作键只读检查成员移除</button>
      <label class="checkbox-label">
        <input v-model="retryConfirmed" type="checkbox" :disabled="busy" />确认只重试相同原目标、版本、理由及操作键。</label>
      <button class="button secondary" :disabled="busy || !retryConfirmed" @click="submit(true)">明确重试原成员移除</button>
      <button class="button secondary" :disabled="busy" @click="clear">放弃内存移除命令（不撤回已提交结果）</button>
    </div>
    <p
      v-if="receipt"
      role="status"
    >成员移除原回执 {{ receipt.operationId }} · 终止成员关系 {{ receipt.targetId }}。仅通知意图已记录，不是当前详情。</p>
    <p v-if="busy" role="status">正在检查或提交成员移除。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
