<script setup lang="ts">
import { personalNavigation } from '~/utils/workspace-navigation'
defineProps<{ eyebrow?: string, title: string, description: string }>()
</script>

<template>
  <div class="area-page">
    <PageHeading :eyebrow="eyebrow ?? 'PERSONAL SPACE / 个人空间'" :title="title" :description="description" />
    <SectionNavigation :items="personalNavigation" label="个人空间导航" />
    <SessionBoundary>
      <slot />
    </SessionBoundary>
  </div>
</template>
