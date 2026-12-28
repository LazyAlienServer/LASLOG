<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import type { InterventionContext } from '~/utils/project-owners'
import {
  fetchProjectDeletion,
  changeProjectDeletion,
  fetchSettingsOperationByKey,
  interveneProjectDeletion,
} from '~/utils/project-settings'
import type { ProjectDeletion, SettingsReceipt, SettingsAction } from '~/utils/project-settings'

const props = defineProps<{ projectId: string; owner: boolean; platformReview: boolean; disabled?: boolean }>()
const emit = defineEmits<{ changed: [] }>()

type Action = 'REQUEST' | 'CANCEL' | 'HOLD' | 'UNHOLD'

interface Command {
  checked: ProjectDeletion
  action: Action
  context: InterventionContext
  reason: string
  key: string
}

const checked = shallowRef<ProjectDeletion | null>(null)
const action = ref<Action>('REQUEST')
const context = ref<InterventionContext>('OWNER_REQUEST')
const reason = ref('')
const command = shallowRef<Command | null>(null)
const receipt = shallowRef<SettingsReceipt | null>(null)
const confirmed = ref(false)
const retryConfirmed = ref(false)
const busy = ref(false)
const error = ref('')
let generation = 0

const impact = useOperationImpact(() => {
  if (!checked.value || props.disabled || command.value || action.value !== 'REQUEST' || !actions.value.includes('REQUEST')) return null
  return {
    action: props.platformReview && !props.owner ? 'PROJECT_DELETE_INTERVENTION' : 'PROJECT_DELETE',
    scopeId: props.projectId, targetId: props.projectId,
    versions: [checked.value.managementVersion, checked.value.ownerSetVersion],
    intent: `${context.value}:${reason.value}`,
  }
}, () => { confirmed.value = false })

function clear() {
  generation++
  checked.value = null
  command.value = null
  receipt.value = null
  confirmed.value = false
  retryConfirmed.value = false
  reason.value = ''
  busy.value = false
  error.value = ''
}

const actions = computed<Action[]>(() => {
  if (!checked.value) return []
  const state = checked.value.deletion?.state
  if (!state || state === 'CANCELLED') return props.owner || props.platformReview ? ['REQUEST'] : []
  if (state === 'WAITING')
    return [
      ...(props.owner || props.platformReview ? ['CANCEL' as const] : []),
      ...(props.platformReview ? ['HOLD' as const] : []),
    ]
  if (state === 'HELD')
    return [
      ...(props.owner || props.platformReview ? ['CANCEL' as const] : []),
      ...(props.platformReview ? ['UNHOLD' as const] : []),
    ]
  return []
})

async function inspect() {
  if (busy.value || props.disabled || command.value) return
  const current = ++generation
  checked.value = null
  confirmed.value = false
  busy.value = true
  error.value = ''
  try {
    const result = await fetchProjectDeletion(props.projectId)
    if (current === generation) {
      checked.value = result
      action.value =
        result.deletion?.state === 'HELD' && props.platformReview
          ? 'UNHOLD'
          : result.deletion?.state === 'WAITING'
            ? props.owner
              ? 'CANCEL'
              : 'HOLD'
            : 'REQUEST'
    }
  } catch {
    if (current === generation) error.value = '当前删除请求或独立治理版本尚未确认，请重查；不能据HTTP状态声称删除完成。'
  } finally {
    if (current === generation) busy.value = false
  }
}

function expected(original: Command): SettingsAction {
  return original.action === 'REQUEST'
    ? 'PROJECT_DELETION_REQUEST'
    : original.action === 'CANCEL'
      ? 'PROJECT_DELETION_CANCEL'
      : original.action === 'HOLD'
        ? 'PROJECT_DELETION_HOLD'
        : 'PROJECT_DELETION_UNHOLD'
}

async function submit(retry = false) {
  if (busy.value) return
  if (!retry && action.value === 'REQUEST' && (!confirmed.value || !await impact.verify() || !confirmed.value)) return
  const original = retry
    ? command.value
    : checked.value && !props.disabled && confirmed.value && actions.value.includes(action.value) && !command.value
      ? {
          checked: checked.value,
          action: action.value,
          context: context.value,
          reason: reason.value,
          key: crypto.randomUUID(),
        }
      : null
  if (!original || (retry && !retryConfirmed.value)) return
  const current = ++generation
  command.value = original
  checked.value = null
  receipt.value = null
  confirmed.value = false
  retryConfirmed.value = false
  busy.value = true
  error.value = ''
  emit('changed')
  try {
    const result =
      props.platformReview && !props.owner && (original.action === 'REQUEST' || original.action === 'CANCEL')
        ? await interveneProjectDeletion(
            original.checked,
            original.action === 'CANCEL',
            original.context,
            original.reason,
            original.key,
          )
        : await changeProjectDeletion(
            original.checked,
            original.action,
            original.context,
            original.reason,
            original.key,
          )
    if (current === generation) {
      receipt.value = result
      command.value = null
    }
  } catch (value) {
    if (current === generation) {
      if (value instanceof ApiFailure && value.kind === 'http' && value.status !== null && value.status < 500) {
        command.value = null
        error.value =
          value.code === 'RECENT_AUTHENTICATION_REQUIRED'
            ? '发起永久删除需要本次登录近期密码；认证后重查再确认，不自动重放。'
            : '当前删除请求、权限或版本已拒绝，请重查再确认。'
      } else error.value = '删除治理结果未知，可能已提交；原键读取或明确原样重试，不是立即执行删除。'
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
      props.projectId,
      expected(original),
      original.action === 'REQUEST' ? undefined : original.checked.deletion!.requestId,
    )
    if (current === generation) {
      receipt.value = result
      command.value = null
      emit('changed')
    }
  } catch (value) {
    if (current === generation) {
      if (value instanceof ApiFailure && [401, 403].includes(value.status ?? 0)) command.value = null
      error.value = '原删除治理回执尚未确认，不代表未提交；没有新操作。'
    }
  } finally {
    if (current === generation) busy.value = false
  }
}

