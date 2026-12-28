<script setup lang="ts">
import { projectResource, resourceKey, resourceName } from '~/utils/resource-picker'
import type { MultipleResourcePickerAdapter, ReferenceForm, ResourceKey, ResourceKind, ResourcePickerAdapter, ResourceProjection } from '~/utils/resource-picker'

const props = defineProps<{
  adapter: ResourcePickerAdapter | MultipleResourcePickerAdapter
  selectOnly?: boolean
  multiple?: boolean
  excluded?: readonly ResourceKey[]
  invalidLabel?: boolean
  autoSearch?: boolean
}>()
const emit = defineEmits<{ close: [], select: [target: ResourceProjection, form: ReferenceForm, label: string], selectMany: [targets: readonly ResourceProjection[]] }>()
const heading = useId()
const dialog = useTemplateRef('dialog')
const input = useTemplateRef('term')
const kind = ref<ResourceKind>(props.adapter.kinds[0] ?? 'user')
const project = shallowRef(props.adapter.initialProject)
const term = ref('')
const chosen = shallowRef<readonly ResourceProjection[]>([])
const form = ref<ReferenceForm>('inline')
const label = ref('')
const results = shallowRef<readonly ResourceProjection[]>([])
const more = ref<string>()
const pending = ref(false)
const submitted = ref(false)
const failure = ref(false)
const selectingProject = computed(() => projectResource(kind.value) && !project.value)
const excludedKeys = computed(() => new Set(props.excluded?.map(resourceKey)))
const chosenKeys = computed(() => new Set(chosen.value.map(resourceKey)))
const candidates = computed(() => results.value.filter(item => !excludedKeys.value.has(resourceKey(item))))
let running: AbortController | undefined
let returnFocus: HTMLElement | undefined

function clearSearch() {
  running?.abort()
  running = undefined
  pending.value = submitted.value = failure.value = false
  results.value = []
  more.value = undefined
}
watch(term, clearSearch, { flush: 'sync' })
watch([kind, project, () => props.adapter], () => { clearSearch(); chosen.value = [] }, { flush: 'sync' })
watch(excludedKeys, keys => { chosen.value = chosen.value.filter(item => !keys.has(resourceKey(item))) }, { flush: 'sync' })

function belongs(item: ResourceProjection) {
  return selectingProject.value ? item.kind === 'project'
    : item.kind === kind.value && (!projectResource(item.kind) || item.projectId === project.value?.id)
}

async function search(next?: string) {
  if (pending.value) return
  const request = new AbortController()
  running = request
  pending.value = true
  failure.value = false
  if (!next) { results.value = []; more.value = undefined }
  try {
    const scope = project.value && { kind: project.value.kind, id: project.value.id }
    const page = await props.adapter.search(selectingProject.value ? 'project' : kind.value, term.value.trim(), scope, next, request.signal)
    if (running !== request) return
    const combined = new Map(results.value.map(item => [resourceKey(item), item]))
    for (const item of page.items) if (belongs(item)) combined.set(resourceKey(item), item)
    results.value = Array.from(combined.values())
    more.value = page.next && page.next !== next ? page.next : undefined
    submitted.value = true
  } catch {
    if (running === request) failure.value = true
  } finally {
    if (running === request) { pending.value = false; running = undefined }
  }
}

function select(item: ResourceProjection) {
  if (selectingProject.value) return void confirmSelection([item])
  if (!props.multiple) chosen.value = [item]
  else if (chosenKeys.value.has(resourceKey(item))) unselect(item)
  else chosen.value = [...chosen.value, item]
}

function unselect(item: ResourceProjection) {
  chosen.value = chosen.value.filter(target => resourceKey(target) !== resourceKey(item))
}

async function confirmSelection(selection: readonly ResourceProjection[]) {
  if (pending.value || !selection.length) return
  const request = new AbortController()
  running = request
  pending.value = true
  failure.value = false
  const keys = selection.map(({ kind, id }) => ({ kind, id }))
  try {
    const multi = !selectingProject.value && props.multiple
    if (multi && !props.adapter.qualifyMany) throw new Error('Missing batch qualification')
    const qualified = multi ? await props.adapter.qualifyMany!(keys, request.signal)
      : [await props.adapter.qualify(keys[0]!, request.signal)].filter((item): item is ResourceProjection => !!item)
    if (running !== request) return
    const byKey = new Map(qualified.filter(item => belongs(item)).map(item => [resourceKey(item), item]))
    const approved = keys.flatMap(key => {
      const id = resourceKey(key), item = byKey.get(id)
      return item && !excludedKeys.value.has(id) ? [item] : []
    })
    if (approved.length !== keys.length) {
      const stale = new Set(keys.map(resourceKey)); for (const item of approved) stale.delete(resourceKey(item))
      chosen.value = approved
      results.value = results.value.filter(item => !stale.has(resourceKey(item)))
      failure.value = true
      return
    }
    if (selectingProject.value) {
      project.value = approved[0]
      term.value = ''
      await nextTick()
      input.value?.focus()
    } else if (multi) emit('selectMany', approved)
    else emit('select', approved[0]!, form.value, label.value)
  } catch {
    if (running === request) failure.value = true
  } finally {
    if (running === request) { pending.value = false; running = undefined }
  }
}

