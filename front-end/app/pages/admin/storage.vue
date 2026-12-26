<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '文件与存储 · LAS LOG' })
</script>

<template>
  <ManagementArea v-slot="{ entry }" title="文件与存储" description="查看私有存储使用情况和当前传输。预览和下载仍由文件所属业务核验，本页不提供删除或修改。">
    <StorageAdminPanel v-if="entry?.principalId" :key="entry.principalId" />
  </ManagementArea>
</template>
