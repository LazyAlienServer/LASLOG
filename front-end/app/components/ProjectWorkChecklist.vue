<script setup lang="ts">
import type { TaskAuthority, WorkAction, WorkTask } from '~/utils/project-work'

const props = defineProps<{ task: WorkTask, authority: TaskAuthority | null, disabled: boolean }>()
const emit = defineEmits<{ action: [WorkAction], dirty: [boolean] }>()
const draft = ref('')
const editing = ref<string | null>(null)
const savedLabel = ref('')
const busyTag = ref<string | null>(null)
const stale = computed(() => editing.value !== null && busyTag.value !== props.task.tag)
watch(() => draft.value !== savedLabel.value, dirty => emit('dirty', dirty), { flush: 'sync' })
function open(item: WorkTask['checklist'][number]) {
  if (draft.value !== savedLabel.value && !window.confirm('放弃未保存的清单条目？')) return
  editing.value = item.itemId
  savedLabel.value = item.label
  draft.value = item.label
  busyTag.value = props.task.tag
}
function reset() {
  draft.value = ''
  savedLabel.value = ''
  editing.value = null
  busyTag.value = null
}
function cancel() {
  if (draft.value === savedLabel.value || window.confirm('放弃未保存的清单条目？')) reset()
}
function submit() {
  if (props.disabled || !props.authority?.canEditChecklist || stale.value) return
  const taskId = props.task.taskId
  emit('action', editing.value ? { kind: 'checkEdit', taskId, itemId: editing.value, label: draft.value } : { kind: 'checkCreate', taskId, label: draft.value })
}
defineExpose({ reset })
</script>

<template>
  <section class="task-checklist">
    <h3>检查清单</h3>
    <p v-if="!task.checklist.length">尚无清单条目。</p>
    <ol v-else class="task-check-items">
      <li v-for="item in task.checklist" :key="item.itemId">
        <label v-if="authority?.canToggleChecklist" class="checkbox-label">
          <input type="checkbox" :checked="item.checked" :disabled="disabled" @change="($event.target as HTMLInputElement).checked = item.checked; emit('action', { kind: 'checkToggle', taskId: task.taskId, itemId: item.itemId, checked: !item.checked })" />
          <span>{{ item.label }}</span>
        </label>
        <span v-else>{{ item.checked ? '已勾选' : '未勾选' }} · {{ item.label }}</span>
        <div v-if="authority?.canEditChecklist" class="task-check-actions">
          <button type="button" class="button secondary" :aria-label="`编辑清单：${item.label}`" :disabled="disabled" @click="open(item)">编辑</button>
          <button type="button" class="button secondary" :aria-label="`向前移动：${item.label}`" :disabled="disabled || item.position === 0" @click="emit('action', { kind: 'checkMove', taskId: task.taskId, itemId: item.itemId, position: item.position - 1 })">前移</button>
          <button type="button" class="button secondary" :aria-label="`向后移动：${item.label}`" :disabled="disabled || item.position === task.checklist.length - 1" @click="emit('action', { kind: 'checkMove', taskId: task.taskId, itemId: item.itemId, position: item.position + 1 })">后移</button>
          <button type="button" class="button secondary" :aria-label="`删除清单：${item.label}`" :disabled="disabled" @click="emit('action', { kind: 'checkDelete', taskId: task.taskId, itemId: item.itemId })">删除</button>
        </div>
      </li>
    </ol>
    <form v-if="authority?.canEditChecklist" class="task-check-form" @submit.prevent="submit">
      <p v-if="stale" role="alert">清单已更新，草稿仍在。请检查后再保存。</p>
      <button v-if="stale && task.checklist.some(item => item.itemId === editing)" type="button" class="button secondary" :disabled="disabled" @click="busyTag = task.tag">保留条目草稿并使用当前版本</button>
      <label>
        {{ editing ? '编辑清单条目' : '新清单条目' }}
        <input v-model="draft" required :disabled="disabled || (!editing && task.checklist.length >= 100)" />
      </label>
      <div class="task-check-actions">
        <button class="button secondary" :disabled="disabled || stale || !draft.trim() || draft === savedLabel || (!editing && task.checklist.length >= 100)">{{ editing ? '保存条目' : '添加条目' }}</button>
        <button v-if="editing" type="button" class="button secondary" :disabled="disabled" @click="cancel">取消</button>
      </div>
    </form>
  </section>
</template>

<style scoped>

.task-checklist, .task-check-form, .task-check-form label {
  display: grid;
  gap: .5rem;
}

.task-check-items {
  padding-inline-start: 1.5rem;
  margin: 0;
}
.task-check-items li + li { margin-top: .6rem; }

.task-check-actions {
  display: flex;
  flex-wrap: wrap;
  gap: .35rem;
}
.task-check-actions .button, .task-check-form input { min-height: 44px; }

.checkbox-label {
  min-height: 44px;
  overflow-wrap: anywhere;
}

.task-check-form input {
  width: 100%;
  border: 1px solid var(--color-border);
  border-radius: .5rem;
  color: inherit;
  background: var(--color-surface);
  padding: .5rem;
  font: inherit;
}
</style>
