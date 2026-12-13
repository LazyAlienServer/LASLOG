<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import type { ProjectGovernance } from '~/utils/projects'
import {
  fetchProjectProfile,
  updateProjectProfile,
  fetchProjectProfileOperation,
  projectProfileText,
} from '~/utils/project-profile'
import type { ProjectProfile, ProjectProfileReceipt, ProfileIntervention } from '~/utils/project-profile'
import type { InterventionContext } from '~/utils/project-owners'

const props = defineProps<{
  governance: ProjectGovernance
  disabled?: boolean
  readOnly?: boolean
  intervention?: boolean
}>()
const emit = defineEmits<{ changed: [] }>()

interface Command {
  checked: ProjectProfile
  governance: ProjectGovernance
  name: string
  summary: string | null
  intervention?: ProfileIntervention
  key: string
}

const checked = shallowRef<ProjectProfile | null>(null)
const command = shallowRef<Command | null>(null)
const receipt = shallowRef<ProjectProfileReceipt | null>(null)
const name = ref('')
const summary = ref('')
const context = ref<InterventionContext>('OWNER_REQUEST')
const reason = ref('')
const confirmed = ref(false)
const retryConfirmed = ref(false)
const busy = ref(false)
const error = ref('')
let generation = 0
const valid = computed(() => {
  try {
    projectProfileText(name.value, summary.value)
    return true
  } catch {
    return false
  }
})

function clear() {
  generation++
  checked.value = null
  command.value = null
  receipt.value = null
  name.value = ''
  summary.value = ''
  reason.value = ''
  confirmed.value = false
  retryConfirmed.value = false
  busy.value = false
  error.value = ''
}

async function inspect() {
  if (busy.value || props.disabled || command.value) return
  const current = ++generation
  checked.value = null
  confirmed.value = false
  busy.value = true
  error.value = ''
  try {
    const result = await fetchProjectProfile(props.governance.projectId)
    if (result.revision !== props.governance.managementVersion) throw new Error('Project changed during inspection')
    if (current === generation) {
      checked.value = result
      name.value = result.name
      summary.value = result.summary ?? ''
    }
  } catch {
    if (current === generation) {
      name.value = ''
      summary.value = ''
      error.value = '资料或治理版本已变化／不可访问，请重查项目后重新检查；旧资料不作为保存许可。'
    }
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
    if (props.disabled || props.readOnly || !checked.value || !confirmed.value || !valid.value || command.value) return
    original = {
      checked: checked.value,
      governance: props.governance,
      ...projectProfileText(name.value, summary.value),
      intervention: props.intervention ? { context: context.value, reason: reason.value } : undefined,
      key: crypto.randomUUID(),
    }
  }
  if (!original) return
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
    const result = await updateProjectProfile(
      original.checked,
      original.governance,
      original.name,
      original.summary,
      original.key,
      original.intervention,
    )
    if (current === generation) {
      receipt.value = result
      command.value = null
      name.value = ''
      summary.value = ''
    }
  } catch (value) {
    if (current === generation) {
      if (value instanceof ApiFailure && value.kind === 'http' && value.status !== null && value.status < 500) {
        command.value = null
        name.value = ''
        summary.value = ''
        error.value = '保存被当前权限、版本、只读状态或文本规则拒绝。请重新检查并再次确认，不自动重放。'
      } else error.value = '项目资料保存结果未确认，可能已提交；按原操作键只读检查或明确重试原命令。'
    }
  } finally {
    if (current === generation) busy.value = false
  }
}

