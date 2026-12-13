<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchProjectExitImpact, fetchProjectOperationByKey, leaveProjectMembership } from '~/utils/project-invitations'
import type { ProjectExitImpact, ProjectReceipt } from '~/utils/project-invitations'

const props = defineProps<{ projectId: string }>()
const checked = shallowRef<ProjectExitImpact | null>(null)
const command = shallowRef<{ checked: ProjectExitImpact; key: string } | null>(null)
const receipt = shallowRef<ProjectReceipt | null>(null)
const confirmed = ref(false)
const retryConfirmed = ref(false)
const busy = ref(false)
const error = ref('')
let generation = 0

function clear() {
  generation++
  checked.value = null
  command.value = null
  receipt.value = null
  confirmed.value = false
  retryConfirmed.value = false
  busy.value = false
  error.value = ''
}

async function inspect() {
  if (busy.value) return
  const current = ++generation
  checked.value = null
  confirmed.value = false
  busy.value = true
  error.value = ''
  try {
    const result = await fetchProjectExitImpact(props.projectId)
    if (current === generation) checked.value = result
  } catch {
    if (current === generation) {
      command.value = null
      error.value = '当前本人项目成员关系不可确认，不能以SSO主体或显示名替代。请重新检查。'
    }
  } finally {
    if (current === generation) busy.value = false
  }
}

async function submit(retry = false) {
  if (busy.value) return
  const original = retry
    ? command.value
    : checked.value && !checked.value.owner && confirmed.value && !command.value
      ? { checked: checked.value, key: crypto.randomUUID() }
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
  try {
    const result = await leaveProjectMembership(original.checked, original.key)
    if (current === generation) {
      receipt.value = result
      command.value = null
    }
  } catch (value) {
    if (current === generation) {
      if (value instanceof ApiFailure && value.kind === 'http' && value.status !== null && value.status < 500) {
        command.value = null
        error.value = '退出被当前权限、状态或版本拒绝，请重新检查；不会自动重试或转移负责人。'
      } else error.value = '退出结果未知，可能已提交；可只读检查原操作键或明确重试相同原命令。'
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
      result.targetId !== original.checked.membershipId ||
      result.action !== 'MEMBERSHIP_LEFT'
    )
      throw new Error('Foreign exit receipt')
    if (current === generation) {
      receipt.value = result
      command.value = null
      checked.value = null
    }
  } catch (value) {
    if (current === generation) {
      if (value instanceof ApiFailure && [401, 403].includes(value.status ?? 0)) {
        command.value = null
        checked.value = null
        retryConfirmed.value = false
      }
      error.value = '原退出回执暂不可读，不代表未退出；未提交新命令。'
    }
  } finally {
    if (current === generation) busy.value = false
  }
}

watch(() => props.projectId, clear, { flush: 'sync' })
onBeforeUnmount(clear)
</script>

<template>
  <section class="entry-panel" aria-labelledby="project-membership-exit-heading" :aria-busy="busy">
    <h3 id="project-membership-exit-heading">本人项目成员退出</h3>
    <p>只检查本人精确成员关系，不读取私有名册或管理资料。成员退出会结束其依赖的普通角色及管理员分配，不删除共享内容。</p>
    <button class="button secondary" :disabled="busy" @click="inspect">检查本人所选项目退出影响</button>
    <form v-if="checked && !command" class="entry-confirm" @submit.prevent="submit()">
      <p>本人成员关系 {{ checked.membershipId }} · 治理版本 {{ checked.managementVersion }}。</p>
      <p v-if="checked.owner">当前为负责人，{{ checked.lastOwner ? '最后负责人不得退出。' : '必须使用独立负责人退出流程，不能通过普通成员退出结束所有权。' }}</p>
      <template v-else>
        <label class="checkbox-label">
          <input v-model="confirmed" type="checkbox" :disabled="busy" />确认仅结束本人已检查的项目成员关系和依赖分配，不删除共享内容。</label>
        <button class="button secondary" :disabled="busy || !confirmed">明确退出本人项目成员关系</button>
      </template>
    </form>
    <div v-if="command" class="entry-confirm">
      <p>保留的原退出关系 {{ command.checked.membershipId }}；只在内存。</p>
      <button class="button secondary" :disabled="busy" @click="lookup">按原操作键只读检查本人退出</button>
      <label class="checkbox-label">
        <input v-model="retryConfirmed" type="checkbox" :disabled="busy" />确认只重试同一原关系、版本及操作键。</label>
      <button class="button secondary" :disabled="busy || !retryConfirmed" @click="submit(true)">明确重试原本人退出</button>
      <button class="button secondary" :disabled="busy" @click="clear">放弃内存退出命令（不撤回已提交结果）</button>
    </div>
    <p
      v-if="receipt"
      role="status"
    >本人退出原回执 {{ receipt.operationId }} · 已结束关系 {{ receipt.targetId }}。回执不是当前详情；通知意图不等已投递。</p>
    <p v-if="busy" role="status">正在明确检查或提交本人退出。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
