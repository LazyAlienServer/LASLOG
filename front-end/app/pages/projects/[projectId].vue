<script setup lang="ts">
definePageMeta({ middleware: ['session'], dock: 'auto' })
useHead({ title: '项目资料 · LAS LOG' })
const route = useRoute()
const projectId = computed(() => typeof route.params.projectId === 'string' ? route.params.projectId : '')
const proposal = computed(() => typeof route.query.proposal === 'string' ? route.query.proposal : '')
</script>

<template>
  <div class="area-page">
    <PageHeading eyebrow="PROJECT PROFILE / 当前受众资料" title="项目资料" description="明确读取当前授权的项目名称与纯文本简介。">
      <template #actions>
        <NuxtLink to="/projects" class="text-link">返回项目列表</NuxtLink>
      </template>
    </PageHeading>
    <SessionBoundary :return-to="route.path">
      <EntryAccess>
        <WorkspaceCard v-if="proposal" title="负责人提案" icon="check">
          <ProjectGovernancePanel :key="projectId + ':' + proposal" :project-id="projectId" :initial-proposal="proposal" />
        </WorkspaceCard>
        <WorkspaceCard title="项目资料" icon="cube">
          <ProjectProfilePanel :key="projectId" :project-id="projectId" />
        </WorkspaceCard>
      </EntryAccess>
    </SessionBoundary>
  </div>
</template>
