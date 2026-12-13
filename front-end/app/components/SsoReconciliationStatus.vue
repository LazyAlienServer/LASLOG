<script setup lang="ts">
import { fetchReconciliationStatus } from '~/utils/operations'
import type { ReconciliationStatus } from '~/utils/operations'

const status = shallowRef<ReconciliationStatus | null>(null)
const busy = ref(false)
const error = ref('')
let live = true

async function refresh() {
  if (busy.value) return
  busy.value = true
  status.value = null
  error.value = ''
  try {
    const result = await fetchReconciliationStatus()
    if (live) status.value = result
  } catch {
    if (live) error.value = 'SSO 对账状态暂不可用，或此环境尚未启用对账。未将错误解释为任务正常。'
  } finally {
    busy.value = false
  }
}

onBeforeUnmount(() => {
  live = false
})
</script>

<template>
  <div class="entry-panel">
    <p>只读汇总，不展示他人会话、令牌或可复用授权。</p>
    <button class="button secondary" :disabled="busy" @click="refresh">检查 SSO 对账状态</button>
    <template v-if="status">
      <dl class="fact-grid">
        <div>
          <dt>活动主体</dt>
          <dd>{{ status.active }}</dd>
        </div>
        <div>
          <dt>待查询活动主体</dt>
          <dd>{{ status.dueActive }}</dd>
        </div>
        <div>
          <dt>活动超期</dt>
          <dd>{{ status.overdueActive }}</dd>
        </div>
        <div>
          <dt>依赖不可用</dt>
          <dd>{{ status.unavailable }}</dd>
        </div>
      </dl>
      <p>最近发现时间：{{ status.lastDiscoveredAt ?? '尚未确认' }}</p>
      <p
        v-if="status.capacityExceeded || status.epochBlocked || status.rateLimited || status.discoveryUnavailable"
        class="notice warning"
        role="status"
      >存在容量、epoch、限流或发现异常，请检查服务日志与对账状态。</p>
      <p v-else class="notice">本次读取未报告上述异常，不代表所有游戏连接已执行收紧。</p>
    </template>
    <p v-if="error" role="alert" class="caption">{{ error }}</p>
  </div>
</template>
