<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '执行与运行状态 · LAS LOG' })
</script>

<template>
  <ManagementArea v-slot="{ entry }" title="执行与运行状态" description="业务提交和游戏执行分别检查。未知或 pending 不表示已经断开游戏连接。">
    <div class="stack-cards">
      <WorkspaceCard title="游戏执行检查" icon="activity">
        <GameExecutionInspection />
      </WorkspaceCard>
      <WorkspaceCard title="SSO 对账" icon="network">
        <SsoReconciliationStatus />
      </WorkspaceCard>
      <WorkspaceCard title="通知投递" icon="bell">
        <DeliverySummary />
      </WorkspaceCard>
      <WorkspaceCard title="文件存储与传输" icon="cube">
        <NuxtLink to="/admin/storage" class="text-link">查看存储概览和当前传输<AppIcon name="arrow" :size="18" /></NuxtLink>
      </WorkspaceCard>
      <WorkspaceCard title="权限诊断" icon="shield">
        <AuthorizationPanel v-if="entry?.principalId" administrator :own-principal-id="entry.principalId" />
      </WorkspaceCard>
    </div>
  </ManagementArea>
</template>
