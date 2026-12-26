<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchWorkProgress } from '~/utils/project-work'
import { protectedLocalTime } from '~/utils/protected-page'

const props = defineProps<{ projectId: string; login: string }>()
const emit = defineEmits<{ invalidated: [] }>()
const { state, refresh } = useListQuery(signal => fetchWorkProgress(props.projectId, signal), () => props.login)
watch(state, value => {
  if (value.status === 'error' && value.error instanceof ApiFailure && value.error.status === 401) emit('invalidated')
})
</script>

<template>
  <WorkspaceCard title="项目进度" icon="activity">
    <ListState
      :loading="state.status === 'loading'" :mode="state.status === 'loading' ? state.mode : undefined"
      :error="state.status === 'error' ? '当前未取得可审阅的进度。未分类、未获授权或服务不可用不代表没有进展。' : ''"
      :empty="state.status === 'ready' && !state.data.stages.length" empty-message="当前授权范围还没有进度条目。" @retry="refresh" />
    <template v-if="state.status === 'ready'">
      <p v-if="state.data.projectType === 'ENGINEERING'">{{ state.data.overallPercent === null ? '未计算整体进度' : `整体进度 ${state.data.overallPercent}%` }}</p>
      <ul v-if="state.data.stages.length">
        <li v-for="stage in state.data.stages" :key="stage.stageId">
          <strong>{{ stage.title }}</strong><span v-if="stage.primary"> · 当前重点</span>
          <span v-if="stage.completedAt"> · 已完成于 {{ protectedLocalTime(stage.completedAt) }}</span>
          <span> · {{ stage.tasks.completed }}/{{ stage.tasks.total }} 任务</span>
        </li>
      </ul>
    </template>
  </WorkspaceCard>
</template>
