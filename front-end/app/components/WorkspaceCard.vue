<script setup lang="ts">
withDefaults(defineProps<{ title: string, icon?: string, subtitle?: string }>(), { icon: 'cube', subtitle: '' })
</script>

<template>
  <section class="surface-card">
    <div class="card-heading"><h2><span class="card-icon"><AppIcon :name="icon" :size="16" /></span>{{ title }}</h2><slot name="action" /></div>
    <p v-if="subtitle" class="card-subtitle">{{ subtitle }}</p>
    <slot />
  </section>
</template>
