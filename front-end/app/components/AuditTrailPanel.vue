<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import {
  auditActorNames, auditActors, auditModuleNames, auditModules, auditOutcomeNames, auditOutcomes,
  auditTargetNames, auditTargets, isAuditAction, isAuditId, isChoice, isQualificationFailure, readAuditDetail, readAuditPage,
} from '~/utils/admin-observations'
import type { AuditDetail, AuditEvent, AuditPage } from '~/utils/admin-observations'

const route = useRoute()
const session = useSession()
const props = defineProps<{ principalId: string }>()
const subject = computed(() => session.state.value.status === 'authenticated' ? session.state.value.user.sub : null)
const date = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'medium', timeZone: 'UTC' })
const localInput = (at: number) => new Date(at).toISOString().slice(0, 19)
const initial = Date.now()
const filters = reactive({
  fromAt: localInput(initial - 7 * 86400000), untilAt: localInput(initial), actorId: '', actorKind: '', module: '', action: '', outcome: '', targetKind: '', targetId: '',
})
const page = shallowRef<AuditPage | null>(null)
const detail = shallowRef<AuditDetail | null>(null)
const selected = ref<AuditEvent | null>(null)
const pending = ref(false)
const detailsPending = ref(false)
const error = ref('')
const detailError = ref('')
const pageNumber = ref(0)
let run: AbortController | null = null
let detailsRun: AbortController | null = null
let applied: URLSearchParams | null = null
const linkTarget = computed(() => isChoice(auditTargets, route.query.targetKind) && isAuditId(route.query.targetId)
  ? { kind: route.query.targetKind, id: route.query.targetId } : null)
function dateLabel(at: string) { return date.format(new Date(at)) }
function actorLabel(event: AuditEvent) {
  return event.actorKind === 'SYSTEM' ? '系统' : event.actorId ?? '人员引用不可用'
}
function close() {
  detailsRun?.abort()
  detailsRun = null
  selected.value = null
  detail.value = null
  detailError.value = ''
  detailsPending.value = false
}
function clear() {
  close()
  run?.abort()
  run = null
  applied = null
  pageNumber.value = 0
  page.value = null
  pending.value = false
  error.value = ''
}
function parameters() {
  const from = Date.parse(`${filters.fromAt}Z`), until = Date.parse(`${filters.untilAt}Z`)
  if (!Number.isFinite(from) || !Number.isFinite(until) || from >= until || until > Date.now() || until - from > 31 * 86400000)
    throw new Error('请输入过去的有效 UTC 时间区间，结束晚于开始且最多 31 天。')
  if ((filters.actorId && !isAuditId(filters.actorId)) || (filters.actorId && filters.actorKind === 'SYSTEM'))
    throw new Error('请输入有效人员标识；系统事件不带人员标识。')
  if ((filters.targetId || filters.targetKind) && (!isAuditId(filters.targetId) || !isChoice(auditTargets, filters.targetKind)))
    throw new Error('目标类型和有效的目标标识必须一起填写。')
  if (filters.action && !isAuditAction(filters.action)) throw new Error('动作使用准确的英文标记，例如 PLATFORM_SUSPEND。')
  const query = new URLSearchParams({ fromAt: new Date(from).toISOString(), untilAt: new Date(until).toISOString() })
  for (const key of ['actorId', 'actorKind', 'module', 'action', 'outcome', 'targetKind', 'targetId'] as const) {
    if (filters[key]) query.set(key, filters[key])
  }
  return query
}
async function search(next = false) {
  if (!subject.value || (next && (pending.value || !applied || !page.value?.nextCursor))) return
  const cursor = next ? page.value?.nextCursor : null
  if (!next) {
    clear()
    try { applied = parameters() }
    catch (cause) { error.value = (cause as Error).message; return }
  }
  if (!applied) return
  const query = new URLSearchParams(applied)
  if (cursor) query.set('cursor', cursor)
  const request = new AbortController()
  run = request
  pending.value = true
  error.value = ''
  try {
    const result = await readAuditPage(query, request.signal)
    if (run !== request) return
    page.value = result
    pageNumber.value += 1
  }
  catch (cause) {
    if (run !== request) return
    const denied = isQualificationFailure(cause)
    if (denied) clear()
    error.value = denied ? '当前资格未通过，已隐藏日志。' : '无法完成查询；不会把读取失败当作无记录。若分页已过期，请重新查询。'
  }
  finally { if (run === request) pending.value = false }
}
async function open(event: AuditEvent) {
  close()
  selected.value = event
  detailsPending.value = true
  const request = new AbortController()
  detailsRun = request
  try {
    const result = await readAuditDetail(event.id, request.signal)
    if (detailsRun === request) detail.value = result
  }
  catch (cause) {
    if (detailsRun !== request) return
    if (isQualificationFailure(cause)) {
      clear()
      error.value = '当前资格未通过，已隐藏日志。'
    } else if (cause instanceof ApiFailure && cause.status === 404) {
      if (page.value) page.value = { ...page.value, items: page.value.items.filter(item => item.id !== event.id) }
      detailError.value = '记录已不在可查看范围内，可能已过期。'
    } else detailError.value = '记录详情尚未确认，请关闭后重试。'
  }
  finally { if (detailsRun === request) detailsPending.value = false }
}
function applyLink() {
  filters.targetKind = linkTarget.value?.kind ?? ''
  filters.targetId = linkTarget.value?.id ?? ''
  if (subject.value && linkTarget.value) void search()
  else clear()
}
onMounted(applyLink)
watch(linkTarget, applyLink)
watch([subject, () => props.principalId], clear, { flush: 'sync' })
onBeforeUnmount(clear)
</script>

