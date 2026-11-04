<script setup lang="ts">
defineProps<{ text: string | null, expired?: boolean, absent?: string }>()
</script>

<template>
  <span class="retained-text">{{ expired ? '文字已按保留规则清理' : text ?? absent ?? '未填写' }}</span>
</template>

<style scoped>
.retained-text {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
</style>
