<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchCurrentBrowserSessionRef } from '~/utils/browser-sessions'
import { fetchProof } from '~/utils/csrf'
import { fetchProjectCreation } from '~/utils/projects'
import type { ProjectCreation } from '~/utils/projects'
import { createProject, fetchProjectProfileOperation, projectProfileText } from '~/utils/project-profile'
import type { ProjectCreateCommand, ProjectProfileReceipt } from '~/utils/project-profile'
import { projectStatuses, projectTypes } from '~/utils/project-state'
import type { ProjectInitialStatus, ProjectType } from '~/utils/project-state'
import type { BrowserCommandRecovery } from '~/composables/useBrowserCommandRecovery'

const { recovery } = defineProps<{ recovery: BrowserCommandRecovery<ProjectCreateCommand> }>()
const emit = defineEmits<{ created: [receipt: ProjectProfileReceipt] }>()
const session = useSession()
const { pending, checking } = recovery
const command = computed(() => pending.value?.command ?? null)
const eligibility = shallowRef<ProjectCreation | null>(null)
const name = ref('')
const summary = ref('')
const projectType = ref<ProjectType | ''>('')
const businessStatus = ref<ProjectInitialStatus>('PREPARING')
const confirmed = ref(false)
const retryConfirmed = ref(false)
const busy = ref(false)
const error = ref('')
const completed = ref(false)
let eligibilityRef: string | null = null
let generation = 0
const valid = computed(() => {
  try {
    projectProfileText(name.value, summary.value)
    return true
  } catch {
    return false
  }
})

function blocked() {
  return busy.value || checking.value || session.state.value.status !== 'authenticated'
}

function resetChecks() {
  eligibilityRef = null
  eligibility.value = null
  confirmed.value = false
  retryConfirmed.value = false
}

function resetSensitive() {
  resetChecks()
  name.value = ''
  summary.value = ''
  projectType.value = ''
  businessStatus.value = 'PREPARING'
  completed.value = false
}

function complete(result: ProjectProfileReceipt, original: ProjectCreateCommand) {
  recovery.clear(original)
  resetSensitive()
  completed.value = true
  emit('created', result)
}

async function inspect() {
  if (blocked() || command.value) return
  const current = ++generation
  resetChecks()
  busy.value = true
  error.value = ''
  try {
    const sessionRef = await fetchCurrentBrowserSessionRef()
    if (current !== generation) return
    const result = await fetchProjectCreation()
    if (current === generation) {
      eligibilityRef = sessionRef
      eligibility.value = result
    }
  } catch {
    if (current === generation) error.value = '当前项目创建资格尚未确认，不代表没有资格；没有创建项目。'
  } finally {
    if (current === generation) busy.value = false
  }
}

async function sameLogin(expected: string, current: number) {
  let sessionRef: string | null = null
  try {
    sessionRef = await fetchCurrentBrowserSessionRef()
  } catch {
    /* An unavailable reference does not establish continuity. */
  }
  if (current !== generation) return false
  if (sessionRef === expected) return true
  recovery.clear()
  resetSensitive()
  error.value = '无法确认仍是原浏览器登录，已清除原检查及内存命令；没有发出新的创建请求。'
  return false
}

async function submit(retry = false) {
  if (blocked()) return
  const expectedRef = retry ? pending.value?.sessionRef : eligibilityRef
  let original = command.value
  if (retry) {
    if (!original || !retryConfirmed.value) return
  } else {
    if (
      !eligibility.value?.member ||
      eligibility.value.creationSuspended ||
      !confirmed.value ||
      !valid.value ||
      !projectType.value ||
      !businessStatus.value ||
      original
    )
      return
    original = { ...projectProfileText(name.value, summary.value), projectType: projectType.value, businessStatus: businessStatus.value, key: crypto.randomUUID() }
  }
  if (!expectedRef) return
  const current = ++generation
  resetChecks()
  busy.value = true
  error.value = ''
  let dispatched = false
  try {
    const proof = await fetchProof()
    if (current !== generation) return
    const matches = await sameLogin(expectedRef, current)
    if (!matches || current !== generation) return
    if (!recovery.remember(expectedRef, original)) return
    dispatched = true
    const result = await createProject(original, proof)
    if (current === generation) complete(result, original)
  } catch (failure) {
    const denied = failure instanceof ApiFailure && (failure.status === 401 || failure.status === 403)
    if (denied) recovery.clear(original)
    if (current !== generation) return
    if (denied) resetSensitive()
    if (!dispatched) error.value = '未能取得本次提交的安全凭据，未发送创建请求。'
    else if (
      failure instanceof ApiFailure &&
      failure.kind === 'http' &&
      failure.status !== null &&
      failure.status < 500
    ) {
      recovery.clear(original)
      error.value = '创建被当前资格、限制或文本规则拒绝，请重新检查并明确确认；没有自动重放。'
    } else {
      const retained = await recovery.revalidate()
      if (current !== generation) return
      if (!retained) resetSensitive()
      error.value = retained
        ? '项目创建结果未确认，可能已创建。请按原操作键只读检查，或明确重试相同原命令，不新建操作键。'
        : '项目创建结果未确认，可能已创建。无法确认仍是原浏览器登录，已清除原命令；不会自动重试。'
    }
  } finally {
    if (current === generation) busy.value = false
  }
}

