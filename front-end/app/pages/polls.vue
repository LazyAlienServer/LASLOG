<script setup lang="ts">
definePageMeta({ middleware: ['session'], dock: 'auto' })
useHead({ title: '投票 · LAS LOG' })
</script>

<template>
  <div class="area-page">
    <PageHeading eyebrow="POLLS / 社区协作" title="投票" description="参与调查和决策，查看你已投的选票和已公开的结果。" />
    <SessionBoundary>
      <EntryAccess v-slot="{ entry }" initialized>
        <PollWorkspace :key="entry.principalId ?? 'unentered'" :entry="entry" />
      </EntryAccess>
    </SessionBoundary>
  </div>
</template>
