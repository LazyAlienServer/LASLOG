<script setup lang="ts">
import { isQualificationFailure, readOperations } from '~/utils/admin-observations'
import { storageBytes } from '~/utils/storage-admin'

const props = defineProps<{ principalId: string }>()
const session = useSession()
const { data, failure, lastSuccess, pending, refresh, stale } = useVisibleRefresh({
  key: () => session.state.value.status === 'authenticated' ? `${session.state.value.user.sub}:${props.principalId}` : null,
  paused: () => session.state.value.status !== 'authenticated',
  policy: 'regular',
  read: readOperations,
})
const denied = computed(() => isQualificationFailure(failure.value?.cause))
const date = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'short', timeStyle: 'medium' })
const formatAt = (value: string) => date.format(new Date(value))
function uptime(milliseconds: string) {
  const minutes = BigInt(milliseconds) / 60000n
  const days = minutes / 1440n, hours = minutes / 60n % 24n
  return `${days ? `${days} 天 ` : ''}${days || hours ? `${hours} 小时 ` : ''}${minutes % 60n} 分钟`
}
const states = { CURRENT: '证据当前', DEGRADED: '需关注', UNKNOWN: '未确认', DISABLED: '未启用' }
const descriptions: Record<string, string> = {
  ACCEPTING_TRAFFIC: '本应用进程正在接收流量。', APPLICATION_NOT_READY: '本应用当前未报告可接收流量。',
  QUALIFIED_DATABASE_READ: '本次资格核验成功读取数据库；不代表历史可用率或其他数据库能力。',
  PRIVATE_STORE_READY: '本应用私有文件存储已就绪；不代表逐文件校验通过。', PRIVATE_STORE_NOT_READY: '本应用私有文件存储未就绪。',
  PROCESS_TRANSFER_SLOTS: '本进程即时并发，不含其他实例。派生图片计入下载总数。',
  GATEWAY_DISABLED: '本应用未启用网关。', REPORTING_NOT_CONFIGURED: '未配置当前进程的活动上报证据；无法据此判断连接。',
  NO_EXPECTED_REPORTERS: '没有启用的网关登记；不能据此判断游戏服务是否在线。',
  REPORTER_COVERAGE: '全部已启用网关有当前进程的新鲜上报。仅表示上报覆盖，不是游戏或供应商健康探测。',
  REPORTER_COVERAGE_GAP: '部分或全部已启用网关缺少新鲜上报；不等同于游戏已断开。',
  REPORTER_SCOPE_LIMIT: '登记规模已超过单次核验上限，未用部分上报推断整体状态。',
  GAME_EXECUTION_PENDING: '仅统计本地尚未确认的游戏执行命令，不读取命令内容，也不代表游戏连接状态。',
  GAME_EXECUTION_DISABLED: '本应用未启用游戏执行。',
  GAME_EXECUTION_UNAVAILABLE: '本应用没有可用的游戏执行计数。',
  NO_DELIVERY_RUN: '本进程尚无通知投递批次证据。', DELIVERY_RUN_COMPLETED: '本地最近批次完成，不等同于收件人确认。',
  DELIVERY_RETRY_PENDING: '最近批次有待重试条目。', DELIVERY_RUN_UNAVAILABLE: '最近批次未能完成。',
  DELIVERY_EVIDENCE_STALE: '最近本地批次证据已过期，当前进度未确认。',
  RECONCILIATION_DISABLED: '本应用未启用 SSO 定时对账。', NO_RECONCILIATION_DISCOVERY: '尚无当前对账进程的发现证据。',
  RECONCILIATION_EPOCH_BLOCKED: '对账当前处于安全隔离。', RECONCILIATION_RATE_LIMITED: '对账当前受查询限流。',
  RECONCILIATION_CAPACITY_EXCEEDED: '最近发现达到对账容量上限。', RECONCILIATION_DISCOVERY_CURRENT: '本地对账发现证据仍有效；未探测 SSO，未验证每个账号。',
  RECONCILIATION_EVIDENCE_STALE: '对账发现证据过期，当前进度未确认。',
}
type Check = Awaited<ReturnType<typeof readOperations>>['application'] & {
  name: string
  stats?: string | null
  secondary?: string
}
const checks = computed<Check[]>(() => {
  const v = data.value
  return v ? [
    {
      name: '应用', ...v.application,
      stats: v.process ? `运行 ${uptime(v.process.uptimeMillis)} · 版本 ${v.process.buildVersion ?? '未确认'}` : '进程信息未确认',
      secondary: v.process ? `启动时间 ${formatAt(v.process.startedAt)}` : undefined,
    },
    {
      name: '数据库', ...v.database,
      stats: v.databasePool ? `连接池使用 ${v.databasePool.active}/${v.databasePool.limit} · 空闲 ${v.databasePool.idle} · 等待 ${v.databasePool.waiting}` : '连接池用量未确认',
    },
    {
      name: '私有文件存储', ...v.storage,
      stats: v.storageVolume ? `原件 ${v.storageVolume.files} 个 / ${storageBytes(v.storageVolume.bytes)} · 可用 ${storageBytes(v.storageVolume.freeBytes)}（总量 ${storageBytes(v.storageVolume.totalBytes)}）` : '文件数量、字节与可用空间未采样',
      secondary: v.storageVolume ? `容量采样 ${formatAt(v.storageVolume.observedAt)}` : undefined,
    },
    {
      name: '文件传输', ...v.transfer.check,
      stats: `上传 ${v.transfer.uploads}/${v.transfer.uploadLimit} · 下载 ${v.transfer.downloads}/${v.transfer.downloadLimit}（普通 ${v.transfer.ordinary}/${v.transfer.ordinaryLimit}，派生 ${v.transfer.derivatives}）`,
      secondary: `本进程启动以来限流拒绝：上传 ${v.transfer.uploadRejected} · 下载 ${v.transfer.downloadRejected}`,
    },
    { name: '网关活动上报', ...v.gateway.check, stats: v.gateway.expected != null ? `新鲜上报 ${v.gateway.fresh}/${v.gateway.expected}` : null },
    { name: '游戏执行', ...v.execution.check, stats: v.execution.pending != null ? `待确认 ${v.execution.lowerBound ? '至少 ' : ''}${v.execution.pending}` : null },
    { name: '通知投递', ...v.delivery.check, stats: v.delivery.delivered != null ? `最后批次：投递 ${v.delivery.delivered}，失败 ${v.delivery.failed}` : null },
    { name: 'SSO 对账', ...v.reconciliation },
  ] : []
})
</script>

