<script setup lang="ts">
import type { SummaryCard } from '~/utils/overview'
import { projectRelationships, projectUpdateLabel } from '~/utils/person-overview'

defineProps<{ items: SummaryCard[], principal: string | null }>()
const number = new Intl.NumberFormat('zh-CN')
const titles: Record<string, string> = { ACTIVE: '进行中', DRAFT: '草稿', ARCHIVED: '已归档', PUBLISHED: '已发布' }
</script>

<template>
  <ul class="projects">
    <li v-for="row in items" :key="row.id">
      <article>
        <div class="project-heading">
          <NuxtLink :to="`/projects/${row.id}`">{{ row.title }}</NuxtLink>
          <span v-if="row.project" class="status-tag">{{ projectRelationships[row.project.relationship] }}</span>
        </div>
        <template v-if="row.project">
          <ProjectCoverImage
            v-if="row.project.coverId && principal"
            :key="`${principal}:${row.id}:${row.project.coverId}`"
            class="cover"
            :project-id="row.id"
            :image-id="row.project.coverId"
            :principal="principal"
            thumbnail
          />
          <ProjectBadges :state="row.project" :archived="row.detail === 'ARCHIVED'" />
          <p v-if="row.project.progress?.primary">
            {{ row.project.projectType === 'LONG_TERM' ? '主要里程碑' : '当前阶段' }}：{{ row.project.progress.primary.title }}
          </p>
          <p v-if="row.project.ongoingTasks !== null">进行中的任务：{{ number.format(row.project.ongoingTasks) }}</p>
          <template v-if="row.project.progress?.engineeringTasks">
            <p v-if="row.project.progress.engineeringTasks.total === 0">尚未设置任务</p>
            <template v-else>
              <p>已完成 {{ row.project.progress.engineeringTasks.completed }} / {{ row.project.progress.engineeringTasks.total }} 项任务</p>
              <progress v-if="row.project.progress.overallPercent !== null" :value="row.project.progress.overallPercent" max="100" :aria-label="`${row.title} 总体任务进度`" />
              <span v-if="row.project.progress.overallPercent !== null">{{ row.project.progress.overallPercent }}%</span>
            </template>
          </template>
          <p v-if="row.at"><time :datetime="row.at">最近更新：{{ projectUpdateLabel(row.at) }}</time></p>
        </template>
        <span v-else class="status-tag">{{ titles[row.detail ?? ''] }}</span>
      </article>
    </li>
  </ul>
</template>

<style scoped>
.projects {
  list-style: none;
  margin: 0;
  padding: 0;
  font-size: 0.92rem;
  overflow-wrap: anywhere;
}

.projects li { padding-block: 9px; }
.projects li + li { border-top: 1px solid var(--color-border); }
.projects article p { margin-block: .25rem; }

.project-heading {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: .35rem .9rem;
}

.project-heading a {
  display: inline-flex;
  align-items: center;
  min-block-size: 44px;
  min-inline-size: 0;
  max-inline-size: 100%;
}

.project-heading a:hover {
  color: var(--color-primary-hover);
  text-decoration: underline;
}

.cover { max-inline-size: 8rem; }
.cover:has(img) { margin-block: .3rem; }

.projects progress {
  inline-size: min(70%, 19rem);
  margin-inline-end: .55rem;
  accent-color: var(--color-primary);
}

.projects time {
  color: var(--color-muted);
  font-size: 0.8125rem;
}
</style>
