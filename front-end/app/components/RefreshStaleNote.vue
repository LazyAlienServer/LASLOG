<script setup lang="ts">
const props = defineProps<{ at: number }>()
const time = new Intl.DateTimeFormat('zh-CN', { hour: '2-digit', minute: '2-digit', second: '2-digit' })
</script>

<template>
  <p class="notice warning" role="status">暂未更新，仍显示上次读到的数据。上次更新：<time :datetime="new Date(props.at).toISOString()">{{ time.format(props.at) }}</time></p>
</template>
