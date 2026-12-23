<script setup lang="ts">
import { deliverySources, failureLabels, fetchDeliveryDiagnostics, runLabels } from '~/utils/notifications'

const { busy, error, run, reset } = usePanelRequest()
const data = shallowRef<Awaited<ReturnType<typeof fetchDeliveryDiagnostics>> | null>(null)
const totals = computed(() => {
  let pending = 0n
  let delayed = 0n
  let failed = 0n
  for (const group of data.value?.groups ?? []) {
    pending += BigInt(group.pending)
    delayed += BigInt(group.delayed)
    if (group.failureCode) failed += BigInt(group.pending)
  }
  return { pending, delayed, failed }
})
const format = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'medium', hour12: false })
const time = (value: string) => format.format(new Date(value))
function refresh() {
  if (busy.value) return
  data.value = null
  return run(fetchDeliveryDiagnostics, result => { data.value = result }, () => { error.value = '无法确认投递状态，请检查当前管理权限和服务状态。' })
}
function visibilityChanged() {
  if (document.hidden) {
    reset()
    data.value = null
  } else void refresh()
}
onMounted(() => {
  document.addEventListener('visibilitychange', visibilityChanged)
  void refresh()
})
onBeforeUnmount(() => document.removeEventListener('visibilitychange', visibilityChanged))
</script>

<template>
  <div class="stack-cards" :aria-busy="busy">
    <WorkspaceCard title="投递概览" icon="bell">
      <template #action><button class="button secondary" :disabled="busy" @click="refresh">刷新投递状态</button></template>
      <p v-if="busy" role="status">正在获取投递状态…</p>
      <p v-else-if="error" role="alert">{{ error }}</p>
      <template v-else-if="data">
        <dl class="metrics">
          <div><dt>待投递</dt><dd>{{ totals.pending }}</dd></div>
          <div><dt>其中有失败记录</dt><dd>{{ totals.failed }}</dd></div>
          <div><dt>其中延迟重试</dt><dd>{{ totals.delayed }}</dd></div>
        </dl>
        <p class="caption">统计时间：{{ time(data.observedAt) }} · 仅统计仍待处理的消息，成功后移出积压。</p>
        <div v-if="data.lastRun" class="worker">
          <strong>{{ runLabels[data.lastRun.outcome] }}</strong>
          <p>本实例最近一轮：{{ time(data.lastRun.finishedAt) }}</p>
          <p v-if="data.lastRun.outcome !== 'UNAVAILABLE'">成功 {{ data.lastRun.delivered }} 条 · 失败 {{ data.lastRun.failed }} 条</p>
        </div>
        <p v-else class="worker">本实例暂无投递执行记录。</p>
      </template>
    </WorkspaceCard>
    <WorkspaceCard v-if="data" title="按来源与异常分类" icon="activity">
      <p v-if="!data.groups.length">当前没有待投递消息。</p>
      <ul v-else class="backlog-list">
        <li v-for="group in data.groups" :key="group.source + ':' + group.failureCode">
          <div class="row-title">
            <strong>{{ deliverySources[group.source] }}</strong>
            <span v-if="group.failureCode" class="problem">{{ failureLabels[group.failureCode] }}</span>
            <span v-else>等待投递</span>
          </div>
          <p>待投递 {{ group.pending }} 条 · 最早 {{ time(group.oldestAt) }}</p>
          <p v-if="group.lastFailureAt">累计失败 {{ group.attempts }} 次 · 最近 {{ time(group.lastFailureAt) }}</p>
          <p v-if="group.nextRetryAt">延迟 {{ group.delayed }} 条 · 最早重试 {{ time(group.nextRetryAt) }}</p>
        </li>
      </ul>
    </WorkspaceCard>
  </div>
</template>

<style scoped>
.metrics, .row-title {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
}

.metrics > div {
  flex: 1 1 150px;
  border-radius: 14px;
  padding: 16px;
  background: var(--color-soft);
  overflow-wrap: anywhere;
  color: var(--color-primary-hover);
}

.metrics dd {
  margin: 0;
  font-size: 1.6rem;
  font-weight: 600;
}

.worker { margin-top: 16px; }

.backlog-list {
  list-style: none;
  padding: 0;
  margin: 0;
  overflow-wrap: anywhere;
}

.backlog-list li { padding: 12px 0; }
.backlog-list li + li { border-top: 1px solid var(--color-border); }
.row-title { margin-bottom: 6px; }

.problem {
  color: var(--color-warning);
  background: var(--color-warning-soft);
  font-size: 0.875rem;
  padding: 2px 8px;
  border-radius: 8px;
}
</style>
