<script setup lang="ts">
definePageMeta({ middleware: ['session'], dock: 'auto' })
useHead({ title: '项目任务搜索 · LAS LOG' })
</script>

<template>
  <div class="area-page">
    <PageHeading eyebrow="PROJECTS / 项目" title="搜索项目任务" description="按任务标题和项目名称查询你当前可以查看的任务。">
      <template #actions><NuxtLink to="/projects" class="text-link">返回项目列表</NuxtLink></template>
    </PageHeading>
    <SessionBoundary return-to="/projects/tasks">
      <EntryAccess v-slot="{ entry }" initialized>
        <OwnerSearchResults v-if="entry.relationship === 'MEMBER'" section="TASKS" always />
        <p v-else class="state-message" role="status">当前账号不能查看项目任务。</p>
      </EntryAccess>
    </SessionBoundary>
  </div>
</template>
