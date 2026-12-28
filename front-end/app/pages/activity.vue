<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: 'Minecraft 活动 · LAS LOG' })
</script>

<template>
  <div class="area-page">
    <PageHeading
      eyebrow="MINECRAFT / 游玩统计"
      title="Minecraft 活动"
      description="查看服务器在线、历史趋势、游玩参与、个人时长与排行。统计不代表实时连接证明或入服资格。"
    >
      <template #actions>
        <NuxtLink to="/servers" class="text-link">查看服务器<AppIcon name="arrow" :size="18" /></NuxtLink>
      </template>
    </PageHeading>
    <SessionBoundary return-to="/activity">
      <EntryAccess v-slot="{ entry, rechecking }" refresh-on-resume>
        <div v-if="entry.initialization.state === 'PENDING_INITIALIZATION'" class="state-message">
          <h2>请先完成本人资料初始化</h2>
          <p>资料就绪后才能查看 Minecraft 活动统计。</p>
          <NuxtLink class="button primary" to="/me/profile">前往本人资料初始化</NuxtLink>
        </div>
        <ActivityDashboard v-else :key="`${entry.principalId}:${entry.relationship}:${entry.revision}`" :entry="entry" :rechecking="rechecking" />
      </EntryAccess>
    </SessionBoundary>
  </div>
</template>
