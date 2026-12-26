<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '消息投递 · LAS LOG' })
</script>

<template>
  <ManagementArea title="消息投递" description="检查站内信箱的待投递消息和自动重试。这里只显示统计，不提供收件人、正文或重发操作。">
    <div class="stack-cards">
      <DeliveryDiagnostics />
      <WorkspaceCard title="保留期内的站内信箱" icon="bell">
        <DeliverySummary />
      </WorkspaceCard>
    </div>
  </ManagementArea>
</template>
