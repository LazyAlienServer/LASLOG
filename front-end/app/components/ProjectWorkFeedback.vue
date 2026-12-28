<script setup lang="ts">
defineProps<{ busy: boolean, error: string | null, pending: boolean, saved: boolean }>()
const retry = defineModel<boolean>('retryConfirmed', { required: true })
const emit = defineEmits<{ lookup: [], retry: [], forget: [] }>()
</script>

<template>
  <div aria-live="polite">
    <p v-if="busy" role="status">正在提交或检查回执…</p>
    <p v-else-if="saved && !error" role="status">已保存。</p>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <div v-if="pending && !busy" class="entry-confirm">
      <p>服务器可能已处理请求。请先检查原回执，不要重复创建或再次编辑。</p>
      <button type="button" class="button secondary" @click="emit('lookup')">检查原操作回执</button>
      <label class="checkbox-label"><input v-model="retry" type="checkbox" /> 确认使用原操作键重试同一提交</label>
      <button type="button" class="button secondary" :disabled="!retry" @click="emit('retry')">重试原提交</button>
      <button type="button" class="button secondary" @click="emit('forget')">放弃原提交</button>
    </div>
  </div>
</template>
