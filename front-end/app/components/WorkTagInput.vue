<script setup lang="ts">
import { fetchWorkTagSuggestions, workTag } from '~/utils/work-catalogue'
import type { Tag } from '~/utils/work-catalogue'
import type { WorkState } from '~/utils/works'

const props = defineProps<{ project?: string; person?: string; state?: WorkState; fixed?: boolean; disabled?: boolean }>()
const model = defineModel<Tag[]>({ required: true })
const session = useSession()
const query = ref('')
const prefix = ref('')
const error = ref('')
let timer: ReturnType<typeof setTimeout> | undefined
let composing = false
const { state } = useListQuery(signal => prefix.value ? fetchWorkTagSuggestions(prefix.value, props, signal) : undefined,
  () => session.state.value.status === 'authenticated' ? session.state.value.user.sub : null)
const options = computed(() => state.value.status === 'ready' ? state.value.data.filter(tag => !model.value.some(item => item.key === tag.key)) : [])
function update() {
  clearTimeout(timer)
  if (composing) return
  if (!query.value.trim()) { prefix.value = ''; return }
  timer = setTimeout(() => { prefix.value = query.value.trim() }, 300)
}
function compositionStart() {
  composing = true
  clearTimeout(timer)
}
function compositionEnd() {
  composing = false
  update()
}
function add(value: string) {
  if (props.disabled || composing || model.value.length === 5) return
  try {
    const tag = workTag(value)
    if (!model.value.some(existing => existing.key === tag.key)) model.value = [...model.value, tag]
    query.value = ''; prefix.value = ''; error.value = ''
    clearTimeout(timer)
  } catch (failure) {
    error.value = failure instanceof Error ? failure.message : '标签无效。'
  }
}
function enter(event: KeyboardEvent) {
  event.preventDefault()
  if (!event.isComposing && !props.fixed && query.value.trim()) add(query.value)
}
onBeforeUnmount(() => clearTimeout(timer))
</script>

<template>
  <div class="tag-input">
    <div v-if="model.length" class="tag-actions" aria-label="已选标签">
      <button v-for="tag in model" :key="tag.key" class="button secondary" type="button" :disabled="disabled" :aria-label="`移除标签 ${tag.label}`" @click="model = model.filter(item => item.key !== tag.key)">{{ tag.label }} ×</button>
    </div>
    <div v-if="model.length < 5" class="tag-actions">
      <label>{{ fixed ? '查找标签' : '添加标签（最多 5 个）' }}
        <input v-model="query" maxlength="64" autocomplete="off" :disabled="disabled" @input="update" @compositionstart="compositionStart" @compositionend="compositionEnd" @keydown.enter="enter" />
      </label>
      <button v-if="!fixed" type="button" class="button secondary" :disabled="disabled || !query.trim()" @click="add(query)">添加</button>
    </div>
    <div v-if="options.length" class="tag-actions" aria-label="可见标签建议">
      <button v-for="tag in options" :key="tag.key" class="button secondary" type="button" :disabled="disabled" @click="add(tag.label)">{{ tag.label }}</button>
    </div>
    <p v-if="error" role="alert">{{ error }}</p>
  </div>
</template>

<style scoped>
.tag-input {
  display: grid;
  gap: .5rem;
}

.tag-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: end;
  gap: .5rem;
}

.tag-actions label { display: grid; }

.tag-actions :is(input, button) { min-height: 44px; }
</style>