watch([action, context, reason], () => {
  confirmed.value = false
})
watch(() => props.projectId, clear, { flush: 'sync' })
onBeforeUnmount(clear)
</script>

<template>
  <section class="entry-panel" aria-labelledby="project-deletion-heading" :aria-busy="busy">
    <div v-if="platformReview && !owner" class="entry-confirm">
      <h4>平台代表项目明确删除干预</h4>
      <p>发起／取消走独立平台干预接口，必须具体背景和理由；发起仍须本次登录近期密码，不绕30天。暂缓与解除仍独立保原截止。</p>
      <RecentPasswordPanel return-to="/workspace" />
      <label for="project-deletion-intervention-context">平台删除干预背景</label>
      <select id="project-deletion-intervention-context" v-model="context" :disabled="busy || disabled || !!command">
        <option value="VIOLATION">违规</option>
        <option value="SECURITY_EVENT">安全事件</option>
        <option value="OWNER_UNAVAILABLE">负责人不可用</option>
        <option value="DISPUTE">争议</option>
        <option value="OWNER_REQUEST">负责人请求</option>
      </select>
      <label for="project-deletion-intervention-reason">平台删除干预理由（必填单行，最多512码点）</label>
      <input
        id="project-deletion-intervention-reason"
        v-model="reason"
        :disabled="busy || disabled || !!command"
        autocomplete="off"
      />
    </div>
    <h3 id="project-deletion-heading">独立30天永久删除治理</h3>
    <p>删除不是归档倒计时，也不要求先归档。任一负责人可独立发起，任一负责人可取消，平台可有理由暂缓；没有人工立即执行入口。发起需本次登录近期密码，取消／暂缓不加额外密码。</p>
    <RecentPasswordPanel v-if="owner" return-to="/workspace" />
    <button class="button secondary" :disabled="busy || disabled || !!command" @click="inspect">检查项目永久删除请求</button>
    <form v-if="checked && !command" class="entry-confirm" @submit.prevent="submit()">
      <p>治理版本 {{ checked.managementVersion }} · 负责人集合 {{ checked.ownerSetVersion }}</p>
      <p v-if="checked.deletion">请求 {{ checked.deletion.requestId }} · {{ checked.deletion.state }} · 请求版本 {{ checked.deletion.revision }} · 原截止 {{ checked.deletion.dueAt }}</p>
      <p v-else>尚无永久删除请求。</p>
      <p v-if="checked.deletion?.irreversibleAt">不可逆执行起点 {{ checked.deletion.irreversibleAt }}，不能取消或恢复。等待系统真实状态，不以入队或HTTP成功称已删除。</p>
      <template v-if="actions.length">
        <label for="project-deletion-action">明确删除治理操作</label>
        <select id="project-deletion-action" v-model="action" :disabled="busy || disabled">
          <option v-for="item in actions" :key="item" :value="item">{{ item }}</option>
        </select>
        <p v-if="action === 'HOLD' || action === 'UNHOLD'">暂缓不重置原30天截止；解除时若已到期可立即进入不可逆执行。</p>
        <template v-if="action === 'HOLD' || action === 'UNHOLD'">
          <label for="project-deletion-context">平台干预背景</label>
          <select id="project-deletion-context" v-model="context" :disabled="busy || disabled">
            <option value="VIOLATION">违规</option>
            <option value="SECURITY_EVENT">安全事件</option>
            <option value="OWNER_UNAVAILABLE">负责人不可用</option>
            <option value="DISPUTE">争议</option>
            <option value="OWNER_REQUEST">负责人请求</option>
          </select>
          <label for="project-deletion-reason">暂缓治理理由（单行必填，最多512码点）</label>
          <input id="project-deletion-reason" v-model="reason" :disabled="busy || disabled" autocomplete="off" />
        </template>
        <OperationImpact
          v-if="action === 'REQUEST'"
          inspectable
          :items="impact.reading.value?.items"
          :status="impact.status.value"
          :pending="impact.pending.value"
          :disabled="busy || disabled"
          @inspect="impact.inspect"
        />
        <label class="checkbox-label">
          <input v-model="confirmed" type="checkbox" :disabled="busy || disabled || (action === 'REQUEST' && (!impact.ready.value || impact.pending.value))" />确认对已检查的精确项目、删除请求及版本执行所选操作，理解原截止与不可逆边界。</label>
        <button class="button secondary" :disabled="busy || disabled || !confirmed || impact.pending.value">明确提交项目删除治理</button>
      </template>
    </form>
    <div v-if="command" class="entry-confirm">
      <p>原删除治理命令 {{ command.action }}，只在内存。</p>
      <button class="button secondary" :disabled="busy" @click="lookup">按原操作键只读检查删除治理</button>
      <label class="checkbox-label">
        <input v-model="retryConfirmed" type="checkbox" :disabled="busy" />确认只重试同一原请求、版本、背景理由与操作键。</label>
      <button class="button secondary" :disabled="busy || !retryConfirmed" @click="submit(true)">明确重试原项目删除治理</button>
      <button class="button secondary" :disabled="busy" @click="clear">放弃内存删除命令（不撤回已提交结果）</button>
    </div>
    <p
      v-if="receipt"
      role="status"
    >原删除治理回执 {{ receipt.action }} · {{ receipt.outcome }} · {{ receipt.operationId }}，不是已完成永久删除。需重查独立状态。</p>
    <p v-if="busy" role="status">正在明确检查或提交删除治理。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
