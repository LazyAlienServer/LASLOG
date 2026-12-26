<script setup lang="ts">
import { fetchCurrentBrowserSessionRef } from '~/utils/browser-sessions'
import { fetchProof } from '~/utils/csrf'
import { changeProjectState, fetchProjectClassification, fetchProjectProfileOperation } from '~/utils/project-profile'
import type { ClassificationPreview, ProjectProfile, ProjectStateCommand } from '~/utils/project-profile'
import { projectStatuses, projectTypes } from '~/utils/project-state'
import type { ProjectBusinessStatus, ProjectType } from '~/utils/project-state'
import { fetchProjectAuthority } from '~/utils/projects'
import type { ProjectAuthority } from '~/utils/projects'
import { normalizeServerText } from '~/utils/servers'

const props = defineProps<{ profile: ProjectProfile }>()
const emit = defineEmits<{ changed: [] }>()
const session = useSession()
const authority = shallowRef<ProjectAuthority | null>(null)
const preview = shallowRef<ClassificationPreview | null>(null)
const inspectedLogin = ref<string | null>(null)
const projectType = ref<ProjectType | ''>('')
const businessStatus = ref<ProjectBusinessStatus | ''>('')
const acknowledged = ref(false)
const note = ref('')
const classification = computed(() => props.profile.projectType === null)
const date = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' })
const options = computed(() => (Object.keys(projectStatuses) as ProjectBusinessStatus[]).filter(status => {
  const current = props.profile.businessStatus
  return current !== status && (current !== 'COMPLETED' || status === 'IN_PROGRESS')
}))
const editable = computed(() => classification.value ? preview.value !== null : authority.value?.businessStatusManage === true)
const completionNote = computed(() => {
  try {
    return normalizeServerText(note.value, 512, false, true)
  } catch {
    return undefined
  }
})
const ready = computed(() => editable.value && !!businessStatus.value
  && (classification.value
    ? !!projectType.value && (!preview.value?.affectedTerms.length || acknowledged.value)
    : businessStatus.value !== 'COMPLETED' || completionNote.value !== undefined))

function resetInspection() {
  authority.value = null
  preview.value = null
  inspectedLogin.value = null
  projectType.value = ''
  businessStatus.value = ''
  acknowledged.value = false
  note.value = ''
}

async function requireLogin(original: string) {
  if (await fetchCurrentBrowserSessionRef() !== original) {
    clearCommand()
    resetInspection()
    error.value = '当前浏览器登录已变化，已清除原状态命令。请重新检查。'
    throw new Error('Project command login changed')
  }
}

const { busy, error, command, receipt, confirmed, retryConfirmed, run, clearCommand, submit, lookup } = useProjectCommand({
  prepare: (): { sessionRef: string, mutation: ProjectStateCommand } | null => {
    const checked = classification.value ? preview.value : authority.value
    if (!ready.value || !checked || !businessStatus.value || !inspectedLogin.value) return null
    const versioned = {
      projectId: checked.projectId, managementVersion: checked.managementVersion,
      ownerSetVersion: checked.ownerSetVersion, key: crypto.randomUUID(), businessStatus: businessStatus.value,
    }
    if (preview.value && projectType.value) return {
      sessionRef: inspectedLogin.value,
      mutation: { ...versioned, action: 'PROJECT_CLASSIFIED', projectType: projectType.value, impact: preview.value.impact, acknowledged: acknowledged.value },
    }
    return { sessionRef: inspectedLogin.value, mutation: { ...versioned, action: 'PROJECT_BUSINESS_STATUS_CHANGED', note: businessStatus.value === 'COMPLETED' ? completionNote.value ?? null : null } }
  },
  execute: async ({ sessionRef, mutation }) => {
    const csrf = await fetchProof()
    await requireLogin(sessionRef)
    return changeProjectState(mutation, csrf)
  },
  lookup: async ({ sessionRef, mutation }) => {
    await requireLogin(sessionRef)
    const result = await fetchProjectProfileOperation(mutation.key, mutation.action, mutation.projectId)
    await requireLogin(sessionRef)
    emit('changed')
    return result
  },
  changed: resetInspection,
  accepted: () => emit('changed'),
  failure: rejection => rejection
    ? '项目状态或资格已变化，未接受本次请求。请刷新项目资料、重新检查并确认。'
    : '项目状态结果尚未确认；请按原操作键只读检查，或明确重试同一命令。',
  lookupError: '未取得原操作回执，不代表请求未执行；未发送新命令。',
})

function inspect() {
  if (busy.value || command.value) return
  resetInspection()
  confirmed.value = false
  return run(async () => {
    const sessionRef = await fetchCurrentBrowserSessionRef()
    const scope = await fetchProjectAuthority(props.profile.projectId)
    const inspection = scope.classificationAvailable && classification.value
      ? await fetchProjectClassification(props.profile.projectId) : null
    await requireLogin(sessionRef)
    if (scope.managementVersion !== props.profile.revision
      || (inspection && (inspection.managementVersion !== scope.managementVersion || inspection.ownerSetVersion !== scope.ownerSetVersion))) {
      throw new Error('Project changed during inspection')
    }
    return { scope, inspection, sessionRef }
  }, ({ scope, inspection, sessionRef }) => {
    authority.value = scope
    preview.value = inspection
    inspectedLogin.value = sessionRef
  }, () => { error.value = '未能确认项目业务状态操作权限或分类影响。请刷新资料并重新检查。' })
}

