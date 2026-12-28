<script setup lang="ts">
import type { fetchDocumentBudget } from '~/utils/project-media'

defineProps<{ capacity: Awaited<ReturnType<typeof fetchDocumentBudget>> | null }>()
const mb = (bytes: number) => new Intl.NumberFormat('zh-CN', { maximumFractionDigits: 2 }).format(bytes / 1_000_000)
</script>

<template>
  <p v-if="capacity" class="project-media-capacity" role="status">
    图片已用 {{ mb(capacity.usedBytes) }} / {{ mb(capacity.totalBytes) }} MB（含暂存和等待清理的图片）；单张最多 {{ mb(capacity.perImageBytes) }} MB。<template v-if="capacity.maxImages !== null">已用 {{ capacity.usedImages }} / {{ capacity.maxImages }} 张。</template>
  </p>
</template>

<style scoped>
.project-media-capacity { overflow-wrap: anywhere; }
</style>
