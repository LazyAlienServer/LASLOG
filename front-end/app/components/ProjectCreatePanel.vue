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
const emit = defineEmits<{ created: [] }>()
const session = useSession()
const { pending, checking } = recovery
const command = computed(() => pending.value?.command ?? null)
const eligibility = shallowRef<ProjectCreation | null>(null)
const name = ref('')
const summary = ref('')
const projectType = ref<ProjectType | ''>('')
const businessStatus = ref<ProjectInitialStatus | ''>('')
const confirmed = ref(false)
const retryConfirmed = ref(false)
const busy = ref(false)
const error = ref('')
const receipt = shallowRef<ProjectProfileReceipt | null>(null)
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
  businessStatus.value = ''
  receipt.value = null
}

function complete(result: ProjectProfileReceipt, original: ProjectCreateCommand) {
  recovery.clear(original)
  resetSensitive()
  receipt.value = result
  emit('created')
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
  receipt.value = null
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
  <section class="entry-panel" aria-labelledby="project-create-heading" :aria-busy="busy || checking">
    <h3 id="project-create-heading">创建项目</h3>
    <p>当前活跃平台成员且未受项目创建限制才可创建。创建后为首位负责人及项目成员，不额外分配管理员；默认成员可见、访客准入关闭。没有新密码门槛。</p>
    <p v-if="checking" role="status">正在只读确认是否仍是原浏览器登录。</p>
    <template v-else-if="!command">
      <button class="button secondary" :disabled="busy" @click="inspect">检查本人项目创建资格</button>
      <p
        v-if="eligibility"
        role="status"
      >当前平台成员 {{ eligibility.member ? '是' : '否' }} · 创建暂停 {{ eligibility.creationSuspended ? '是' : '否' }} · 限制原到期 {{ eligibility.restrictionUntil ?? '无到期时间' }}。资格只用于显示，提交时服务端重新检查。</p>
      <form class="entry-confirm" @submit.prevent="submit()">
        <label for="project-create-name">项目名称（必填，1–64个Unicode码点）</label>
        <input id="project-create-name" v-model="name" :disabled="busy" autocomplete="off" />
        <p>{{ [...name].length }} / 64 码点；单行纯文本，保留中文、标点与表情。</p>
        <label for="project-create-summary">项目简介（可选纯文本，最多500个Unicode码点）</label>
        <textarea id="project-create-summary" v-model="summary" rows="4" :disabled="busy" />
        <p>{{ [...summary].length }} / 500 码点；允许换行，空白简介清为未设置。</p>
        <label for="project-create-type">项目类型（必选）</label>
        <select id="project-create-type" v-model="projectType" :disabled="busy">
          <option value="" disabled>选择项目类型</option>
          <option v-for="(label, type) in projectTypes" :key="type" :value="type">{{ label }}</option>
        </select>
        <p>类型与游戏或服务器范围无关，创建后不可更改。</p>
        <label for="project-create-business-status">初始业务状态（必选）</label>
        <select id="project-create-business-status" v-model="businessStatus" :disabled="busy">
          <option value="" disabled>选择初始状态</option>
          <option value="PREPARING">{{ projectStatuses.PREPARING }}</option>
          <option value="IN_PROGRESS">{{ projectStatuses.IN_PROGRESS }}</option>
        </select>
        <p v-if="!valid" role="note">名称和简介须符合Unicode码点长度及纯文本规则；不会截断补充平面字符或按HTML解释。</p>
        <label class="checkbox-label">
          <input
            v-model="confirmed"
            type="checkbox"
            :disabled="busy || !valid || !projectType || !businessStatus || !eligibility?.member || eligibility.creationSuspended"
          />确认创建独立项目并成为首位负责人和成员，不创建冗余管理员或服务器关系。</label>
        <button
          class="button primary"
          :disabled="busy || !valid || !projectType || !businessStatus || !confirmed || !eligibility?.member || eligibility.creationSuspended"
        >明确创建项目</button>
      </form>
    </template>
    <div v-else-if="command && !busy" class="entry-confirm">
      <p>结果未确认，项目可能已创建。原创建名称：{{ command.name }}。{{ projectTypes[command.projectType] }} · {{ projectStatuses[command.businessStatus] }}。原命令仅在内存保留；重试不会新建命令。</p>
      <button class="button secondary" @click="lookup">按原操作键只读检查创建结果</button>
      <label class="checkbox-label">
        <input v-model="retryConfirmed" type="checkbox" />确认只重试同一原名称、简介和操作键，不重复创建项目。</label>
      <button class="button secondary" :disabled="!retryConfirmed" @click="submit(true)">明确重试原项目创建</button>
      <button class="button secondary" @click="discard">放弃内存创建命令（不撤回已创建结果）</button>
    </div>
    <div v-if="receipt" role="status">
      <p>原创建回执 PROJECT_CREATED · {{ receipt.operationId }} · 项目 {{ receipt.projectId }}，不是当前资料或通知已投递。</p>
      <NuxtLink :to="`/projects/${receipt.projectId}`" class="text-link">查看已创建项目当前资料</NuxtLink>
    </div>
    <p v-if="busy" role="status">正在明确检查或创建项目。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