<template>
  <WorkspaceCard title="当前运行证据" icon="activity">
    <div class="check-heading">
      <p v-if="data">取样时间 <time :datetime="data.asOf">{{ formatAt(data.asOf) }}</time> · 仅含当前应用证据</p>
      <p v-else>只读取本应用和已有本地记录，不发起外部探测。</p>
      <button class="button secondary" type="button" :disabled="pending" @click="refresh()">{{ pending ? '正在读取…' : '刷新状态' }}</button>
    </div>
    <p v-if="denied" class="notice danger" role="alert">当前资格未通过，已隐藏运行数据。</p>
    <RefreshStaleNote v-else-if="stale && data && lastSuccess != null" :at="lastSuccess" />
    <p v-else-if="failure" class="notice warning" role="status">服务暂未提供当前状态，不表示运行正常。</p>
    <dl v-if="checks.length" class="check-grid">
      <div v-for="check in checks" :key="check.name" class="check-row">
        <dt>{{ check.name }} <span :class="['status-chip', `state-${check.state.toLowerCase()}`]">{{ states[check.state] }}</span></dt>
        <dd>
          <p>{{ descriptions[check.evidence] ?? '目前仅提供状态标记。' }}</p>
          <p v-if="check.stats" class="check-numbers">{{ check.stats }}</p>
          <p v-if="check.secondary" class="check-time">{{ check.secondary }}</p>
          <p v-if="check.observedAt" class="check-time">证据时间 <time :datetime="check.observedAt">{{ formatAt(check.observedAt) }}</time></p>
        </dd>
      </div>
    </dl>
    <nav v-if="!denied" class="more-evidence" aria-label="运行证据详细页面">
      <NuxtLink to="/admin/storage" class="text-link">查看存储<AppIcon name="arrow" :size="16" /></NuxtLink>
      <NuxtLink to="/admin/delivery" class="text-link">查看投递诊断<AppIcon name="arrow" :size="16" /></NuxtLink>
    </nav>
    <details v-if="!denied" class="more-evidence">
      <summary>SSO 对账详细检查</summary>
      <SsoReconciliationStatus />
    </details>
  </WorkspaceCard>
</template>

<style scoped>
.check-heading {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px 16px;
}

.check-heading p, .check-time { color: var(--color-muted); }
.more-evidence { margin-top: 12px; }

nav.more-evidence {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 16px;
}

.more-evidence summary {
  width: fit-content;
  min-height: 44px;
  padding-block: 10px;
  cursor: pointer;
}

.check-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 275px), 1fr));
  gap: 10px;
  margin: 14px 0 0;
}

.check-row {
  padding: 12px 14px;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  overflow-wrap: anywhere;
}

.check-row dt {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-weight: 700;
}

.check-row dd { margin: 6px 0 0; }
.check-row p { margin: 4px 0; }

.check-numbers {
  font-variant-numeric: tabular-nums;
  font-weight: 600;
}

.check-time { font-size: .82rem; }

.status-chip {
  border-radius: 20px;
  padding: 2px 8px;
  background: var(--color-soft);
  font-size: .78rem;
}

.state-current {
  color: #155c43;
  background: #e5f5ed;
}

.state-degraded {
  color: #784414;
  background: #fff1dc;
}
</style>
