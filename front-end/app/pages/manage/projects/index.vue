<script setup lang="ts">
import { governanceId } from '~/utils/platform-governance'

definePageMeta({ middleware: ['session'] })
useHead({ title: '项目管理 · LAS LOG' })
const route = useRoute()
const { departing, accessRevision } = useGovernanceListDeparture()
const scoped = computed(() => Object.hasOwn(route.query, 'project') || Object.hasOwn(route.query, 'proposal'))
const project = computed(() => typeof route.query.project === 'string' && governanceId(route.query.project.toLowerCase()) ? route.query.project.toLowerCase() : undefined)
const proposal = computed(() => typeof route.query.proposal === 'string' && governanceId(route.query.proposal.toLowerCase()) ? route.query.proposal.toLowerCase() : undefined)
</script>

<template>
  <ManagementArea title="项目管理" description="按当前平台治理权限浏览；项目内部管理和平台干预独立。" :administrator="false">
    <EntryAccess v-if="scoped" v-slot="{ rechecking }" initialized refresh-on-resume>
      <p v-if="rechecking" class="state-message" role="status">正在核验项目治理访问权限…</p>
      <ProjectGovernancePanel v-else-if="project && (!Object.hasOwn(route.query, 'proposal') || proposal)" :key="`${project}:${proposal}`" :project-id="project" :initial-proposal="proposal" />
      <p v-else role="alert">项目治理链接无效。</p>
    </EntryAccess>
    <PlatformGovernanceBoundary v-else :key="accessRevision" v-slot="{ login, recheck }">
      <PlatformGovernanceList v-if="!departing" :key="login" kind="projects" :login="login" @invalidated="recheck" />
      <details>
        <summary>全平台项目设置与删除后记录</summary>
        <ProjectPlatformSettingsPanel />
        <ProjectTombstonePanel />
      </details>
    </PlatformGovernanceBoundary>
  </ManagementArea>
</template>
