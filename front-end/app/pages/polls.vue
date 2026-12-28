<script setup lang="ts">
definePageMeta({ middleware: ['session'], dock: 'auto', keepSessionView: true })
const viewKey = useKeptSessionViewKey()
useHead({ title: '投票 · LAS LOG' })
</script>

<template>
  <div class="area-page">
    <PageHeading eyebrow="POLLS / 社区协作" title="投票" description="查看可读的平台、服务器和项目投票，参与调查和决策。" />
    <SessionBoundary>
      <EntryAccess v-slot="{ entry }" :key="viewKey" initialized>
        <PollWorkspace :key="entry.principalId ?? 'unentered'" :entry="entry" />
      </EntryAccess>
    </SessionBoundary>
  </div>
</template>
