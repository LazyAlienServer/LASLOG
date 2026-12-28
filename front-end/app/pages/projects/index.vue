<script setup lang="ts">
import type { ProjectCreateCommand } from '~/utils/project-profile'
const recovery = useBrowserCommandRecovery<ProjectCreateCommand>()
const viewSession = useProjectViewSession()
const { state } = useSession()
const viewKey = computed(() => `${state.value.status === 'authenticated' ? state.value.user.sub : ''}:${viewSession.value.revision}`)
definePageMeta({ middleware: ['session'], dock: 'auto', keepSessionView: true })
useHead({ title: '项目 · LAS LOG' })
</script>

<template>
  <div class="area-page">
    <SessionBoundary return-to="/projects">
      <EntryAccess v-slot="{ entry }" :key="viewKey" refresh-on-resume>
        <OwnerSearchResults section="PROJECTS">
          <ProjectGallery :key="entry.principalId ?? 'unknown'" :principal="entry.principalId" :member="entry.relationship === 'MEMBER'" :join-allowed="entry.relationship === 'MEMBER' && entry.initialization.state === 'READY'" :recovery="recovery" />
        </OwnerSearchResults>
      </EntryAccess>
    </SessionBoundary>
  </div>
</template>
