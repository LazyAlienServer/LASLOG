<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import {
  fetchProjectSuspension,
  fetchProjectRestriction,
  changeProjectSuspension,
  changeProjectRestriction,
  fetchSettingsOperationByKey,
} from '~/utils/project-settings'
import type { ProjectSuspension, ProjectRestriction, SettingsReceipt, SettingsAction } from '~/utils/project-settings'
import type { InterventionContext } from '~/utils/project-owners'

const props = defineProps<{ projectId?: string; disabled?: boolean }>()
const emit = defineEmits<{ changed: [] }>()
const instanceId = useId()

interface Command {
  suspension: ProjectSuspension | null
  restriction: ProjectRestriction | null
  imposed: boolean
  until: string | null
  context: InterventionContext
  reason: string
  key: string
}

const principalId = ref('')
const suspension = shallowRef<ProjectSuspension | null>(null)
const restriction = shallowRef<ProjectRestriction | null>(null)
const imposed = ref(true)
const until = ref('')
const context = ref<InterventionContext>('OWNER_REQUEST')
const reason = ref('')
const command = shallowRef<Command | null>(null)
const receipt = shallowRef<SettingsReceipt | null>(null)
const confirmed = ref(false)
const retryConfirmed = ref(false)
const busy = ref(false)
const error = ref('')
let generation = 0

function clear() {
  generation++
  suspension.value = null
  restriction.value = null
  command.value = null
  receipt.value = null
  confirmed.value = false
  retryConfirmed.value = false
  reason.value = ''
  until.value = ''
  busy.value = false
  error.value = ''
}

async function inspect() {
  if (busy.value || props.disabled || command.value) return
  const current = ++generation
  suspension.value = null
  restriction.value = null
  confirmed.value = false
  busy.value = true
  error.value = ''
  try {
    if (props.projectId) {
      const result = await fetchProjectSuspension(props.projectId)
      if (current === generation) {
        suspension.value = result
        imposed.value = !result.imposed
      }
    } else {
      const result = await fetchProjectRestriction(principalId.value.trim())
      if (current === generation) {
        restriction.value = result
        imposed.value = !result.imposed
      }
    }
  } catch {
    if (current === generation) error.value = '当前平台治理对象或其稳定版本尚未确认，不提供旧目标操作。'
  } finally {
    if (current === generation) busy.value = false
  }
}

function expected(original: Command): SettingsAction {
  return original.suspension
    ? original.imposed
      ? 'PROJECT_SUSPENSION_IMPOSED'
      : 'PROJECT_SUSPENSION_LIFTED'
    : original.imposed
      ? 'PROJECT_CREATION_RESTRICTED'
      : 'PROJECT_CREATION_RESTRICTION_LIFTED'
}

