<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { auditExportBody, fetchAuditFile, fetchRetentionStatus } from '~/utils/audit-retention'
import type { RetentionStatus } from '~/utils/audit-retention'

const status = shallowRef<RetentionStatus | null>(null)
const from = ref('')
const until = ref('')
const action = ref('')
const reason = ref('')
const confirmed = ref(false)
const busy = ref(false)
const error = ref('')
const message = ref('')
const session = useSession()
let live = true
const valid = computed(() => {
  try {
    auditExportBody(from.value, until.value, action.value, reason.value)
    return true
  } catch {
    return false
  }
})

function failure(value: unknown) {
  if (!live) return
  confirmed.value = false
  status.value = null
  const code = value instanceof ApiFailure ? value.code : null
  error.value =
    code === 'RECENT_AUTHENTICATION_REQUIRED'
      ? '导出需要当前浏览器登录最近15分钟SSO密码证据。认证返回后须重新确认导出，不会自动下载。'
      : code === 'VALIDATION_FAILED'
        ? '请检查UTC区间（最多31天）和动作筛选；数据超过1000条时须缩小区间，不会截断或自动重试。'
        : '清理状态或导出文件尚未确认，请检查会话和服务后明确重试；不会把失败当作空日志。'
}

async function load() {
  if (busy.value) return
  busy.value = true
  status.value = null
  error.value = ''
  message.value = ''
  try {
    const value = await fetchRetentionStatus()
    if (live) status.value = value
  } catch (value) {
    failure(value)
  } finally {
    busy.value = false
  }
}

async function download() {
  if (busy.value || !live || !valid.value || !confirmed.value) return
  busy.value = true
  error.value = ''
  message.value = ''
  try {
    const file = await fetchAuditFile(auditExportBody(from.value, until.value, action.value, reason.value))
    if (!live) return
    const url = URL.createObjectURL(file.blob)
    const link = document.createElement('a')
    link.href = url
    link.download = 'laslog-audit.csv'
    document.body.append(link)
    link.click()
    link.remove()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
    message.value = `普通日志文件已生成，导出引用 ${file.id}。原日志仍按既定期限清理。`
  } catch (value) {
    failure(value)
  } finally {
    busy.value = false
    confirmed.value = false
  }
}

watch(
  [from, until, action, reason],
  () => {
    confirmed.value = false
    message.value = ''
  },
  { flush: 'sync' },
)
watch(
  () => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null),
  () => {
    live = false
    status.value = null
    confirmed.value = false
    from.value = ''
    until.value = ''
    action.value = ''
    reason.value = ''
  },
)
onBeforeUnmount(() => {
  live = false
  status.value = null
  reason.value = ''
  confirmed.value = false
})
</script>

<template>
  <section class="entry-panel retention-panel" aria-labelledby="retention-audit-heading" :aria-busy="busy">
    <h3 id="retention-audit-heading">共享保留清理与普通日志导出</h3>
    <p>通知投递后保存90天，已读未读一致；旧登录／刷新历史终态后90天，在安全依赖允许时清理。正在使用的登录、未投递通知、未完成任务和永久删除台账不会按此规则丢弃。</p>
    <button class="button secondary" :disabled="busy" @click="load">检查共享保留清理状态</button>
    <div v-if="status" class="entry-confirm">
      <p>共享批次最近完成：{{ status.sharedCompletedAt ?? '尚未确认' }} · 安全历史批次：{{ status.securityCompletedAt ?? '尚未确认' }}</p>
      <p v-if="status.business">业务文字：业务结束且关联待办解决后保留两日历年；待清字段 {{ status.business.dueFields }}，受活跃／待办依赖保护 {{ status.business.protectedFields }}。批次最近完成：{{ status.business.completedAt ?? '尚未确认' }}。清理文字保留决定、来源与操作人引用。</p>
      <p>通知到期 {{ status.dueNotifications }} · 旧投递起点待纳入 {{ status.legacyNotifications }}</p>
      <p>审计到期 {{ status.dueAudits }}（依赖保护 {{ status.pinnedAudits }}）· 结束登录到期 {{ status.dueEndedSessions }}（当前代次或依赖保护 {{ status.pinnedEndedSessions }}）</p>
      <p v-if="status.lastFailedAt">最近一次失败记录：{{ status.lastFailedAt }}，需结合后续完成时间与依赖检查。</p>
      <p>受保护的旧记录会继续保留；这些聚合信息不代表全平台保留或恢复工作已经完成。</p>
    </div>
    <details class="export-details">
      <summary>按时间范围导出普通操作日志 CSV</summary>
      <form class="entry-confirm" @submit.prevent="download">
        <p>仅平台管理员，须近期SSO密码、理由及明确确认。最多31天、1000条、4MiB；过多时整体拒绝，需缩小区间。仅导出事件／时间／操作主体引用／动作／目标引用／结果，不含密码、Token、完整IP、自由理由或受保护正文。</p>
        <label for="audit-from">导出开始时间（包含，UTC Z）</label>
        <input id="audit-from" v-model="from" :disabled="busy" autocomplete="off" aria-describedby="audit-time-help" />
        <label for="audit-until">导出结束时间（不包含，UTC Z）</label>
        <input
          id="audit-until"
          v-model="until"
          :disabled="busy"
          autocomplete="off"
          aria-describedby="audit-time-help"
        />
        <p id="audit-time-help">例如 2026-10-20T00:00:00Z。结束不得晚于服务器当前时间；原日志过期清理后不能再补导。</p>
        <label for="audit-action">精确动作代码（可选，留空为普通日志全部动作）</label>
        <input id="audit-action" v-model="action" :disabled="busy" autocomplete="off" />
        <label for="audit-export-reason">此次日志导出理由（必填单行，最多512字符）</label>
        <input id="audit-export-reason" v-model="reason" :disabled="busy" autocomplete="off" />
        <label class="checkbox-label">
          <input v-model="confirmed" type="checkbox" :disabled="busy || !valid" />确认按上述区间和筛选导出普通日志快照，不延长原日志保存期限。</label>
        <button class="button primary" :disabled="busy || !valid || !confirmed">明确生成并下载普通日志</button>
      </form>
    </details>
    <p v-if="busy" role="status">正在检查或生成文件，请等待。</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="message" role="status">{{ message }}</p>
  </section>
</template>

<style scoped>
.retention-panel {
  min-width: 0;
  overflow-wrap: anywhere;
}

.export-details > summary {
  min-height: 44px;
  cursor: pointer;
}
</style>
