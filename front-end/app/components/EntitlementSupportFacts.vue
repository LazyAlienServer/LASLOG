<script setup lang="ts">
import type { EntitlementSupport } from '~/utils/entitlement-support'
defineProps<{ support: EntitlementSupport }>()
</script>

<template>
  <div class="support-facts">
    <p>当前权益支持来源：{{ support.sourceIds.length }} 份 · 汇总版本 {{ support.revision }}</p>
    <p v-if="support.sourceIds.length">支持并集截止：{{ support.effectiveUntil ?? '无固定截止' }} · 下次期限复查：{{ support.nextRecheckAt ?? '无固定截止' }}</p>
    <p v-else>当前没有有效权益来源支持。</p>
    <p>每份来源独立。移除或放弃一份后，其他有效来源仍可继续支持；封禁、归档、账号限制和实际游戏准入另行检查。此汇总不是游戏许可。</p>
    <ul><li v-for="id in support.sourceIds" :key="id">有效支持来源：{{ id }}</li></ul>
  </div>
</template>

<style scoped>
.support-facts { overflow-wrap: anywhere; }
</style>
