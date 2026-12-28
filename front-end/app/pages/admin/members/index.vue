<script setup lang="ts">
definePageMeta({ middleware: ['managed-member-reference', 'session'] })
useHead({ title: '成员访问治理 · LAS LOG' })
</script>

<template>
  <ManagementArea v-slot="{ entry }" title="成员访问治理" description="按昵称、站内名和关系查找人员。先快速查看，再在独立详情中核对权责与操作。">
    <WorkspaceCard v-if="entry?.principalId" title="平台治理人员查询" icon="users">
      <ManagedMemberDirectory :key="entry.principalId" :viewer="entry.principalId" />
    </WorkspaceCard>
  </ManagementArea>
</template>