watch([projectType, businessStatus, acknowledged, note], () => { confirmed.value = false }, { flush: 'sync' })
watch(() => props.profile.revision, resetInspection, { flush: 'sync' })
watch(session.state, () => { clearCommand(); resetInspection() }, { flush: 'sync' })
</script>

<template>
  <section class="project-state-controls" aria-labelledby="project-business-state-heading" :aria-busy="busy">
    <h3 id="project-business-state-heading">类型与业务状态</h3>
    <p>业务状态不影响项目归档、平台暂停或内容可见性；标为完成不会冻结协作。</p>
    <div v-if="!command && !editable" class="actions">
      <button class="button secondary" :disabled="busy" @click="inspect">{{ classification ? '查看分类影响' : '更改业务状态' }}</button>
    </div>
    <p v-if="authority && !editable" role="status">当前没有可用的业务状态操作。</p>
    <form v-if="editable && !command" class="project-state-form" @submit.prevent="submit()">
      <template v-if="preview">
        <p>仅项目负责人可以一次性分类。类型确认后不可更改；在任且有效的项目管理员将获得业务状态管理权，不获得核心治理权。</p>
        <p v-if="preview.affectedTerms.length === 0">没有发现受影响的未结束、未到期管理员任期。</p>
        <template v-else>
          <p>受影响的管理员任期（{{ preview.affectedTerms.length }}）：以下仅为本地资格信息，实际操作时仍实时核权。</p>
          <ol>
            <li v-for="(term, index) in preview.affectedTerms" :key="index">
              开始 {{ date.format(new Date(term.startsAt)) }} · {{ term.expiresAt ? `到期 ${date.format(new Date(term.expiresAt))}` : '无固定到期' }} · 当前本地资格{{ term.locallyEligible ? '满足' : '未确认' }}
            </li>
          </ol>
          <label class="checkbox-label"><input v-model="acknowledged" type="checkbox" :disabled="busy" />我已了解这些任期的业务状态权限变化</label>
        </template>
        <label for="classify-project-type">选择不可更改的项目类型</label>
        <select id="classify-project-type" v-model="projectType" :disabled="busy">
          <option value="" disabled>选择类型</option>
          <option v-for="(label, type) in projectTypes" :key="type" :value="type">{{ label }}</option>
        </select>
      </template>
      <label for="change-project-business-status">{{ preview ? '选择当前业务状态' : '选择新业务状态' }}</label>
      <select id="change-project-business-status" v-model="businessStatus" :disabled="busy">
        <option value="" disabled>选择状态</option>
        <option v-for="status in options" :key="status" :value="status">{{ projectStatuses[status] }}</option>
      </select>
      <template v-if="businessStatus === 'COMPLETED' && !preview">
        <LazyProjectWorkCompletionReview v-if="profile.projectType" :project-id="profile.projectId" :scope="{ kind: 'PROJECT', projectType: profile.projectType }" />
        <label for="project-completion-note">完成备注（可选，最多 512 码点）</label>
        <textarea id="project-completion-note" v-model="note" rows="3" :disabled="busy" />
        <p v-if="completionNote === undefined" role="alert">请缩短备注或移除不受支持的字符。</p>
      </template>
      <label class="checkbox-label"><input v-model="confirmed" type="checkbox" :disabled="busy || !ready" />{{ preview ? '确认一次性分类并记录决定' : '确认变更项目业务状态' }}</label>
      <div class="actions">
        <button class="button primary" :disabled="busy || !ready || !confirmed">{{ preview ? '确认分类' : '更新业务状态' }}</button>
        <button type="button" class="button secondary" :disabled="busy" @click="resetInspection">取消</button>
      </div>
    </form>
    <div v-if="command && !busy" class="project-state-form">
      <p>原操作可能已经提交。不会自动重放或生成新的操作键。</p>
      <button class="button secondary" @click="lookup">按原操作键检查状态变更回执</button>
      <label class="checkbox-label"><input v-model="retryConfirmed" type="checkbox" />确认重试相同原命令</label>
      <button class="button secondary" :disabled="!retryConfirmed" @click="submit(true)">重试原业务状态命令</button>
      <button class="button secondary" @click="clearCommand">放弃内存中的原命令</button>
    </div>
    <p v-if="receipt" role="status">{{ receipt.action === 'PROJECT_CLASSIFIED' ? '分类已记录' : '业务状态变更已记录' }}。{{ receipt.notificationStatus === 'INTENT_RECORDED' ? '通知意图已记录，不代表已送达。' : '此操作无需发送通知。' }}</p>
    <p v-if="busy" role="status">正在检查项目状态操作或提交已确认的命令。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>

<style scoped>
.project-state-controls, .project-state-form {
  display: grid;
  gap: .6rem;
}

.project-state-controls {
  padding-block-end: .75rem;
  border-block-end: 1px solid var(--color-border);
}
.project-state-controls h3 { font-size: 1rem; }

.project-state-form {
  padding: .75rem;
  border-radius: .6rem;
  background: var(--color-background);
}

.project-state-form ol {
  margin: 0;
  padding-inline-start: 1.4rem;
}

.project-state-form :is(select, textarea) {
  min-block-size: 2.75rem;
  inline-size: min(100%, 32rem);
  border: 1px solid var(--color-border);
  border-radius: .5rem;
  padding: .35rem .55rem;
  font: inherit;
}
.project-state-form .checkbox-label { min-block-size: 2.75rem; }
</style>
