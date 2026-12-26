<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '我的任务 · LAS LOG' })
</script>

<template>
  <PersonalArea title="我的任务" description="首先显示你当前负责的活动项目任务，也可查看本人创建或完成的任务。">
    <EntryAccess initialized>
      <WorkspaceCard title="我的项目任务" icon="check">
        <OwnProjectTasks />
      </WorkspaceCard>
    </EntryAccess>
  </PersonalArea>
</template>
