<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '服务器 · LAS LOG' })
const { canManage } = useOverview()
</script>

<template>
  <div class="area-page">
    <PageHeading eyebrow="SERVER SPACE / 连接共同的世界" title="服务器" description="从当前可参与的服务器开始，查看规则、申请、权益与申诉。">
      <template #actions>
        <NuxtLink v-if="canManage('SERVER')" to="/manage/servers" class="button secondary">
          <AppIcon name="settings" :size="18" />服务器管理</NuxtLink>
      </template>
    </PageHeading>
    <SessionBoundary return-to="/servers">
      <EntryAccess v-slot="{ entry }" initialized>
        <OwnerSearchResults section="SERVERS">
          <OwnServerList :key="entry.principalId!" :visitor="entry.relationship === 'VISITOR'" />
          <p class="page-footnote">已有历史但不在当前列表中？<NuxtLink to="/server-rules">使用原服务器引用检查本人历史</NuxtLink>
          </p>
        </OwnerSearchResults>
      </EntryAccess>
    </SessionBoundary>
  </div>
</template>
