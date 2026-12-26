<script setup lang="ts">
import type { ManagementAction } from '~/utils/management-overview'
import { protectedLocalTime } from '~/utils/protected-page'

definePageMeta({ middleware: ['session'] })
useHead({ title: '管理概览 · LAS LOG' })
const { state, refresh } = useManagementOverview()
const overview = computed(() => state.value.status === 'ready' ? state.value.view : null)
const totals = computed(() => overview.value?.sections.TOTALS?.data)
const pending = computed(() => overview.value?.sections.PENDING?.data)
const operations = computed(() => overview.value?.sections.OPERATIONS?.data)
const storage = computed(() => overview.value?.sections.STORAGE?.data)
const governance = computed(() => overview.value?.sections.GOVERNANCE)
const number = new Intl.NumberFormat('zh-CN')
const actions: Record<ManagementAction, { label: string, to: string }> = {
  MEMBERS: { label: '查询成员', to: '/admin/members' },
  INVITATIONS: { label: '签发邀请', to: '/admin/invitations' },
  PROJECTS: { label: '管理项目', to: '/manage/projects' },
  SERVERS: { label: '管理服务器', to: '/manage/servers' },
  APPLICATIONS: { label: '查阅白名单申请', to: '/manage/whitelist' },
  APPEALS: { label: '查阅封禁申诉', to: '/manage/server-moderation?tab=appeals' },
  ENTITLEMENTS: { label: '查阅权益台账', to: '/manage/server-entitlements' },
}
const evidenceLabels = { CURRENT: '当前证据正常', DEGRADED: '需要关注', UNKNOWN: '尚未确认', DISABLED: '未启用' } as const
const operationLabels = { application: '应用', gateway: '网关报告', delivery: '消息投递' } as const
const outcomeLabels = { SUCCEEDED: '成功', DENIED: '拒绝', UNAVAILABLE: '未能确认' } as const
</script>