onMounted(() => {
  returnFocus = document.activeElement instanceof HTMLElement ? document.activeElement : undefined
  dialog.value?.showModal()
  input.value?.focus()
  if (props.autoSearch) void search()
})
onBeforeUnmount(() => {
  running?.abort()
  running = undefined
  dialog.value?.close()
  if (returnFocus?.isConnected) returnFocus.focus({ preventScroll: true })
})
</script>

<template>
  <dialog ref="dialog" class="resource-picker" :aria-labelledby="heading" @cancel.prevent="emit('close')">
    <h2 :id="heading">{{ selectOnly ? '选择站内资源' : '插入站内资源' }}</h2>
    <form class="resource-fields" @submit.prevent="search()">
      <label v-if="adapter.kinds.length > 1">资源类型
        <select v-model="kind">
          <option v-for="option in adapter.kinds" :key="option" :value="option">{{ resourceName[option] }}</option>
        </select>
      </label>
      <p v-if="selectingProject">查找并选择可访问的项目。</p>
      <p v-else-if="projectResource(kind) && project">{{ project.title }} <button type="button" @click="project = undefined">更换项目</button></p>
      <label>{{ selectingProject ? '项目名称' : '搜索资源' }}
        <input ref="term" v-model="term" type="search" maxlength="120" autocomplete="off" />
      </label>
      <button type="submit" :disabled="pending">搜索</button>
    </form>
    <p v-if="pending" role="status">正在查询…</p>
    <p v-else-if="failure" role="alert">无法使用所选资源。请重新搜索或选择。</p>
    <p v-else-if="submitted && !candidates.length" role="status">{{ more ? '当前没有匹配项；可以继续查看。' : '没有可选择的资源。' }}</p>
    <ul v-if="candidates.length" class="resource-results" aria-label="可选择的资源">
      <li v-for="item in candidates" :key="resourceKey(item)">
        <button type="button" :disabled="pending" :aria-pressed="selectingProject ? undefined : chosenKeys.has(resourceKey(item))" @click="select(item)">
          <strong>{{ item.title }}</strong>
          <span v-if="item.summary || item.state">{{ [item.summary, item.state].filter(Boolean).join(' · ') }}</span>
        </button>
      </li>
    </ul>
    <button v-if="more" type="button" :disabled="pending" @click="search(more)">显示更多</button>
    <ul v-if="multiple && chosen.length" aria-label="已选择的资源">
      <li v-for="item in chosen" :key="resourceKey(item)">{{ item.title }} <button type="button" :disabled="pending" :aria-label="`取消选择：${item.title}`" @click="unselect(item)">取消选择</button></li>
    </ul>
    <div v-if="!selectingProject && !selectOnly && !multiple" class="resource-fields">
      <label>展示方式
        <select v-model="form">
          <option value="inline">行内引用</option><option value="compact">紧凑卡片</option><option value="full">完整卡片</option>
        </select>
      </label>
      <label>自定义名称（选填） <input v-model="label" type="text" maxlength="120" :aria-invalid="invalidLabel || undefined" /></label>
      <p v-if="invalidLabel" role="alert">名称不能包含控制字符、尖括号或反引号。</p>
    </div>
    <div class="resource-actions">
      <button type="button" @click="emit('close')">关闭</button>
      <button v-if="!selectingProject" type="button" :disabled="!chosen.length || pending" @click="confirmSelection(chosen)">{{ selectOnly || multiple ? '确认选择' : '插入' }}</button>
    </div>
  </dialog>
</template>

<style scoped>
.resource-picker {
  inline-size: min(34rem, calc(100% - 1rem));
  max-block-size: calc(100dvh - 1rem);
  padding: 1rem;
}

.resource-fields, .resource-results {
  display: grid;
  gap: .5rem;
}

.resource-fields label {
  display: grid;
  gap: .25rem;
}

.resource-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: .5rem;
}

.resource-picker :is(button, input, select) { min-block-size: 44px; }

.resource-results button {
  display: grid;
  justify-items: start;
  max-inline-size: 100%;
  white-space: normal;
  overflow-wrap: anywhere;
}
</style>
