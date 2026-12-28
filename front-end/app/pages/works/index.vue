<script setup lang="ts">
import { isWorkId } from '~/utils/works'
useHead({ title: '作品 · LAS LOG' })
const route = useRoute()
const session = useSession()
definePageMeta({ middleware: ['session'], dock: 'auto', catalogueNavigation: true })
const principal = computed(() => session.state.value.status === 'authenticated' ? session.state.value.user.sub : '')
const linked = computed(() => isWorkId(route.query.work) ? route.query.work : null)
</script>

<template>
  <div class="area-page">
    <PageHeading eyebrow="WORKS / 作品空间" title="作品" description="阅读当前可见的作品，或在这里维护自己的草稿、发布内容和管理附件。" />
    <SessionBoundary>
      <EntryAccess v-slot="{ entry }" initialized>
        <OwnerSearchResults section="WORKS">
          <WorkLibrary :key="`${principal}:${entry.principalId}`" :principal="entry.principalId" :member="entry.relationship === 'MEMBER'" :linked="linked" :invalid-link="route.query.work !== undefined && linked === null" />
        </OwnerSearchResults>
      </EntryAccess>
    </SessionBoundary>
  </div>
</template>
