<script setup lang="ts">
defineProps<{ items: readonly { path: string, label: string, icon?: string }[], label: string }>()
</script>

<template>
  <nav class="section-navigation" :aria-label="label">
    <NuxtLink v-for="item in items" :key="item.path" :to="item.path">
      <AppIcon v-if="item.icon" :name="item.icon" :size="18" />
      <span>{{ item.label }}</span>
    </NuxtLink>
  </nav>
</template>
