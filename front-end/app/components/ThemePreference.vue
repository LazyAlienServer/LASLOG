<script setup lang="ts">
const root = document.documentElement
const preference = ref(root.dataset.theme ?? 'system')

function setTheme(event: Event) {
  const value = (event.target as HTMLSelectElement).value
  preference.value = value
  if (value === 'system') delete root.dataset.theme
  else root.dataset.theme = value

  try {
    if (value === 'system') localStorage.removeItem('laslog-theme')
    else localStorage.setItem('laslog-theme', value)
  } catch {
    // The selection still applies to this page when storage is unavailable.
  }
}
</script>

<template>
  <select class="theme-preference" aria-label="外观主题" :value="preference" @change="setTheme">
    <option value="system">跟随系统</option>
    <option value="light">浅色</option>
    <option value="dark">深色</option>
  </select>
</template>

<style scoped>
.theme-preference {
  min-height: 44px;
  max-width: 100%;
  padding-inline: 6px;
  border-color: var(--color-border);
  border-radius: 999px;
  color: var(--color-primary-hover);
  font-size: 0.8125rem;
}
</style>
