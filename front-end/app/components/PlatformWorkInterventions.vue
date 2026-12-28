<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchWorkAuthority, submitWorkOperation, workText } from '~/utils/works'
import type { Work, WorkDeletion } from '~/utils/works'
import { useWorkOperation } from '~/utils/works-operation'
import type { InterventionContext } from '~/utils/project-owners'

const props = defineProps<{ work: Work; deletion: WorkDeletion | null; disabled: boolean }>()
const emit = defineEmits<{ changed: [version: string | null]; invalidated: [] }>()
const selected = ref('')
const context = ref<InterventionContext>('VIOLATION'), reason = ref('')
const interventionId = useId()
const title = ref(''), summary = ref(''), body = ref('')
const inputError = ref('')
const checking = ref(false)
const options = computed(() => {
  const work = props.work
  const deletion = props.deletion
  if (deletion?.state === 'EXECUTING') return []
  if (deletion && deletion.state !== 'CANCELLED') return [{ key: 'CANCEL', label: '撤销删除请求' }]
  if (work.state === 'ARCHIVED') return [{ key: 'RESTORE', label: '恢复发布' }, { key: 'DELETE', label: '请求永久删除' }]
  return [
    { key: 'CONTENT', label: '更正内容' },
    work.state === 'DRAFT' ? { key: 'PUBLISH', label: '发布' } : { key: 'UNPUBLISH', label: '撤回为草稿' },
    ...(work.state === 'PUBLISHED' ? [{ key: 'ARCHIVE', label: '归档' }] : []),
    ...(work.owner.type === 'PERSONAL' ? [{ key: 'VISIBILITY', label: '变更可见性' }, { key: 'ADMISSION', label: '变更访客准入' }] : []),
    work.everPublished ? { key: 'DELETE', label: '请求永久删除' } : { key: 'DRAFT', label: '永久删除从未发布的草稿' },
  ]
})
const operation = useWorkOperation(async receipt => {
  selected.value = reason.value = ''
  context.value = 'VIOLATION'
  emit('changed', receipt.workVersion)
})
const { busy, blocked, unresolved, lookup, dismiss, message, problem } = operation
const disabled = computed(() => props.disabled || checking.value || blocked.value)
function choose() {
  if (selected.value === 'CONTENT') {
    title.value = props.work.title; summary.value = props.work.summary ?? ''; body.value = props.work.body ?? ''
  }
}
async function submit() {
  const work = props.work, deletion = props.deletion
  const option = options.value.find(item => item.key === selected.value)
  if (!option || !reason.value.trim() || disabled.value) return
  inputError.value = ''
  if ([...reason.value].length > 512 || /[\p{Cc}\p{Cs}\u2028\u2029]/u.test(reason.value)) {
    inputError.value = '请输入不超过 512 字的单行理由。'
    return
  }
  const evidence = { context: context.value, reason: reason.value.trim() }
  let suffix: string, action: string, method: 'PUT' | 'POST' | 'DELETE' = 'PUT'
  let target: string | undefined = work.workId, match = work.version
  let values: Record<string, unknown> = {}
  switch (option.key) {
    case 'CONTENT':
      suffix = 'content'; action = 'WORK_CONTENT_UPDATED'
      try { values = workText(title.value, summary.value, body.value) } catch (error) { inputError.value = (error as Error).message; return }
      break
    case 'VISIBILITY':
      suffix = 'visibility'; action = 'WORK_VISIBILITY_CHANGED'; values.visibility = work.visibility === 'PRIVATE' ? 'MEMBER_VISIBLE' : 'PRIVATE'; break
    case 'ADMISSION':
      suffix = 'visitor-admission'; action = 'WORK_VISITOR_ADMISSION_CHANGED'; values.enabled = !work.visitorAdmission; break
    case 'DELETE':
      suffix = 'deletion-requests'; action = 'WORK_DELETION_REQUESTED'; method = 'POST'; target = undefined; break
    case 'CANCEL':
      if (!deletion) return
      suffix = `deletion-requests/${deletion.requestId}/cancel`; action = 'WORK_DELETION_CANCELLED'; method = 'POST'
      target = deletion.requestId; match = deletion.revision; values.requestVersion = deletion.revision; break
    case 'DRAFT':
      suffix = 'draft'; action = 'WORK_DRAFT_DELETED'; method = 'DELETE'; break
    default:
      suffix = 'lifecycle'
      action = ({ PUBLISH: 'WORK_PUBLISHED', UNPUBLISH: 'WORK_UNPUBLISHED', ARCHIVE: 'WORK_ARCHIVED', RESTORE: 'WORK_RESTORED' } as Record<string, string>)[option.key]!
      values.action = option.key
  }
  if (!window.confirm(`确认以平台身份${option.label}「${work.title}」？此操作会记录治理审计。`)) return
  checking.value = true
  try {
    const proof = await fetchWorkAuthority(work.workId)
    if (!proof.platformReview) { emit('invalidated'); return }
  } catch (error) {
    if (error instanceof ApiFailure && [401, 403].includes(error.status ?? 0)) emit('invalidated')
    else inputError.value = '无法核验当前平台审阅权限。没有提交。'
    return
  } finally {
    checking.value = false
  }
  if (props.work !== work || props.deletion !== deletion || disabled.value) { inputError.value = '所选记录已更新。请重新检查。'; return }
  await operation.run({ action: `PLATFORM_${action}`, work: work.workId, target }, intent =>
    submitWorkOperation(`/api/v1/platform/works/${work.workId}/interventions/${suffix}`, method, intent,
      { version: work.version, ...evidence, ...values }, match))
}
</script>

<template>
  <WorkspaceCard title="独立平台干预" icon="shield">
    <p>审阅不授予普通编辑权限。每项干预由作品所有域重新核验；永久删除另需近期密码。暂停与解除暂停仍使用上方删除审阅。</p>
    <form v-if="options.length" class="platform-intervention" @submit.prevent="submit">
      <label>干预操作<select v-model="selected" :disabled="disabled" @change="choose"><option value="">请选择</option><option v-for="item in options" :key="item.key" :value="item.key">{{ item.label }}</option></select></label>
      <template v-if="selected">
        <template v-if="selected === 'CONTENT'">
          <label>标题<input v-model="title" :disabled="disabled" required /></label>
          <label>简介<textarea v-model="summary" :disabled="disabled" /></label>
          <label>正文<textarea v-model="body" :disabled="disabled" /></label>
        </template>
        <ProjectInterventionFields v-model:context="context" v-model:reason="reason" :id-prefix="interventionId" :disabled="disabled" />
        <button class="button secondary" :disabled="disabled" type="submit">检查并提交干预</button>
      </template>
    </form>
    <p v-if="inputError || problem" role="alert">{{ inputError || problem }}</p>
    <p v-if="message" role="status">{{ message }}</p>
    <div v-if="unresolved" class="actions">
      <button class="button secondary" :disabled="busy" @click="lookup">查询原操作结果</button>
      <button class="button secondary" :disabled="busy" @click="dismiss">关闭结果查询</button>
    </div>
  </WorkspaceCard>
</template>

<style scoped>
.platform-intervention, .platform-intervention label { display: grid; }
.platform-intervention { gap: .75rem; }
.platform-intervention :is(input, select, button) { min-height: 44px; }
</style>
