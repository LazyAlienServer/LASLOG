<script setup lang="ts">
definePageMeta({ middleware: ['session'], dock: 'auto', keepSessionView: true })
useHead({ title: '项目详情 · LAS LOG' })
const route = useRoute()
const viewSession = useProjectViewSession()
const { state } = useSession()
const viewKey = computed(() => `${state.value.status === 'authenticated' ? state.value.user.sub : ''}:${viewSession.value.revision}`)
const projectId = computed(() => typeof route.params.projectId === 'string' ? route.params.projectId : '')
</script>

<template>
  <div class="area-page">
    <SessionBoundary :return-to="route.path">
      <EntryAccess v-slot="{ entry }" :key="viewKey" refresh-on-resume>
        <ProjectProfilePanel :key="`${entry.principalId}:${projectId}`" :project-id="projectId" :entry="entry" />
      </EntryAccess>
    </SessionBoundary>
  </div>
</template>