<template>
  <ManagementArea title="管理概览" description="查看当前授权范围内的待办和概况。审批与治理仍在对应管理页面完成。" :administrator="false" :overview-scope="overview?.scope ?? null">
    <p v-if="state.status === 'loading'" role="status" class="state-message">正在核对管理权限和当前概况…</p>
    <div v-else-if="!overview" class="state-message">
      <h2>{{ state.status === 'denied' ? '当前不具备后台访问权限' : '管理概况暂不可用' }}</h2>
      <p>需要当前有效的平台或固定服务器管理权限和已初始化的资料。不显示上一次读取的管理数据。</p>
      <button class="button secondary" type="button" @click="refresh">重新检查</button>
    </div>
    <div v-else class="management-summary">
      <div class="summary-actions">
        <p role="status">{{ overview.scope === 'PLATFORM' ? '平台管理范围' : '仅限当前可管理的服务器' }}</p>
        <button class="button secondary" type="button" @click="refresh">刷新概览</button>
      </div>
      <WorkspaceCard v-if="totals" :title="overview.scope === 'PLATFORM' ? '平台概况' : '服务器概况'" icon="server">
        <dl class="summary-metrics" :class="{ 'platform-metrics': overview.scope === 'PLATFORM' }">
          <div v-if="'members' in totals"><dt>正式成员</dt><dd>{{ number.format(totals.members) }}</dd></div>
          <div v-if="'visitors' in totals"><dt>访客</dt><dd>{{ number.format(totals.visitors) }}</dd></div>
          <div v-if="'projects' in totals"><dt>项目</dt><dd>{{ number.format(totals.projects) }}</dd></div>
          <div><dt>受管服务器</dt><dd>{{ number.format(totals.managedServers) }}</dd></div>
        </dl>
      </WorkspaceCard>
      <WorkspaceCard v-if="pending" title="待处理事项" icon="check">
        <dl class="summary-metrics">
          <div><dt><NuxtLink :to="actions.APPLICATIONS.to" class="text-link">待审白名单（含续期）</NuxtLink></dt><dd>{{ number.format(pending.applications) }}</dd></div>
          <div><dt><NuxtLink :to="actions.APPEALS.to" class="text-link">待审封禁申诉</NuxtLink></dt><dd>{{ number.format(pending.appeals) }}</dd></div>
        </dl>
      </WorkspaceCard>
      <WorkspaceCard v-if="overview.scope === 'PLATFORM'" title="系统运行状态" icon="activity">
        <dl v-if="operations" class="summary-list">
          <div v-for="(item, key) in operations" :key="key">
            <dt>{{ operationLabels[key] }}</dt>
            <dd>
              <strong>{{ evidenceLabels[item.state] }}</strong>
              <span class="caption">{{ item.evidence }}<template v-if="item.observedAt"> · {{ protectedLocalTime(item.observedAt) }}</template></span>
            </dd>
          </div>
        </dl>
        <p v-else class="state-message">当前运行证据暂不可用。</p>
        <NuxtLink to="/admin/operations" class="text-link">查看运行详情</NuxtLink>
      </WorkspaceCard>
      <WorkspaceCard v-if="overview.scope === 'PLATFORM'" title="文件与存储" icon="cube">
        <template v-if="storage">
          <p class="caption">采样时间：{{ protectedLocalTime(storage.observedAt) }}<strong v-if="storage.aged"> · 样本已过时</strong></p>
          <dl class="summary-metrics storage-metrics">
            <div><dt>原始文件</dt><dd>{{ number.format(BigInt(storage.files)) }}</dd></div>
            <div><dt>原始文件占用（字节）</dt><dd>{{ number.format(BigInt(storage.bytes)) }}</dd></div>
            <div><dt>卷可用空间（字节）</dt><dd>{{ number.format(BigInt(storage.usableBytes)) }}</dd></div>
          </dl>
        </template>
        <p v-else class="state-message">当前存储样本不可用；这不表示没有文件或空间。</p>
        <NuxtLink to="/admin/storage" class="text-link">查看存储详情</NuxtLink>
      </WorkspaceCard>
      <WorkspaceCard v-if="overview.scope === 'PLATFORM'" title="近期治理记录" icon="file">
        <template v-if="governance?.data">
          <ul class="summary-list audit-summary">
            <li v-for="item in governance.data.items" :key="item.id">
              <strong>{{ item.action }}</strong><span>{{ item.module }} · {{ outcomeLabels[item.outcome] }}</span>
              <time class="caption" :datetime="item.occurredAt">{{ protectedLocalTime(item.occurredAt) }}</time>
            </li>
          </ul>
          <p v-if="governance.data.limited" class="caption">这里只显示已确认的可见记录，更多结果请在审计页面核对。</p>
        </template>
        <p v-else class="state-message">{{ governance?.status === 'EMPTY' ? '近 31 天没有可显示的普通治理记录。' : '当前无法确认近期治理记录。' }}</p>
        <NuxtLink to="/admin/audit" class="text-link">查看审计记录</NuxtLink>
      </WorkspaceCard>
      <WorkspaceCard v-if="overview.sections.ACTIONS?.data" title="常用操作" icon="key">
        <ul class="summary-links">
          <li v-for="action in overview.sections.ACTIONS.data" :key="action">
            <NuxtLink :to="actions[action].to" class="button secondary">{{ actions[action].label }}</NuxtLink>
          </li>
        </ul>
      </WorkspaceCard>
    </div>
  </ManagementArea>
</template>

<style scoped>
.management-summary {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 25rem), 1fr));
  gap: 1rem;
  overflow-wrap: anywhere;
}

.summary-actions {
  grid-column: 1 / -1;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: .5rem;
}

.summary-metrics {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 8rem), 1fr));
  gap: .75rem;
}

.summary-metrics > div {
  padding: .75rem;
  border: 1px solid var(--color-border);
  border-radius: 10px;
}

.summary-metrics dd {
  margin-inline-start: 0;
  font-size: 1.35rem;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.platform-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); }

.storage-metrics {
  display: flex;
  flex-wrap: wrap;
}

.storage-metrics > div { flex: 1 1 10rem; }
.storage-metrics dd { font-size: 1.125rem; }

.summary-list,
.summary-links {
  display: grid;
  gap: .75rem;
  padding: 0;
  list-style: none;
}

.summary-list :is(dd, li) {
  display: grid;
  margin-inline-start: 0;
}

.summary-list li + li {
  padding-block-start: .5rem;
  border-top: 1px solid var(--color-border);
}

.summary-links { grid-template-columns: repeat(auto-fit, minmax(min(100%, 8rem), 1fr)); }
.summary-links a { width: 100%; }
</style>