<template>
  <WorkspaceCard title="在线查询普通操作日志" icon="shield">
    <p>时间使用 UTC，单次最多 31 天。仅展示允许的已保留记录；人员是执行人，目标是动作涉及的成员或资源。</p>
    <p v-if="linkTarget" class="notice">从{{ auditTargetNames[linkTarget.kind] }}管理筛选目标，不是筛选执行人。<NuxtLink class="text-link" to="/admin/audit">清除来源筛选</NuxtLink></p>
    <form class="audit-form" @submit.prevent="search()">
      <label>开始（含）<input v-model="filters.fromAt" type="datetime-local" step="1" required /></label>
      <label>结束（不含）<input v-model="filters.untilAt" type="datetime-local" step="1" required /></label>
      <label>执行人类型<select v-model="filters.actorKind"><option value="">不限</option><option v-for="kind in auditActors" :key="kind" :value="kind">{{ auditActorNames[kind] }}</option></select></label>
      <label>执行人标识<input v-model.trim="filters.actorId" maxlength="36" spellcheck="false" placeholder="人员 UUID" /></label>
      <label>模块<select v-model="filters.module"><option value="">不限</option><option v-for="module in auditModules" :key="module" :value="module">{{ auditModuleNames[module] }}</option></select></label>
      <label>动作标记<input v-model.trim="filters.action" maxlength="48" spellcheck="false" placeholder="如 PLATFORM_SUSPEND" /></label>
      <label>结果<select v-model="filters.outcome"><option value="">不限</option><option v-for="outcome in auditOutcomes" :key="outcome" :value="outcome">{{ auditOutcomeNames[outcome] }}</option></select></label>
      <label>目标类型<select v-model="filters.targetKind"><option value="">不限</option><option v-for="kind in auditTargets" :key="kind" :value="kind">{{ auditTargetNames[kind] }}</option></select></label>
      <label>目标标识<input v-model.trim="filters.targetId" maxlength="36" spellcheck="false" placeholder="成员或资源 UUID" /></label>
      <button class="button primary" type="submit" :disabled="pending">{{ pending ? '正在查询…' : '查询日志' }}</button>
    </form>
    <p v-if="error" class="notice danger" role="alert">{{ error }}</p>
    <div v-if="page" class="audit-results" :aria-busy="pending">
      <div v-if="page.items.length" class="audit-table" role="region" aria-label="审计查询结果" tabindex="0">
        <table>
          <thead><tr><th scope="col">发生时间（UTC）</th><th scope="col">模块与动作</th><th scope="col">执行人</th><th scope="col">目标</th><th scope="col">结果</th><th scope="col">查看</th></tr></thead>
          <tbody><tr v-for="event in page.items" :key="event.id">
            <td><time :datetime="event.occurredAt">{{ dateLabel(event.occurredAt) }}</time></td><td>{{ auditModuleNames[event.module] }}<code>{{ event.action }}</code></td>
            <td :class="{ 'audit-id': event.actorId }">{{ actorLabel(event) }}</td><td>{{ event.target ? auditTargetNames[event.target.kind] : '—' }}<code v-if="event.target" class="audit-id">{{ event.target.id }}</code></td>
            <td>{{ auditOutcomeNames[event.outcome] }}</td><td><button class="text-link" type="button" :aria-label="`查看详情 ${event.action} ${dateLabel(event.occurredAt)}`" @click="open(event)">详情</button></td>
          </tr></tbody>
        </table>
      </div>
      <p v-else role="status">{{ page.nextCursor ? '本批没有匹配记录；仍可查看更早的记录。' : '当前条件下没有更多可见记录。' }}</p>
      <div class="audit-pages" role="status"><span>第 {{ pageNumber }} 批 · {{ page.items.length }} 条</span><button v-if="page.nextCursor" class="button secondary" type="button" :disabled="pending" @click="search(true)">查看更早记录</button></div>
    </div>
    <CommunityDialog v-if="selected" title="普通审计详情" placement="end" @close="close">
      <p v-if="detailsPending" role="status">正在重新核验并读取记录…</p>
      <p v-else-if="detailError" class="notice warning" role="status">{{ detailError }}</p>
      <template v-else-if="detail">
        <dl class="audit-detail">
          <dt>记录标识</dt><dd><code>{{ detail.event.id }}</code></dd>
          <dt>发生时间</dt><dd><time :datetime="detail.event.occurredAt">{{ dateLabel(detail.event.occurredAt) }} UTC</time></dd>
          <dt>模块 / 动作</dt><dd>{{ auditModuleNames[detail.event.module] }} · <code>{{ detail.event.action }}</code></dd>
          <dt>执行人</dt><dd>{{ actorLabel(detail.event) }}</dd>
          <dt>结果</dt><dd>{{ auditOutcomeNames[detail.event.outcome] }}</dd>
          <dt v-if="detail.event.target">目标</dt><dd v-if="detail.event.target">{{ auditTargetNames[detail.event.target.kind] }} · <code>{{ detail.event.target.id }}</code></dd>
          <dt v-if="detail.requestId">请求引用</dt><dd v-if="detail.requestId"><code>{{ detail.requestId }}</code></dd>
        </dl>
        <p>此处不展示原因、内容或独立调查资料。目标引用不授予访问资源的权限。</p>
      </template>
    </CommunityDialog>
  </WorkspaceCard>
</template>

<style scoped>
.audit-form {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 180px), 1fr));
  align-items: end;
  gap: 12px;
}

.audit-form label {
  display: grid;
  gap: 4px;
}

.audit-form input, .audit-form select {
  min-width: 0;
  width: 100%;
  min-height: 44px;
}

.audit-results { margin-top: 16px; }

.audit-table {
  max-width: 100%;
  overflow: auto;
}

.audit-table table {
  width: 100%;
  min-width: 650px;
  border-collapse: collapse;
  text-align: left;
}

.audit-table th, .audit-table td {
  border-bottom: 1px solid var(--color-border);
  padding: 8px;
}

.audit-table th { background: var(--color-soft); }

.audit-table code {
  display: block;
  padding: 2px 0;
}

.audit-id {
  max-width: 175px;
  overflow-wrap: anywhere;
}

.audit-pages {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding-top: 10px;
}

.audit-detail {
  display: grid;
  grid-template-columns: minmax(68px, 25%) 1fr;
  gap: 10px;
}

.audit-detail dt { font-weight: 700; }

.audit-detail dd {
  margin: 0;
  overflow-wrap: anywhere;
}
</style>
