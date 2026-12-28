<script setup lang="ts">
import { taskPriorities, workMarkdown, workTitle } from '~/utils/project-work'
import type { WorkStage, WorkTaskInput } from '~/utils/project-work'
import type { DraftImage } from '~/utils/content-draft-store'
import type { ProjectMediaDocument } from '~/utils/content-markdown'
import type { ReferenceAuthoring } from '~/utils/reference-authoring'
const props = defineProps<{ initial: WorkTaskInput, latest?: WorkTaskInput, stages: WorkStage[], stageLabel: string, disabled: boolean, stale?: boolean, update?: boolean,
  mediaDocument?: ProjectMediaDocument, localImages?: DraftImage[], imageBudget?: { perImageBytes: number, remainingBytes: number }, mediaConflict?: boolean,
  referenceAuthoring?: ReferenceAuthoring }>()
const emit = defineEmits<{ save: [WorkTaskInput], cancel: [], dirty: [boolean], rebase: [], images: [DraftImage[]] }>()
const mediaBody = defineModel<string>('mediaBody')

function asLocalDate(instant: string | null) {
  if (instant === null) return ''
  const date = new Date(instant)
  return new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 16)
}
const original = shallowRef(props.initial)
const title = ref(original.value.title)
const localDescription = ref(original.value.description ?? '')
const description = computed({
  get: () => props.mediaDocument ? mediaBody.value ?? '' : localDescription.value,
  set: (value: string) => { if (props.mediaDocument) mediaBody.value = value; else localDescription.value = value },
})
const priority = ref(original.value.priority)
const stageId = ref(original.value.stageId ?? '')
const initialDeadline = computed(() => asLocalDate(original.value.deadline))
const deadline = ref(initialDeadline.value)
const capacity = ref<number | ''>(original.value.participantCap ?? '')
const error = ref('')
const dirty = computed(() => title.value !== original.value.title || description.value !== (original.value.description ?? '') || priority.value !== original.value.priority
  || stageId.value !== (original.value.stageId ?? '') || deadline.value !== initialDeadline.value || capacity.value !== (original.value.participantCap ?? ''))
watch(dirty, value => emit('dirty', value), { flush: 'sync' })
function rebase() {
  const latest = props.latest
  if (!latest) return
  const before = original.value
  if (title.value === before.title) title.value = latest.title
  if (!props.mediaDocument && description.value === (before.description ?? '')) description.value = latest.description ?? ''
  if (priority.value === before.priority) priority.value = latest.priority
  if (stageId.value === (before.stageId ?? '')) stageId.value = latest.stageId ?? ''
  if (deadline.value === initialDeadline.value) deadline.value = asLocalDate(latest.deadline)
  if (capacity.value === (before.participantCap ?? '')) capacity.value = latest.participantCap ?? ''
  original.value = latest
  emit('rebase')
}
function save() {
  error.value = ''
  try {
    const value: WorkTaskInput = {
      title: workTitle(title.value), description: workMarkdown(description.value), priority: priority.value,
      stageId: stageId.value || null,
      deadline: deadline.value === initialDeadline.value ? original.value.deadline : deadline.value ? new Date(deadline.value).toISOString() : null,
      participantCap: capacity.value === '' ? null : capacity.value,
    }
    if (value.stageId && !props.stages.some(stage => stage.stageId === value.stageId)) {
      error.value = `原${props.stageLabel}已不可用。请选择可用${props.stageLabel}或改为未分组。`
      return
    }
    emit('save', value)
  } catch { error.value = '标题不能为空或超过 120 字符；说明最多 16000 字符。请检查文字与截止时间。' }
}
</script>

<template>
  <form class="work-task-form" @submit.prevent="save">
    <div v-if="stale" class="entry-confirm" role="alert">
      <p>任务已更新。你的草稿没有丢失。对照最新内容后，才可将草稿用于当前版本。</p>
      <button type="button" class="button secondary" :disabled="disabled" @click="rebase">保留草稿并使用当前版本</button>
    </div>
    <label>任务标题 <input v-model="title" required :disabled="disabled" /></label>
    <div class="work-task-fields">
      <label>优先级 <select v-model="priority" :disabled="disabled"><option v-for="(label, key) in taskPriorities" :key="key" :value="key">{{ label }}</option></select></label>
      <label>{{ stageLabel }} <select v-model="stageId" :disabled="disabled"><option value="">未分组</option><option v-if="stageId && !stages.some(stage => stage.stageId === stageId)" :value="stageId" disabled>原分组已不可用</option><option v-for="stage in stages" :key="stage.stageId" :value="stage.stageId">{{ stage.title }}</option></select></label>
      <label>截止时间（本地时间，可选） <input v-model="deadline" type="datetime-local" :disabled="disabled" /></label>
      <label>执行人数上限（可选） <input v-model.number="capacity" type="number" min="1" max="100" step="1" :disabled="disabled" /></label>
    </div>
    <ContentEditor
      v-model="description" label="任务说明（可选）" :disabled="disabled || !!mediaConflict" :media-document="mediaDocument"
      :local-images="localImages" :image-budget="imageBudget" :reference-authoring="referenceAuthoring" @images="emit('images', $event)" />
    <slot name="draft" />
    <p v-if="error" role="alert">{{ error }}</p>
    <div class="work-form-actions"><button class="button primary" :disabled="disabled || !!stale || !!mediaConflict || (update && !dirty)">{{ update ? '保存任务资料' : '创建任务' }}</button><button type="button" class="button secondary" :disabled="disabled" @click="emit('cancel')">取消</button></div>
  </form>
</template>

<style scoped>

.work-task-form, .work-task-form label {
  display: grid;
  gap: .5rem;
  min-width: 0;
}

.work-task-fields {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 11rem), 1fr));
  gap: .6rem;
}

.work-task-form :is(input, select) {
  width: 100%;
  min-width: 0;
  min-height: 44px;
  border: 1px solid var(--color-border);
  border-radius: .5rem;
  background: var(--color-surface);
  color: inherit;
  padding: .5rem;
  font: inherit;
}

.work-form-actions {
  display: flex;
  flex-wrap: wrap;
  gap: .5rem;
}
.work-form-actions .button { min-height: 44px; }
</style>
