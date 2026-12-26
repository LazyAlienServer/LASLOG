<script setup lang="ts">
const props = withDefaults(defineProps<{ title: string, locked?: boolean, placement?: 'end' }>(), { locked: false })
const emit = defineEmits<{ close: [] }>()
const dialog = useTemplateRef('dialog')
const heading = useId()
function cancel(event: Event) {
  if (props.locked) event.preventDefault()
}
onMounted(() => dialog.value?.showModal())
onBeforeUnmount(() => dialog.value?.close())
</script>

<template>
  <dialog ref="dialog" :class="{ drawer: placement === 'end' }" :aria-labelledby="heading" @cancel="cancel" @close="emit('close')">
    <header>
      <h2 :id="heading">{{ title }}</h2>
      <button type="button" aria-label="关闭弹窗" :disabled="locked" @click="dialog?.close()">关闭</button>
    </header>
    <div class="dialog-content"><slot /></div>
  </dialog>
</template>

<style scoped>
dialog {
  width: min(780px, calc(100% - 24px));
  max-width: 100%;
  max-height: 86dvh;
  padding: 0;
  border: 0;
  border-radius: 18px;
  color: var(--color-foreground);
  background: var(--color-surface);
  overscroll-behavior: contain;
  overflow-wrap: anywhere;
}

dialog.drawer {
  width: min(560px, 100%);
  height: 100dvh;
  max-height: none;
  margin: 0 0 0 auto;
  border-radius: 14px 0 0 14px;
}

dialog::backdrop {
  background: #201d3263;
  backdrop-filter: blur(4px);
}

header {
  position: sticky;
  top: 0;
  z-index: 2;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  border-bottom: 1px solid var(--color-border);
  padding: 10px 20px;
  background: var(--color-surface);
}

h2 {
  font-size: 1.05rem;
  color: var(--color-primary);
}

button {
  min-height: 44px;
  padding: 0 14px;
  border: 0;
  border-radius: 10px;
  color: var(--color-primary-hover);
  background: var(--color-soft);
  flex-shrink: 0;
}
.dialog-content { padding: clamp(14px, 3vw, 28px); }
</style>
