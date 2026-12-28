<script setup lang="ts">
import type { DraftConflict } from '~/composables/useContentDraft'
import type { DraftFields } from '~/utils/content-draft-store'

const props = defineProps<{
  unsynced: boolean,
  writing: boolean,
  error: string,
  conflict: DraftConflict | null,
  labels: Record<string, string>,
  disabled?: boolean,
}>()
const emit = defineEmits<{ discard: [], review: [], resolve: [fields: DraftFields] }>()
const expanded = ref(true)
const resolution = ref<DraftFields>({})
const considered = ref<string[]>([])
const clipboard = ref('')
const changed = computed(() => Object.keys(props.conflict?.proposal ?? {}).filter(key => props.conflict?.mine[key] !== props.conflict?.latest[key]))
watch(() => props.conflict, (conflict) => {
  resolution.value = { ...conflict?.proposal }
  considered.value = []
  expanded.value = true; clipboard.value = ''
}, { immediate: true })
const comparisons = computed(() => changed.value.map(key => ({
  key, base: props.conflict?.base[key] ?? '', mine: props.conflict?.mine[key] ?? '', latest: props.conflict?.latest[key] ?? '',
})))
const latestLabel = computed(() => props.conflict?.source === 'tab' ? '其他标签页' : '服务器最新内容')
const dateFormat = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' })
const dateLabel = (value: string | number | null | undefined) => value == null ? '无可用时间' : dateFormat.format(new Date(value))
function choose(key: string, value: string) {
  resolution.value[key] = value
  if (!considered.value.includes(key)) considered.value.push(key)
}
async function copy() {
  const mine = props.conflict?.mine
  if (!mine) return
  const text = Object.entries(mine).map(([key, field]) => `${props.labels[key] ?? key}\n${field}`).join('\n\n')
  try { await navigator.clipboard.writeText(text); clipboard.value = '已复制我的修改。' }
  catch { clipboard.value = '无法访问剪贴板。请在「我的修改」中选择并复制。' }
}
</script>

<template>
  <div class="draft-feedback">
    <div class="actions">
      <span class="status-tag" role="status">{{ conflict ? '存在版本冲突' : unsynced ? '未同步云端' : '已同步云端' }}</span>
      <span v-if="writing" role="status">正在保存到此设备…</span>
      <button v-if="(unsynced || conflict) && !disabled" class="button secondary" type="button" @click="emit('discard')">放弃本地修改</button>
      <button v-if="(unsynced || error) && !conflict && !disabled" class="button secondary" type="button" @click="emit('review')">核对云端版本</button>
    </div>
    <p v-if="error" role="alert">{{ error }}</p>
    <template v-if="conflict">
      <p>{{ conflict.source === 'tab' ? '其他标签页保存了此资源的本地草稿。你的修改仍留在此编辑器。' : '服务端版本已更新。核对下方结果后才能手动同步，不会自动提交。' }}</p>
      <button class="button secondary" type="button" :aria-expanded="expanded" @click="expanded = !expanded">{{ expanded ? '稍后处理' : '查看差异' }}</button>
      <div v-if="expanded" class="draft-comparison">
        <p>{{ conflict.overlaps.length ? '双方编辑了相同字段。选择要保留的内容或手动修改结果。' : '不重叠的修改已合并到建议结果。请核对并应用。' }}</p>
        <div class="draft-versions">
          <p>我的本地保存时间：{{ dateLabel(conflict.savedAt) }}</p>
          <p>{{ latestLabel }}修改时间：{{ dateLabel(conflict.latestAt) }}</p>
        </div>
        <section v-for="field in comparisons" :key="field.key" :aria-label="`${labels[field.key] ?? field.key}差异`">
          <h4>{{ labels[field.key] ?? field.key }}</h4>
          <details class="draft-base">
            <summary>查看编辑前的版本</summary>
            <pre v-if="field.base">{{ field.base }}</pre>
            <p v-else>编辑前没有内容。</p>
          </details>
          <LazyMarkdownConflict :mine="field.mine" :latest="field.latest" :latest-label="latestLabel" />
          <div class="draft-versions">
            <button class="button secondary" type="button" :disabled="disabled" @click="choose(field.key, field.mine)">采用我的修改</button>
            <button class="button secondary" type="button" :disabled="disabled" @click="choose(field.key, field.latest)">采用最新内容</button>
          </div>
          <label v-if="conflict.overlaps.includes(field.key)">合并结果 · {{ labels[field.key] ?? field.key }}<textarea :value="resolution[field.key]" rows="3" @input="choose(field.key, ($event.target as HTMLTextAreaElement).value)" /></label>
          <p v-else>建议结果：{{ resolution[field.key] }}</p>
        </section>
        <div class="actions">
          <button class="button primary" type="button" :disabled="disabled || conflict.overlaps.some(key => !considered.includes(key))" @click="emit('resolve', resolution)">应用合并结果</button>
          <button class="button secondary" type="button" @click="copy">复制我的修改</button>
        </div>
        <p v-if="clipboard" role="status">{{ clipboard }}</p>
      </div>
    </template>
  </div>
</template>

<style scoped>
.draft-base pre {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.draft-feedback, .draft-comparison, .draft-versions {
  display: grid;
  gap: .75rem;
  min-width: 0;
  overflow-wrap: anywhere;
}

.draft-comparison { border-block-start: 1px solid var(--color-border); }
.draft-feedback button { min-height: 2.75rem; }
.draft-feedback h4 { margin-block: .5rem; }

.draft-versions {
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 16rem), 1fr));
}

.draft-feedback textarea {
  display: block;
  width: 100%;
  margin-block: .5rem;
  font: inherit;
}
</style>