async function lookup() {
  const original = pending.value
  if (blocked() || !original) return
  const current = ++generation
  busy.value = true
  retryConfirmed.value = false
  error.value = ''
  try {
    const canRead = await sameLogin(original.sessionRef, current)
    if (!canRead || current !== generation) return
    const result = await fetchProjectProfileOperation(original.command.key, 'PROJECT_CREATED')
    if (current !== generation) return
    const canShow = await sameLogin(original.sessionRef, current)
    if (!canShow || current !== generation) return
    complete(result, original.command)
  } catch (failure) {
    const denied = failure instanceof ApiFailure && (failure.status === 401 || failure.status === 403)
    if (denied) recovery.clear(original.command)
    if (current !== generation) return
    if (denied || !(await recovery.revalidate())) {
      if (current !== generation) return
      resetSensitive()
    }
    if (current === generation) error.value = '尚未取得原创建回执，不代表没有创建；没有新命令。'
  } finally {
    if (current === generation) busy.value = false
  }
}

function discard() {
  if (blocked()) return
  recovery.clear()
  resetSensitive()
  error.value = ''
}

watch([name, summary, projectType, businessStatus], () => {
  confirmed.value = false
})
onMounted(() => { if (!checking.value && !command.value) void inspect() })
watch(checking, verifying => {
  if (!verifying && !command.value && !eligibility.value && !busy.value && !completed.value) void inspect()
})
watch(
  session.state,
  () => {
    generation++
    resetSensitive()
    busy.value = false
    error.value = ''
  },
  { flush: 'sync' },
)
onBeforeUnmount(() => {
  generation++
  resetSensitive()
})
</script>

<template>
  <section class="create-project" aria-label="项目创建" :aria-busy="busy || checking">
    <p v-if="checking" role="status">正在确认原浏览器登录…</p>
    <p v-else-if="busy" role="status">正在检查资格或处理创建申请…</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <template v-if="!command && !checking && !completed">
      <form v-if="eligibility?.member && !eligibility.creationSuspended" class="create-form" @submit.prevent="submit()">
        <p class="form-note">你将成为首位负责人。项目默认对平台成员可见，访客不可访问。</p>
        <label for="project-create-name"><span>项目名称 <small>必填 · 最多 64 字</small></span>
          <input id="project-create-name" v-model="name" required :disabled="busy" autocomplete="off" />
        </label>
        <label for="project-create-summary"><span>简介 <small>选填 · 最多 500 字</small></span>
          <textarea id="project-create-summary" v-model="summary" rows="3" :disabled="busy" />
        </label>
        <div class="create-options">
          <label for="project-create-type">项目类型
            <select id="project-create-type" v-model="projectType" required :disabled="busy" aria-describedby="create-type-help">
              <option value="" disabled>选择类型</option>
              <option v-for="(label, type) in projectTypes" :key="type" :value="type">{{ label }}</option>
            </select>
          </label>
          <label for="project-create-business-status">初始状态
            <select id="project-create-business-status" v-model="businessStatus" :disabled="busy">
              <option value="PREPARING">{{ projectStatuses.PREPARING }}</option>
              <option value="IN_PROGRESS">{{ projectStatuses.IN_PROGRESS }}</option>
            </select>
          </label>
        </div>
        <p id="create-type-help" class="form-note">项目类型确定后不可更改。</p>
        <p v-if="name && !valid" role="status">请检查名称和简介的长度，名称不得换行。</p>
        <label class="checkbox-label"><input v-model="confirmed" type="checkbox" :disabled="busy || !valid || !projectType" />确认创建项目并成为首位负责人和成员。</label>
        <div class="actions"><button class="button primary" :disabled="busy || !valid || !projectType || !confirmed">创建项目</button></div>
      </form>
      <div v-else-if="!busy" class="create-form">
        <p v-if="eligibility && !eligibility.member">只有当前平台成员可以新建项目。</p>
        <p v-else-if="eligibility?.creationSuspended">当前项目创建资格受限，未创建项目。<template v-if="eligibility.restrictionUntil">限制截止于 {{ new Date(eligibility.restrictionUntil).toLocaleString('zh-CN') }}。</template></p>
        <div class="actions"><button class="button secondary" @click="inspect">重新检查创建资格</button></div>
      </div>
    </template>
    <div v-else-if="command && !busy && !checking" class="create-form">
      <h3>确认创建结果</h3>
      <p>「{{ command.name }}」可能已创建。请先查询原操作，不会重复提交。</p>
      <div class="actions"><button class="button primary" @click="lookup">查询原创建结果</button></div>
      <label class="checkbox-label"><input v-model="retryConfirmed" type="checkbox" />确认仅重试同一创建操作。</label>
      <div class="actions">
        <button class="button secondary" :disabled="!retryConfirmed" @click="submit(true)">重试原操作</button>
        <button class="button secondary" @click="discard(); inspect()">不再跟踪</button>
      </div>
      <p class="form-note">不再跟踪不会撤回已创建的项目。</p>
    </div>
    <p v-if="completed" role="status">项目已创建，正在打开项目概览…</p>
  </section>
</template>

<style scoped>
.create-project, .create-form {
  display: grid;
  gap: .75rem;
}

.create-form label:not(.checkbox-label) {
  display: grid;
  gap: .25rem;
  min-inline-size: 0;
  font-weight: 600;
}

.create-options {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: .75rem;
}

.create-form :is(input:not([type='checkbox']), select, textarea) {
  min-block-size: 2.75rem;
  max-inline-size: 100%;
  inline-size: 100%;
  border: 1px solid var(--color-border);
  border-radius: .55rem;
  padding: .45rem .6rem;
  font: inherit;
  font-weight: 400;
}

.create-form small, .form-note {
  color: var(--color-muted);
  font-size: .875rem;
  font-weight: 400;
}
.create-form small { margin-inline-start: .35rem; }
.create-form [type='checkbox'] { flex-shrink: 0; }
.create-form .checkbox-label { min-block-size: 2.75rem; }
.create-project [role='alert'] { color: var(--color-warning); }
</style>
