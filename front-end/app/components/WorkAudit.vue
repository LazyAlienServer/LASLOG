<script setup lang="ts">
import { decodeEnvelope, isRecord, requestJson } from '~/utils/api'
import { pageInstant, protectedCursor, protectedLocalTime, protectedPageQuery } from '~/utils/protected-page'
import { describeWorkError, isWorkId } from '~/utils/works'

const props = defineProps<{ id: string }>()
interface AuditEntry { eventId: string, action: string, reason: string | null, occurredAt: string }
const rows = shallowRef<AuditEntry[] | null>(null)
const next = ref<string | null>(null)
const loading = ref(false)
const error = ref('')
let generation = 0
onBeforeUnmount(() => { generation++ })
const labels: Record<string, string> = {
  WORK_CREATED: '创建草稿', WORK_CONTENT_UPDATED: '更新正文资料', WORK_PUBLISHED: '发布', WORK_UNPUBLISHED: '撤回为草稿', WORK_ARCHIVED: '归档', WORK_RESTORED: '恢复发布',
  WORK_VISIBILITY_CHANGED: '调整可见性', WORK_VISITOR_ADMISSION_CHANGED: '调整访客准入', WORK_FILE_UPLOADED: '上传文件', WORK_FILE_USES_CHANGED: '调整文件用途', WORK_FILE_DELETED: '删除未引用文件',
  WORK_ATTRIBUTION_REQUESTED: '邀请署名', WORK_ATTRIBUTION_ACCEPTED: '同意署名', WORK_ATTRIBUTION_REJECTED: '拒绝署名', WORK_ATTRIBUTION_CANCELLED: '撤销邀请', WORK_ATTRIBUTION_REMOVED: '移除署名', WORK_ATTRIBUTION_WITHDRAWN: '退出署名', WORK_ATTRIBUTION_EXPIRED: '署名邀请过期',
  WORK_DRAFT_DELETED: '删除未发布草稿', WORK_DELETION_REQUESTED: '请求永久删除', WORK_DELETION_CANCELLED: '撤销永久删除', WORK_DELETION_HELD: '暂停删除', WORK_DELETION_UNHELD: '解除删除暂停',
}
async function load(cursor: string | null = null) {
  if (!isWorkId(props.id)) return
  const id = props.id, stamp = ++generation
  rows.value = null; next.value = null; error.value = ''; loading.value = true
  try {
    const value = await requestJson(`/api/v1/works/${id}/audit${protectedPageQuery(cursor, 20)}`, decodeEnvelope(v => {
      if (!isRecord(v) || !Array.isArray(v.items) || v.items.length > 20) throw new Error('Invalid work audit page')
      const items = v.items.map((row): AuditEntry => {
        if (!isRecord(row) || row.workId !== id || !isWorkId(row.eventId) || typeof row.action !== 'string' || !/^(PLATFORM_)?WORK_[A-Z_]{1,80}$/.test(row.action) || !pageInstant(row.occurredAt) || (row.reason !== null && (typeof row.reason !== 'string' || [...row.reason].length > 512))) throw new Error('Invalid work audit event')
        return { eventId: row.eventId, action: row.action, reason: row.reason, occurredAt: row.occurredAt }
      })
      return { items, next: protectedCursor(v.nextCursor) }
    }))
    if (stamp === generation) { rows.value = value.items; next.value = value.next }
  }
  catch (failure) { if (stamp === generation) error.value = describeWorkError(failure) }
  finally { if (stamp === generation) loading.value = false }
}
</script>

<template>
  <WorkspaceCard title="作品操作记录" icon="activity">
    <p>仅显示获准读取的操作与原因，不包含旧正文或附件历史。</p>
    <div class="actions"><button class="button secondary" :disabled="loading" @click="load()">读取操作记录</button><button v-if="next" class="button secondary" :disabled="loading" @click="load(next)">下一页</button></div>
    <p v-if="loading" role="status">正在读取记录…</p>
    <p v-else-if="error" role="alert">{{ error }}</p>
    <p v-else-if="rows?.length === 0">当前没有可读取的记录。</p>
    <ul v-else-if="rows" class="work-audit">
      <li v-for="row in rows" :key="row.eventId">
        {{ row.action.startsWith('PLATFORM_') ? '平台代行 · ' : '' }}{{ labels[row.action.replace(/^PLATFORM_/, '')] ?? row.action }} · <time :datetime="row.occurredAt">{{ protectedLocalTime(row.occurredAt) }}</time>
        <p v-if="row.reason">{{ row.reason }}</p>
      </li>
    </ul>
  </WorkspaceCard>
</template>

<style scoped>
.work-audit {
  display: grid;
  gap: .65rem;
  padding-inline-start: 1.4rem;
  overflow-wrap: anywhere;
}
</style>
