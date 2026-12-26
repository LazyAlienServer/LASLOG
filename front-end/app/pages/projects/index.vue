<script setup lang="ts">
import type { ProjectCreateCommand } from '~/utils/project-profile'
const recovery = useBrowserCommandRecovery<ProjectCreateCommand>()
definePageMeta({ middleware: ['session'] })
useHead({ title: '项目 · LAS LOG' })
const { canManage } = useOverview()
</script>

<template>
  <div class="area-page">
    <PageHeading eyebrow="PROJECT SPACE / 自主协作范围" title="项目" description="读取当前受众可见的项目资料，或明确创建独立协作项目。">
      <template #actions>
        <NuxtLink v-if="canManage('PLATFORM')" to="/manage/projects" class="button secondary">
          <AppIcon name="settings" :size="18" />项目管理</NuxtLink>
      </template>
    </PageHeading>
    <SessionBoundary return-to="/projects">
      <EntryAccess v-slot="{ entry }">
        <WorkspaceCard title="当前项目查询" icon="cube">
          <ProjectSelectionPanel :principal="entry.principalId" :offer-managed="entry.relationship === 'MEMBER'" />
        </WorkspaceCard>
        <WorkspaceCard title="建立新协作项目" icon="cube">
          <ProjectCreatePanel :recovery="recovery" />
        </WorkspaceCard>
      </EntryAccess>
    </SessionBoundary>
  </div>
</template>
