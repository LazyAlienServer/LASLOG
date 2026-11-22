<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: 'LAS LOG 资料 · LAS LOG' })
const route = useRoute()
const target = computed(() => typeof route.params.principalId === 'string' ? route.params.principalId : '')
</script>

<template>
  <PersonalArea title="LAS LOG 资料" description="这是仅供已入站用户访问的资料入口；链接不授予任何权限。">
    <EntryAccess v-slot="{ entry }">
      <WorkspaceCard title="展示资料" icon="user">
        <ProfilePresentationPanel :key="`${entry.principalId}:${entry.relationship}:${target}`" :target="target" :allow-text="entry.relationship === 'MEMBER' || entry.principalId === target.toLowerCase()" />
      </WorkspaceCard>
    </EntryAccess>
  </PersonalArea>
</template>
