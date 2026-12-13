<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchProjectOwners, interveneProjectOwner, fetchOwnerOperationByKey } from '~/utils/project-owners'
import type { InterventionContext, OwnerReceipt, ProjectOwner } from '~/utils/project-owners'
import type { ProjectGovernance } from '~/utils/projects'

const props = defineProps<{ checked: ProjectGovernance; disabled?: boolean }>()
const emit = defineEmits<{ changed: [] }>()

interface Command {
  checked: ProjectGovernance
  action: 'REPLACEMENT' | 'REMOVAL'
  target: string
  context: InterventionContext
  reason: string
  key: string
}

const owners = shallowRef<{ items: ProjectOwner[]; nextCursor: string | null } | null>(null)
const action = ref<Command['action']>('REMOVAL')
const target = ref('')
const context = ref<InterventionContext>('OWNER_UNAVAILABLE')
const reason = ref('')
const confirmed = ref(false)
const retryConfirmed = ref(false)
const command = shallowRef<Command | null>(null)
const receipt = shallowRef<OwnerReceipt | null>(null)
const busy = ref(false)
const error = ref('')
let generation = 0

function clear() {
  generation++
  owners.value = null
  target.value = ''
  reason.value = ''
  command.value = null
  receipt.value = null
  confirmed.value = false
  retryConfirmed.value = false
  busy.value = false
  error.value = ''
}

async function read(next = false) {
  if (busy.value || props.disabled || command.value || (next && !owners.value?.nextCursor)) return
  const cursor = next ? owners.value!.nextCursor : null
  const current = ++generation
  owners.value = null
  confirmed.value = false
  busy.value = true
  error.value = ''
  try {
    const result = await fetchProjectOwners(props.checked.projectId, cursor)
    if (current === generation) owners.value = result
  } catch {
    if (current === generation) error.value = '当前负责人范围不可审阅，不能猜测或按旧集合强制移除。'
  } finally {
    if (current === generation) busy.value = false
  }
}

