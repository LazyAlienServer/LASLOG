<script setup lang="ts">
import { projectUuid } from '~/utils/projects'

definePageMeta({ middleware: ['session'] })
useHead({ title: '项目管理 · LAS LOG' })
const route = useRoute()
const scoped = computed(() => route.query.project !== undefined || route.query.proposal !== undefined)
const target = computed(() => {
  const project = route.query.project
  const proposal = route.query.proposal
  if (typeof project !== 'string' || !projectUuid.test(project) || (proposal !== undefined
    && (typeof proposal !== 'string' || !projectUuid.test(proposal)))) return null
  return { id: project.toLowerCase(), proposal: typeof proposal === 'string' ? proposal.toLowerCase() : undefined }
})
</script>

<template>
  <ManagementArea title="项目管理" description="选择当前可管理的精确项目，再明确检查治理、本人权限及获准读取的成员关系。" :administrator="false">
    <EntryAccess v-if="scoped" v-slot="{ rechecking }" initialized refresh-on-resume>
      <p v-if="rechecking" class="state-message" role="status">正在核验项目治理访问权限…</p>
      <ProjectGovernancePanel v-else-if="target" :key="`${target.id}:${target.proposal ?? ''}`" :project-id="target.id" :initial-proposal="target.proposal" />
      <p v-else class="state-message" role="alert">项目治理链接无效。请从可管理的项目重新打开。</p>
    </EntryAccess>
    <EntryAccess v-else v-slot="{ entry, rechecking }" administrator initialized refresh-on-resume>
      <p v-if="rechecking" class="state-message" role="status">正在核验平台管理权限…</p>
      <template v-else>
        <WorkspaceCard title="项目治理" icon="cube">
          <p>选择明确的项目再核验治理权限。平台管理身份不授予项目的日常编辑或成员管理能力。</p>
          <ProjectSelectionPanel management :principal="entry.principalId" />
        </WorkspaceCard>
        <WorkspaceCard title="平台新建项目限制与删除审阅" icon="shield">
          <ProjectPlatformSettingsPanel />
          <ProjectTombstonePanel />
        </WorkspaceCard>
      </template>
    </EntryAccess>
  </ManagementArea>
</template>
