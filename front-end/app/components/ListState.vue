<script setup lang="ts">
defineProps<{ loading: boolean; error?: string; empty: boolean; mode?: 'first' | 'filter' | 'append' | 'refresh'; emptyMessage: string }>()
const emit = defineEmits<{ retry: [] }>()
</script>

<template>
  <p v-if="loading" class="state-message" role="status">{{ mode === 'append' ? '正在读取更多结果…' : mode === 'refresh' ? '正在刷新结果…' : '正在读取结果…' }}</p>
  <div v-else-if="error" class="state-message">
    <p role="alert">{{ error }}</p>
    <button type="button" class="button secondary" @click="emit('retry')">重新读取</button>
  </div>
  <p v-else-if="empty" class="state-message" role="status">{{ emptyMessage }}</p>
</template>