async function submit(retry = false) {
  if (busy.value) return
  const original = retry
    ? command.value
    : !props.disabled && confirmed.value && !command.value
      ? {
          checked: props.checked,
          action: action.value,
          target: target.value.trim(),
          context: context.value,
          reason: reason.value,
          key: crypto.randomUUID(),
        }
      : null
  if (!original || (retry && !retryConfirmed.value)) return
  if (!retry && original.action === 'REMOVAL' && !owners.value?.items.some(row => row.principalId === original.target))
    return
  if (
    !retry &&
    original.action === 'REPLACEMENT' &&
    (!owners.value || owners.value.items.length || owners.value.nextCursor || !original.checked.archiveReason)
  )
    return
  const current = ++generation
  command.value = original
  busy.value = true
  confirmed.value = false
  retryConfirmed.value = false
  error.value = ''
  receipt.value = null
  emit('changed')
  try {
    const result = await interveneProjectOwner(
      original.checked,
      original.action,
      original.target,
      original.context,
      original.reason,
      original.checked.archiveReason,
      original.key,
    )
    if (current === generation) {
      receipt.value = result
      command.value = null
      owners.value = null
    }
  } catch (value) {
    if (current === generation) {
      if (value instanceof ApiFailure && value.kind === 'http' && value.status !== null && value.status < 500) {
        command.value = null
        error.value = '当前密码、权限、负责人集合、生命周期或理由拒绝干预。重新检查并明确确认；不自动重放。'
      } else error.value = '干预结果未知，可能已提交；保留原命令仅供原键只读查询或明确原样重试。'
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
    const result = await fetchOwnerOperationByKey(
      original.key,
      original.checked.projectId,
      original.action === 'REPLACEMENT' ? 'OWNER_REPLACEMENT' : 'OWNER_REMOVAL',
      original.target,
    )
    if (current === generation) {
      receipt.value = result
      command.value = null
      emit('changed')
    }
  } catch (value) {
    if (current === generation) {
      if (value instanceof ApiFailure && [401, 403].includes(value.status ?? 0)) command.value = null
      error.value = '原干预回执不可确认，不代表未执行；没有新干预。'
    }
  } finally {
    if (current === generation) busy.value = false
  }
}

watch([action, target, context, reason], () => {
  confirmed.value = false
})
watch(() => props.checked, clear, { flush: 'sync' })
onBeforeUnmount(clear)
</script>

<template>
  <section class="entry-panel" aria-labelledby="project-owner-intervention-heading" :aria-busy="busy">
    <h3 id="project-owner-intervention-heading">平台明确所有权干预（独立于审阅）</h3>
    <p>此处不是普通负责人编辑。替换／强制移除均需当前登录最近15分钟密码、具体干预背景、理由、通知与审计；不会自动恢复归档、解除暂停或重置删除。</p>
    <RecentPasswordPanel return-to="/workspace" />
    <button class="button secondary" :disabled="busy || disabled || !!command" @click="read()">审阅干预目标的当前负责人</button>
    <div v-if="owners" class="entry-confirm">
      <p v-if="!owners.items.length && !owners.nextCursor">本次完整负责人查询为空。</p>
      <div v-for="row in owners.items" :key="row.principalId">
        <p>当前负责人 {{ row.principalId }}</p>
        <button
          class="button secondary"
          :disabled="busy || disabled || !!command"
          @click="target = row.principalId; action = 'REMOVAL'"
        >选择强制移除负责人 {{ row.principalId }}</button>
      </div>
      <button
        v-if="owners.nextCursor"
        class="button secondary"
        :disabled="busy || disabled"
        @click="read(true)"
      >读取下一页干预负责人</button>
    </div>
    <form v-if="!command" class="entry-confirm" @submit.prevent="submit()">
      <label for="owner-intervention-action">明确干预类型</label>
      <select id="owner-intervention-action" v-model="action" :disabled="busy || disabled">
        <option value="REMOVAL">强制移除所选负责人（保最后负责人）</option>
        <option value="REPLACEMENT">零负责人归档的明确替补</option>
      </select>
      <template v-if="action === 'REPLACEMENT'">
        <p>仅允许已检查的零负责人且归档原因为 {{ checked.archiveReason ?? '未取得合格原因为不可替补' }}。已知目标须当前合格平台成员；如不是本项目成员，将仅在此窄恢复事务中建立成员关系及负责人来源。</p>
        <label for="owner-replacement-target">已知本地替补主体引用</label>
        <input id="owner-replacement-target" v-model="target" :disabled="busy || disabled" autocomplete="off" />
      </template>
      <p v-else>所选移除主体 {{ target || '尚未选择' }}；最后负责人不能强制移除。</p>
      <label for="owner-intervention-context">具体干预背景</label>
      <select id="owner-intervention-context" v-model="context" :disabled="busy || disabled">
        <option value="VIOLATION">违规</option>
        <option value="SECURITY_EVENT">安全事件</option>
        <option value="OWNER_UNAVAILABLE">负责人不可用</option>
        <option value="DISPUTE">争议</option>
        <option value="OWNER_REQUEST">负责人请求</option>
      </select>
      <label for="owner-intervention-reason">干预理由（必填单行，最多512个Unicode码点）</label>
      <input id="owner-intervention-reason" v-model="reason" :disabled="busy || disabled" autocomplete="off" />
      <label class="checkbox-label">
        <input v-model="confirmed" type="checkbox" :disabled="busy || disabled" />确认以平台明确干预所检查的精确负责人／零负责人归档，不冒充原负责人，不自动恢复其它状态。</label>
      <button
        class="button secondary"
        :disabled="busy || disabled || !confirmed || !target || !reason.trim()"
      >明确提交平台所有权干预</button>
    </form>
    <div v-if="command" class="entry-confirm">
      <p>原干预 {{ command.action }} · {{ command.target }}，只在内存。</p>
      <button class="button secondary" :disabled="busy" @click="lookup">按原操作键只读检查所有权干预</button>
      <label class="checkbox-label">
        <input v-model="retryConfirmed" type="checkbox" :disabled="busy" />确认只重试同一原背景、理由、目标、版本及操作键。</label>
      <button class="button secondary" :disabled="busy || !retryConfirmed" @click="submit(true)">明确重试原所有权干预</button>
      <button class="button secondary" :disabled="busy" @click="clear">放弃内存干预命令（不撤回已提交结果）</button>
    </div>
    <p
      v-if="receipt"
      role="status"
    >原干预回执 {{ receipt.action }} · {{ receipt.outcome }} · {{ receipt.operationId }}。需重查治理；通知意图不是投递。</p>
    <p v-if="busy" role="status">正在审阅或明确提交平台干预。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
