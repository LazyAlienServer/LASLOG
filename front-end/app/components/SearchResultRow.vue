<script setup lang="ts">
import { highlightSearchText, searchHitRoute, searchTargets } from '~/utils/global-search'
import type { SearchHit, SearchSection } from '~/utils/global-search'
import { projectStatuses, projectTypes } from '~/utils/project-state'
import { workFileContent } from '~/utils/works'

const props = defineProps<{ section: SearchSection, hit: SearchHit, term: string }>()
defineEmits<{ follow: [event: MouseEvent] }>()
const taskStates = { TODO: '未开始', IN_PROGRESS: '进行中', BLOCKED: '受阻', COMPLETED: '已完成' } as const
const publicationTime = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' })
const title = computed(() => highlightSearchText(props.hit.title, props.term))
const summary = computed(() => props.hit.snippet ?? props.hit.summary ?? '')
const caption = computed(() => highlightSearchText(summary.value, props.term))
const cover = computed(() => props.section === 'WORKS' && props.hit.coverFileId
  ? `${workFileContent(props.hit.id, props.hit.coverFileId, true)}&variant=thumbnail` : null)
const thumbnailFailed = ref(false)
watch(cover, () => { thumbnailFailed.value = false })
const metadata = computed(() => {
  const { hit } = props
  switch (props.section) {
    case 'PEOPLE': return [hit.title === '@' + hit.handle ? null : '@' + hit.handle, hit.defaultGameName]
    case 'PROJECTS': return [projectTypes[hit.projectType as keyof typeof projectTypes] ?? '未分类',
      projectStatuses[hit.businessStatus as keyof typeof projectStatuses], hit.lifecycle === 'ARCHIVED' ? '已归档' : null]
    case 'TASKS': return [hit.projectName, taskStates[hit.state as keyof typeof taskStates]]
    case 'WORKS': return [hit.projectName ?? hit.authorLabel]
    case 'ANNOUNCEMENTS': return [hit.scopeName ?? (hit.scopeKind === 'PLATFORM' ? '平台' : null),
      hit.publishedAt ? publicationTime.format(new Date(hit.publishedAt)) : null]
    default: return []
  }
})
const details = computed(() => highlightSearchText(metadata.value.filter(Boolean).join(' · '), props.term))
</script>

<template>
  <NuxtLink :to="searchHitRoute(section, hit)" class="search-result" no-prefetch @click="$emit('follow', $event)">
    <ProfileAvatar v-if="section === 'PEOPLE'" :saved="hit.hasAvatar === true" :target="hit.id" compact />
    <img v-else-if="cover && !thumbnailFailed" :src="cover" alt="" width="32" height="32" loading="lazy" @error="thumbnailFailed = true" />
    <AppIcon v-else :name="searchTargets[section].icon" :size="20" />
    <span class="search-result-text">
      <strong><template v-for="(part, index) in title" :key="index"><mark v-if="part.match">{{ part.value }}</mark><template v-else>{{ part.value }}</template></template></strong>
      <small v-if="details.length"><template v-for="(part, index) in details" :key="index"><mark v-if="part.match">{{ part.value }}</mark><template v-else>{{ part.value }}</template></template></small>
      <small v-if="summary" class="search-summary"><template v-for="(part, index) in caption" :key="index"><mark v-if="part.match">{{ part.value }}</mark><template v-else>{{ part.value }}</template></template></small>
    </span>
  </NuxtLink>
</template>

<style scoped>
.search-result {
  display: flex;
  align-items: center;
  gap: 12px;
  min-height: 44px;
  padding: 6px 8px;
  border-radius: 8px;
  transition: background-color 150ms ease;
}

.search-result:hover { background-color: var(--color-soft); }

.search-result img {
  border-radius: 6px;
  object-fit: cover;
}

.search-result-text {
  min-width: 0;
  overflow-wrap: anywhere;
}

.search-result small {
  display: block;
  color: var(--color-muted);
}

.search-summary {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

mark {
  color: var(--color-primary-hover);
  background-color: var(--color-soft);
  font-weight: 700;
}

@media (prefers-reduced-motion: reduce) { .search-result { transition: none; } }
</style>