async function lookup() {
  if (busy.value || !command.value) return
  const original = command.value
  const current = ++generation
  busy.value = true
  error.value = ''
  try {
    const result = await fetchProjectProfileOperation(
      original.key,
      'PROJECT_PROFILE_CHANGED',
      original.checked.projectId,
    )
    if (current === generation) {
      receipt.value = result
      command.value = null
      name.value = ''
      summary.value = ''
      emit('changed')
    }
  } catch (value) {
    if (current === generation) {
      if (value instanceof ApiFailure && [401, 403].includes(value.status ?? 0)) {
        command.value = null
        name.value = ''
        summary.value = ''
      }
      error.value = '原资料保存回执暂不可读，不代表未保存；没有提交新命令。'
    }
  } finally {
    if (current === generation) busy.value = false
  }
}

watch([name, summary, context, reason], () => {
  confirmed.value = false
})
watch(() => props.governance, clear, { flush: 'sync' })
onBeforeUnmount(clear)
</script>

<template>
  <section class="entry-panel" aria-labelledby="project-profile-editor-heading" :aria-busy="busy">
    <h3 id="project-profile-editor-heading">项目资料编辑</h3>
    <p>名称和简介是纯文本，不改变成员关系、负责人或可见性。负责人或实际受委派资料管理员使用普通保存；平台使用独立明确干预。每次保存重新检查当前权限及期限。</p>
    <ProjectInterventionFields
      v-if="intervention"
      v-model:context="context"
      v-model:reason="reason"
      id-prefix="project-profile"
      :disabled="busy || disabled || !!command"
    />
    <button class="button secondary" :disabled="busy || disabled || !!command" @click="inspect">检查当前项目资料版本</button>
    <p v-if="readOnly">当前只读，可读取资料，但不能提交修改。</p>
    <form v-if="checked && !command" class="entry-confirm" @submit.prevent="submit()">
      <p>已检查项目 {{ checked.projectId }} · 资料版本 {{ checked.revision }} · 负责人集合 {{ governance.ownerSetVersion }}</p>
      <label for="project-edit-name">项目名称（必填，1–64个Unicode码点）</label>
      <input id="project-edit-name" v-model="name" :disabled="busy || disabled || readOnly" autocomplete="off" />
      <p>{{ [...name].length }} / 64 码点</p>
      <label for="project-edit-summary">项目简介（可选纯文本，最多500个Unicode码点）</label>
      <textarea id="project-edit-summary" v-model="summary" rows="4" :disabled="busy || disabled || readOnly" />
      <p>{{ [...summary].length }} / 500 码点；空白简介会清除，换行保留为纯文本。</p>
      <p v-if="!valid" role="note">文本须满足Unicode码点边界，不允许坏surrogate或非文本控制字符；不截断，也不把引号／尖括号当HTML。</p>
      <label class="checkbox-label">
        <input v-model="confirmed" type="checkbox" :disabled="busy || disabled || readOnly || !valid" />确认保存已检查项目资料的精确版本，名称／简介不授予任何新权限。</label>
      <button
        class="button secondary"
        :disabled="busy || disabled || readOnly || !confirmed || !valid"
      >明确保存项目资料</button>
    </form>
    <div v-if="command" class="entry-confirm">
      <p>保留原资料命令 {{ command.checked.projectId }} · 版本 {{ command.checked.revision }}，文本与操作键只在内存。</p>
      <button class="button secondary" :disabled="busy" @click="lookup">按原操作键只读检查资料保存</button>
      <label class="checkbox-label">
        <input v-model="retryConfirmed" type="checkbox" :disabled="busy" />确认只重试相同原项目、文本、版本、干预背景与操作键。</label>
      <button class="button secondary" :disabled="busy || !retryConfirmed" @click="submit(true)">明确重试原项目资料保存</button>
      <button class="button secondary" :disabled="busy" @click="clear">放弃内存资料命令（不撤回已保存结果）</button>
    </div>
    <p
      v-if="receipt"
      role="status"
    >原资料保存回执 PROJECT_PROFILE_CHANGED · {{ receipt.operationId }}，不是当前资料；请重查治理与资料。通知意图不是投递。</p>
    <p v-if="busy" role="status">正在明确检查或保存项目资料。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
