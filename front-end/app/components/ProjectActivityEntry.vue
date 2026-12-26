<script setup lang="ts">
import { activityEvents } from '~/utils/project-activity'
import type { ActivityItem } from '~/utils/project-activity'
import { protectedLocalTime } from '~/utils/protected-page'
import { workFileContent } from '~/utils/works'

type Post = Extract<ActivityItem, { type: 'POST' }>
defineProps<{ item: ActivityItem, projectId: string, sessionRef: string | null, pinned?: boolean, linked?: boolean, busy: boolean }>()
defineEmits<{ edit: [post: Post], remove: [post: Post], pin: [post: Post, pinned: boolean], invalidated: [] }>()
</script>

<template>
  <article class="activity-entry">
    <header class="activity-entry-header">
      <div class="inline-tags">
        <span v-if="pinned" class="status-tag">已置顶</span>
        <span v-if="linked && !pinned" class="status-tag">链接的动态</span>
        <span class="status-tag">{{ item.type === 'POST' ? '成员动态' : item.type === 'WORK' ? '作品发布' : '项目事件' }}</span>
      </div>
      <time :datetime="item.occurredAt" class="caption">{{ protectedLocalTime(item.occurredAt) }}</time>
    </header>
    <template v-if="item.type === 'POST'">
      <h4>来自 {{ item.author ?? '成员' }}</h4>
      <p v-if="item.editedAt" class="caption">已编辑 · <time :datetime="item.editedAt">{{ protectedLocalTime(item.editedAt) }}</time></p>
      <p class="activity-summary">{{ item.body }}</p>
      <ProjectPostImages v-if="item.imageIds.length" :project-id="projectId" :post-id="item.id" :image-ids="item.imageIds" :session-ref="sessionRef" />
      <ContentLikeControl :target="{ kind: 'PROJECT_POST', id: item.id, project: projectId }" :state="item.likes" :session-ref="sessionRef" @invalidated="$emit('invalidated')" />
      <div v-if="item.canEdit || item.canRemove || item.canPin" class="actions">
        <button v-if="item.canEdit" class="button secondary" type="button" :disabled="busy" @click="$emit('edit', item)">编辑动态</button>
        <button v-if="item.canPin" class="button secondary" type="button" :disabled="busy" @click="$emit('pin', item, !pinned)">{{ pinned ? '取消置顶' : '置顶动态' }}</button>
        <button v-if="item.canRemove" class="button secondary" type="button" :disabled="busy" @click="$emit('remove', item)">删除动态</button>
      </div>
    </template>
    <template v-else-if="item.type === 'WORK'">
      <img v-if="item.coverId" class="activity-cover" :src="workFileContent(item.id, item.coverId, true)" alt="" loading="lazy" decoding="async" />
      <h4><NuxtLink class="text-link" :to="{ path: '/works', query: { work: item.id } }">{{ item.title }}</NuxtLink></h4>
      <p v-if="item.summary" class="activity-summary">{{ item.summary }}</p>
      <ContentLikeControl :target="{ kind: 'WORK', id: item.id }" :state="item.likes" :session-ref="sessionRef" @invalidated="$emit('invalidated')" />
    </template>
    <template v-else>
      <h4>{{ activityEvents[item.event] }}</h4>
      <p v-if="item.title">{{ item.title }}</p>
      <NuxtLink
        v-if="item.event === 'PROJECT_COMPLETED' && item.completionId" class="text-link"
        :to="{ path: `/projects/${projectId}`, query: { completionId: item.completionId } }" no-prefetch
      >查看完成记录</NuxtLink>
    </template>
  </article>
</template>

<style scoped>
.activity-entry {
  display: grid;
  gap: 12px;
  min-width: 0;
  padding: clamp(12px, 2vw, 20px);
  border: 1px solid var(--color-border);
  border-radius: 12px;
  overflow-wrap: anywhere;
}

.activity-entry-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 16px;
  justify-content: space-between;
}

.activity-entry h4, .activity-entry p { margin: 0; }

.activity-cover {
  display: block;
  width: 100%;
  max-height: 240px;
  aspect-ratio: 16 / 9;
  object-fit: contain;
  border-radius: 8px;
}

.activity-summary { white-space: pre-wrap; }
</style>
