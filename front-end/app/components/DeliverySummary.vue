<script setup lang="ts">
import { fetchNotificationStatus } from '~/utils/notifications'
import type { DeliveryStatus } from '~/utils/notifications'

const { busy, error, run } = usePanelRequest()
const delivery = shallowRef<DeliveryStatus | null>(null)
function inspect() {
  delivery.value = null
  return run(fetchNotificationStatus, result => { delivery.value = result }, () => { error.value = '无法确认投递积压，请重新检查服务和管理权限。' })
}
</script>

<template>
  <div class="actions">
    <button class="button secondary" :disabled="busy" @click="inspect">检查通知投递积压</button>
    <NuxtLink to="/admin/delivery" class="text-link">查看投递诊断<AppIcon name="arrow" :size="18" /></NuxtLink>
  </div>
  <p v-if="busy" role="status">正在检查投递状态…</p>
  <p v-else-if="error" role="alert">{{ error }}</p>
  <div v-else-if="delivery" class="entry-confirm">
    <p>待投递：{{ delivery.pending }} · 仍保留的已投递到站内信箱：{{ delivery.delivered }}</p>
    <p v-if="delivery.oldestPendingAt">最早待投递：{{ delivery.oldestPendingAt }}。持续积压不会回滚已提交的业务变更。</p>
  </div>
</template>
