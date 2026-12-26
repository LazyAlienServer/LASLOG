<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '服务器权益台账 · LAS LOG' })
</script>

<template>
  <ManagementArea title="服务器权益台账" description="查看同服务器、同持有人当前的独立有效来源。无限期来源优先；此处不代表玩家能够实际进入游戏。" :administrator="false">
    <EntryAccess initialized>
      <RecentPasswordPanel return-to="/manage/server-entitlements" />
      <ServerQueuePanel view="entitlements" title="当前有效白名单权益" />
    </EntryAccess>
  </ManagementArea>
</template>
