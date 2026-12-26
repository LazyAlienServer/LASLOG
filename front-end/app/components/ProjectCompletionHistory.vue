<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import type { ListPageSize } from '~/utils/numbered-page'
import { lastPage } from '~/utils/numbered-page'
import { fetchProjectCompletion, fetchProjectCompletionHistory } from '~/utils/project-profile'
import { workReference } from '~/utils/project-work'

const props = defineProps<{ projectId: string }>()
const route = useRoute()
const heading = useId()
const disclosure = useId()
const detail = useId()
const openButton = useTemplateRef('openButton')
const detailHeading = useTemplateRef('detailHeading')
const expanded = ref(false)
const page = ref(1)
const size = ref<ListPageSize>(20)
const project = computed(() => workReference(props.projectId))
const rawSelection = computed(() => route.query.completionId)
const selected = computed(() => workReference(rawSelection.value))
const date = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' })
const pageRead = useProjectWorkRead(() => expanded.value && project.value ? `${project.value}:${page.value}:${size.value}` : null,
  (_key, signal) => fetchProjectCompletionHistory(project.value!, page.value, size.value, signal))
const detailRead = useProjectWorkRead(() => project.value && selected.value ? `${project.value}:${selected.value}` : null,
  (key, signal) => {
    const [projectId, completionId] = key.split(':') as [string, string]
    return fetchProjectCompletion(projectId, completionId, signal)
  })
const occurrence = detailRead.data
const unavailable = computed(() => detailRead.failure.value instanceof ApiFailure
  && [401, 403, 404, 410].includes(detailRead.failure.value.status ?? 0))
const mediaDocument = computed(() => occurrence.value
  ? { projectId: occurrence.value.projectId, purpose: 'completion' as const, documentId: occurrence.value.completionId }
  : undefined)
const rowId = (id: string) => `${disclosure}-${id}`
function selectionLink(id: string | null) {
  const query = { ...route.query }
  if (id) query.completionId = id
  else delete query.completionId
  return { path: route.path, query }
}

watch(() => pageRead.data.value?.total, (total) => {
  if (total !== undefined && page.value > lastPage(total, size.value)) page.value = lastPage(total, size.value)
})
watch(project, () => { expanded.value = false; page.value = 1 }, { flush: 'sync' })
watch(rawSelection, async (current, previous) => {
  await nextTick()
  if (current !== rawSelection.value) return
  if (current !== undefined) detailHeading.value?.focus()
  else {
    const id = workReference(previous)
    const row = id && expanded.value ? document.getElementById(rowId(id)) : null
    const target = row ?? openButton.value
    target?.focus()
  }
})
onMounted(() => { if (rawSelection.value !== undefined) detailHeading.value?.focus() })
function changeSize(value: ListPageSize) {
  size.value = value
  page.value = 1
}
</script>

<template>
  <section class="completion-history" :aria-labelledby="heading">
    <h2 :id="heading">项目完成记录</h2>
    <button ref="openButton" type="button" class="button secondary" :aria-expanded="expanded" :aria-controls="disclosure" @click="expanded = !expanded">{{ expanded ? '收起历史列表' : '查看完成历史' }}</button>
    <section v-if="rawSelection !== undefined" :aria-labelledby="detail" :aria-busy="detailRead.loading.value" class="completion-document">
      <h3 :id="detail" ref="detailHeading" tabindex="-1">完成记录详情</h3>
      <p v-if="!selected" role="alert">此完成记录链接无效。</p>
      <template v-else-if="detailRead.failure.value">
        <p role="alert">当前无法查看这条完成记录。</p>
        <button v-if="!unavailable" type="button" class="button secondary" @click="detailRead.refresh(false)">重新读取记录</button>
      </template>
      <template v-else-if="occurrence">
        <p>完成于 <time :datetime="occurrence.completedAt">{{ date.format(new Date(occurrence.completedAt)) }}</time></p>
        <p v-if="occurrence.reopenedAt">重新开启于 <time :datetime="occurrence.reopenedAt">{{ date.format(new Date(occurrence.reopenedAt)) }}</time></p>
        <LazyContentMarkdown v-if="occurrence.summaryMarkdown !== null" :source="occurrence.summaryMarkdown" :resources="occurrence.resources" :media-document="mediaDocument" />
        <p v-else>此条记录没有可查看的结构化摘要。</p>
      </template>
      <p v-else role="status">正在核对并读取完成记录…</p>
      <NuxtLink class="button secondary" :to="selectionLink(null)" no-prefetch>关闭记录详情</NuxtLink>
    </section>
    <div v-show="expanded" :id="disclosure" class="completion-content">
      <ListState :loading="pageRead.loading.value" :error="pageRead.failure.value ? '当前无法读取完成记录；请重试。' : undefined" :empty="pageRead.data.value?.total === 0" empty-message="当前没有可查看的完成记录。" @retry="pageRead.refresh(false)" />
      <template v-if="pageRead.data.value?.items.length">
        <ol>
          <li v-for="row in pageRead.data.value.items" :key="row.completionId" class="completion-occurrence">
            <NuxtLink :id="rowId(row.completionId)" class="button secondary" :to="selectionLink(row.completionId)" :aria-current="selected === row.completionId ? 'location' : undefined" :aria-label="`查看完成记录：${date.format(new Date(row.completedAt))}`" no-prefetch>
              <time :datetime="row.completedAt">{{ date.format(new Date(row.completedAt)) }}</time>
            </NuxtLink>
            <span v-if="row.reopenedAt">重新开启于 <time :datetime="row.reopenedAt">{{ date.format(new Date(row.reopenedAt)) }}</time></span>
          </li>
        </ol>
        <AppPagination :page="page" :size="size" :total="pageRead.data.value.total" @page="page = $event" @size="changeSize" />
      </template>
    </div>
  </section>
</template>

<style scoped>
.completion-history {
  display: grid;
  justify-items: start;
  gap: .55rem;
  min-width: 0;
}
.completion-history :is(h2, h3) { margin: 0; }
.completion-history .button { min-height: 44px; }

.completion-content { width: 100%; }

.completion-history ol {
  list-style: none;
  margin: 0;
  padding: 0;
  width: 100%;
}

.completion-occurrence {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: .45rem;
  padding: .45rem 0;
  border-block-start: 1px solid var(--color-border);
}

.completion-document {
  display: grid;
  gap: .45rem;
  justify-items: start;
  min-width: 0;
  width: 100%;
}
.completion-document p { margin: 0; }
</style>