async function submit(retry = false) {
  if (busy.value) return
  const original = retry
    ? command.value
    : !props.disabled && confirmed.value && !command.value && (suspension.value || restriction.value)
      ? {
          suspension: suspension.value,
          restriction: restriction.value,
          imposed: imposed.value,
          until: until.value.trim() || null,
          context: context.value,
          reason: reason.value,
          key: crypto.randomUUID(),
        }
      : null
  if (!original || (retry && !retryConfirmed.value)) return
  const current = ++generation
  command.value = original
  confirmed.value = false
  retryConfirmed.value = false
  busy.value = true
  error.value = ''
  receipt.value = null
  emit('changed')
  try {
    const result = original.suspension
      ? await changeProjectSuspension(
          original.suspension,
          original.imposed,
          original.until,
          original.context,
          original.reason,
          original.key,
        )
      : original.restriction
        ? await changeProjectRestriction(
            original.restriction,
            original.imposed,
            original.until,
            original.reason,
            original.key,
          )
        : null
    if (!result) throw new Error('Missing checked restriction')
    if (current === generation) {
      receipt.value = result
      command.value = null
      suspension.value = null
      restriction.value = null
    }
  } catch (value) {
    if (current === generation) {
      if (value instanceof ApiFailure && value.kind === 'http' && value.status !== null && value.status < 500) {
        command.value = null
        suspension.value = null
        restriction.value = null
        error.value = '当前平台权限、版本、状态或理由拒绝操作，请重查再确认；没有自动重放。'
      } else error.value = '平台治理结果未知，可能已提交；原键读取或明确原样重试，不新建命令。'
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
    const result = await fetchSettingsOperationByKey(
      original.key,
      original.suspension?.projectId ?? null,
      expected(original),
      original.restriction?.principalId ?? null,
    )
    if (current === generation) {
      receipt.value = result
      command.value = null
      emit('changed')
    }
  } catch (value) {
    if (current === generation) {
      if (value instanceof ApiFailure && [401, 403].includes(value.status ?? 0)) command.value = null
      error.value = '原平台治理回执不可确认，不代表未执行；未新建操作。'
    }
  } finally {
    if (current === generation) busy.value = false
  }
}

watch(principalId, clear, { flush: 'sync' })
watch([imposed, until, context, reason], () => {
  confirmed.value = false
})
watch(() => props.projectId, clear, { flush: 'sync' })
onBeforeUnmount(clear)
</script>

<template>
  <section class="entry-panel" :aria-labelledby="`${instanceId}-heading`" :aria-busy="busy">
    <h3 :id="`${instanceId}-heading`">{{ projectId ? '平台项目暂停（独立叠加）' : '平台项目创建限制' }}</h3>
    <p>{{ projectId ? '暂停保留原ACTIVE／ARCHIVED与可见性，只结束普通读取／修改；解除或到期不授新权。存储标记不是当前生效状态。' : '只限制此已知本地主体新建项目，不移除其已有项目权限。可有明确期限或无期限，不能用SSO状态替代。' }}</p>
    <template v-if="!projectId">
      <label :for="`${instanceId}-principal`">已知本地治理主体引用</label>
      <input :id="`${instanceId}-principal`" v-model="principalId" :disabled="busy || !!command" autocomplete="off" />
    </template>
    <button
      class="button secondary"
      :disabled="busy || disabled || !!command || (!projectId && !principalId)"
      @click="inspect"
    >检查平台项目治理当前版本</button>
    <form v-if="(suspension || restriction) && !command" class="entry-confirm" @submit.prevent="submit()">
      <p>原标记 {{ suspension?.imposed ?? restriction?.imposed }} · 原截止 {{ suspension?.until ?? restriction?.until ?? '无期限' }} · 当前版本 {{ suspension?.managementVersion ?? restriction?.revision }}。</p>
      <label class="checkbox-label">
        <input v-model="imposed" type="checkbox" :disabled="busy || disabled" />施加限制（关闭为解除，解除不授新权）</label>
      <label :for="`${instanceId}-until`">期限UTC（留空无期限；解除必为null）</label>
      <input :id="`${instanceId}-until`" v-model="until" :disabled="busy || disabled || !imposed" autocomplete="off" />
      <template v-if="projectId">
        <label :for="`${instanceId}-context`">明确干预背景</label>
        <select :id="`${instanceId}-context`" v-model="context" :disabled="busy || disabled">
          <option value="VIOLATION">违规</option>
          <option value="SECURITY_EVENT">安全事件</option>
          <option value="OWNER_UNAVAILABLE">负责人不可用</option>
          <option value="DISPUTE">争议</option>
          <option value="OWNER_REQUEST">负责人请求</option>
        </select>
      </template>
      <label :for="`${instanceId}-reason`">平台治理理由（必填单行，最多512码点）</label>
      <input :id="`${instanceId}-reason`" v-model="reason" :disabled="busy || disabled" autocomplete="off" />
      <label class="checkbox-label">
        <input v-model="confirmed" type="checkbox" :disabled="busy || disabled" />确认仅对已检查的精确对象及版本施加／解除所选限制，不改变项目底层生命周期或既有主体权限。</label>
      <button class="button secondary" :disabled="busy || disabled || !confirmed || !reason.trim()">明确提交平台项目限制</button>
    </form>
    <div v-if="command" class="entry-confirm">
      <p>保留原平台限制命令，只在内存。</p>
      <button class="button secondary" :disabled="busy" @click="lookup">按原操作键只读检查平台限制</button>
      <label class="checkbox-label">
        <input v-model="retryConfirmed" type="checkbox" :disabled="busy" />确认只重试同一原对象、期限、理由与版本及操作键。</label>
      <button class="button secondary" :disabled="busy || !retryConfirmed" @click="submit(true)">明确重试原平台限制</button>
      <button class="button secondary" :disabled="busy" @click="clear">放弃内存限制命令（不撤回已提交结果）</button>
    </div>
    <p v-if="receipt" role="status">原平台限制回执 {{ receipt.action }} · {{ receipt.operationId }}。须重查当前状态；通知意图不是投递。</p>
    <p v-if="busy" role="status">正在检查或提交平台限制。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
