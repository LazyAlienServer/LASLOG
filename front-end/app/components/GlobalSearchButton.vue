<script setup lang="ts">
const route = useRoute()
const trigger = useTemplateRef('trigger')
const open = ref(false)
let opener: HTMLElement | null = null

function show() {
  if (open.value) return
  opener = document.activeElement instanceof HTMLElement ? document.activeElement : null
  open.value = true
}

function close(restore: boolean) {
  open.value = false
  if (restore) (opener?.isConnected && opener !== document.body ? opener : trigger.value)?.focus()
  opener = null
}

function shortcut(event: KeyboardEvent) {
  if (event.defaultPrevented || event.isComposing || event.repeat || event.altKey || event.shiftKey
    || (!event.ctrlKey && !event.metaKey) || event.key.toLowerCase() !== 'k'
    || open.value || document.querySelector('dialog[open]')) return
  if (event.target instanceof Element && event.target.closest('input, textarea, select, [contenteditable]')) return
  event.preventDefault()
  show()
}

watch(() => route.fullPath, () => close(false))
onMounted(() => window.addEventListener('keydown', shortcut))
onBeforeUnmount(() => window.removeEventListener('keydown', shortcut))
</script>

<template>
  <button ref="trigger" type="button" class="search-trigger" aria-label="全站搜索" aria-haspopup="dialog" aria-keyshortcuts="Control+K Meta+K" @click="show">
    <AppIcon name="search" :size="20" />
  </button>
  <LazyGlobalSearchPanel v-if="open" @close="close" />
</template>

<style scoped>
.search-trigger {
  display: grid;
  flex: 0 0 44px;
  min-height: 44px;
  place-items: center;
  border: 0;
  border-radius: 50%;
  background-color: transparent;
  color: var(--color-primary-hover);
  transition: background-color 150ms ease;
}

.search-trigger:hover { background-color: var(--color-soft); }

@media (prefers-reduced-motion: reduce) { .search-trigger { transition: none; } }
</style>
