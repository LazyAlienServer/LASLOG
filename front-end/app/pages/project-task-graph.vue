<script setup lang="ts">
definePageMeta({ path: '/projects/:projectId/graph', middleware: ['session'], dock: 'hidden', keepSessionView: true })
useHead({ title: '任务依赖图谱 · LAS LOG' })
const route = useRoute()
const viewSession = useProjectViewSession()
const { state } = useSession()
const viewKey = computed(() => `${state.value.status === 'authenticated' ? state.value.user.sub : ''}:${viewSession.value.revision}`)
const projectId = computed(() => typeof route.params.projectId === 'string' ? route.params.projectId : '')
const from = computed(() => route.query.from === 'archived' || route.query.from === 'discover' ? route.query.from : undefined)
</script>

<template>
  <div class="area-page graph-page">
    <PageHeading eyebrow="PROJECT SPACE / DEPENDENCIES" title="任务依赖图谱" description="从前置任务沿箭头查看后续任务。依赖只说明协作顺序，不限制任务操作。">
      <template #actions>
        <NuxtLink :to="{ path: `/projects/${projectId}`, query: { tab: 'tasks', from } }" class="button secondary" no-prefetch>返回项目任务</NuxtLink>
      </template>
    </PageHeading>
    <SessionBoundary :return-to="route.path">
      <EntryAccess :key="viewKey" initialized refresh-on-resume>
        <ProjectTaskGraph :key="projectId" :project-id="projectId" :focus="route.query.focus" :from="from" />
      </EntryAccess>
    </SessionBoundary>
  </div>
</template>

<style scoped>
.graph-page :deep(.page-heading) { margin-block: 12px 16px; }
</style>
