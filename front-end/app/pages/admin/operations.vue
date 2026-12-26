<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '执行与运行状态 · LAS LOG' })
</script>

<template>
  <ManagementArea v-slot="{ entry }" title="执行与运行状态" description="查看当前本地运行证据；业务提交和游戏执行仍分别检查。未知或 pending 不表示已经断开游戏连接。">
    <div class="stack-cards">
      <OperationsStatusPanel v-if="entry?.principalId" :key="entry.principalId" :principal-id="entry.principalId" />
      <WorkspaceCard title="游戏执行检查" icon="activity">
        <GameExecutionInspection />
      </WorkspaceCard>
    </div>
  </ManagementArea>
</template>
