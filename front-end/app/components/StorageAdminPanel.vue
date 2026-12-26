<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { storageBytes, storageDetail, storageError, storageFiles, storageOwnerLabels, storageOwnerPage, storageResourceKinds, storageResourceLabels, storageResources, storageSummary } from '~/utils/storage-admin'
import type { ProtectedFileRow, StorageFilters, StorageResource, StorageSummary } from '~/utils/storage-admin'

const summary = shallowRef<StorageSummary | null>(null)
const rows = shallowRef<StorageResource[] | null>(null)
const detail = shallowRef<StorageResource | null>(null)
const files = shallowRef<ProtectedFileRow[] | null>(null)
const next = ref<string | null>(null), filesNext = ref<string | null>(null)
const active = shallowRef<StorageFilters>({ kind: '', projectId: null, q: '', order: 'BYTES' })
const filters = reactive({ ...active.value })
const project = shallowRef<StorageResource | null>(null)
const summaryRequest = usePanelRequest(), resourcesRequest = usePanelRequest(), detailRequest = usePanelRequest()
const { busy: sampling, error: summaryError } = summaryRequest
const { busy: searching, error: listError } = resourcesRequest
const { busy: inspecting, error: detailError } = detailRequest
const detailHeading = ref<HTMLElement | null>(null)
let timer: ReturnType<typeof setInterval> | undefined
const categories = computed(() => summary.value ? [
  { label: '上传', value: summary.value.upload },
  { label: '普通下载', value: summary.value.ordinary },
  { label: '派生图下载', value: summary.value.preview },
] : [])
const originalBytes = computed(() => summary.value?.volume?.originals.reduce((sum, row) => sum + BigInt(row.bytes), 0n).toString() ?? null)

function closeDetail() {
  detailRequest.reset()
  detail.value = null; files.value = null; filesNext.value = null
}
function restricted(cause: unknown, force = false) {
  if (!force && (!(cause instanceof ApiFailure) || ![401, 403, 503].includes(cause.status ?? 0))) return
  summary.value = null; rows.value = null; next.value = null; project.value = null
  filters.projectId = null; active.value = { ...active.value, projectId: null }
  summaryRequest.reset(); resourcesRequest.reset(); closeDetail()
}
function refreshSummary() {
  return summaryRequest.run(storageSummary, value => { summary.value = value }, (cause) => {
    summary.value = null
    restricted(cause, true)
    summaryRequest.error.value = storageError(cause)
  })
}
function list(cursor: string | null = null) {
  if (searching.value) return
  closeDetail(); rows.value = null; next.value = null
  const inputs = active.value
  return resourcesRequest.run(() => storageResources(inputs, cursor), (page) => {
    rows.value = page.items; next.value = page.nextCursor
  }, (cause) => {
    if (inputs.projectId && cause instanceof ApiFailure && cause.status === 404) {
      project.value = null; filters.projectId = null; active.value = { ...inputs, projectId: null }
    }
    restricted(cause)
    resourcesRequest.error.value = storageError(cause)
  })
}
function applyFilters() {
  resourcesRequest.reset()
  active.value = { ...filters, q: filters.q.trim() }
  return list()
}
function browseProject(row: StorageResource | null) {
  project.value = row; filters.projectId = row?.id ?? null; filters.kind = ''
  return applyFilters()
}
function inspect(row: StorageResource, cursor: string | null = null) {
  closeDetail()
  return detailRequest.run(async (current) => {
    const verified = await storageDetail(row.kind, row.id)
    if (!current() || verified.kind === 'PROJECT') return { verified, page: null }
    return { verified, page: await storageFiles(verified, cursor) }
  }, ({ verified, page }) => {
    detail.value = verified
    files.value = page?.items ?? null; filesNext.value = page?.nextCursor ?? null
    void nextTick(() => detailHeading.value?.focus())
  }, (cause) => {
    restricted(cause)
    detailRequest.error.value = storageError(cause)
  })
}
onMounted(() => {
  void refreshSummary(); void list()
  timer = setInterval(() => { if (document.visibilityState === 'visible') void refreshSummary() }, 30_000)
})
onScopeDispose(() => { if (timer) clearInterval(timer) })
</script>

<template>
  <div class="stack-cards">
    <WorkspaceCard title="存储概览" icon="file">
      <template #action><button class="button secondary" :disabled="sampling" @click="refreshSummary">刷新状态</button></template>
      <p v-if="summaryError" role="alert">{{ summaryError }}</p>
      <p v-else-if="sampling && !summary" role="status">正在检查存储与传输状态…</p>
      <template v-if="summary">
        <p class="storage-state"><strong>{{ summary.ready ? '私有存储可用' : '私有存储未就绪' }}</strong><span v-if="summary.volume">容量采样于 {{ new Date(summary.volume.observedAt).toLocaleString('zh-CN') }}</span></p>
        <dl class="storage-numbers">
          <div><dt>存储卷可用 / 总容量</dt><dd>{{ summary.volume ? `${storageBytes(summary.volume.usableBytes)} / ${storageBytes(summary.volume.totalBytes)}` : '未采样' }}</dd></div>
          <div><dt>活跃原件</dt><dd>{{ originalBytes === null ? '未采样' : storageBytes(originalBytes) }}</dd></div>
          <div><dt>派生图（上次完整巡检）</dt><dd>{{ summary.derivatives.bytes === null ? '尚无完整样本' : `${storageBytes(summary.derivatives.bytes)} · ${summary.derivatives.files} 件` }}</dd></div>
          <div><dt>待清理原件</dt><dd>{{ summary.volume ? `${storageBytes(summary.volume.pendingBytes)} · ${summary.volume.pendingFiles} 件` : '未采样' }}</dd></div>
        </dl>
        <details v-if="summary.volume">
          <summary>按存储归属查看原件分布</summary>
          <p v-if="!summary.volume.originals.length">采样时没有活跃原件。</p>
          <ul v-else><li v-for="row in summary.volume.originals" :key="`${row.ownerKind}-${row.contentKind}`">{{ storageOwnerLabels[row.ownerKind] }} · {{ row.contentKind === 'IMAGE' ? '已识别图片' : '其他或未分类' }} · {{ row.files }} 件 · {{ storageBytes(row.bytes) }}</li></ul>
          <p>活跃原件为平台级库存汇总，不表示每件文件都可读取。</p>
        </details>
      </template>
    </WorkspaceCard>

    <WorkspaceCard title="资源占用" icon="cube">
      <p>仅列当前可查看业务资源。项目是所属资源的汇总，不与资源明细重复计费；历史公告附件不计入资源明细。</p>
      <p v-if="project" class="actions">范围：{{ project.title }} <button class="button secondary" type="button" @click="browseProject(null)">清除项目范围</button></p>
      <form class="storage-filters" @submit.prevent="applyFilters">
        <label>资源名称<input v-model="filters.q" type="search" maxlength="64" placeholder="按名称查找" /></label>
        <label>业务类型<select v-model="filters.kind"><option value="">全部业务资源</option><option v-for="kind in storageResourceKinds.filter(k => !project || k !== 'PROJECT')" :key="kind" :value="kind">{{ storageResourceLabels[kind] }}</option></select></label>
        <label>排序<select v-model="filters.order"><option value="BYTES">占用大小（由高到低）</option><option value="FILES">文件数量（由高到低）</option></select></label>
        <button class="button primary" type="submit">查看资源</button>
      </form>
      <p v-if="searching" role="status">正在读取资源占用…</p>
      <p v-else-if="listError" role="alert">{{ listError }}</p>
      <p v-else-if="rows?.length === 0">未找到匹配的资源。可以更改名称、类型或项目范围。</p>
      <ul v-else-if="rows?.length" class="resource-rows">
        <li v-for="row in rows" :key="`${row.kind}-${row.id}`">
          <div><span class="row-type">{{ storageResourceLabels[row.kind] }}</span><strong>{{ row.title }}</strong></div>
          <span class="row-size">{{ storageBytes(row.bytes) }} · {{ row.files }} 件</span>
          <button class="button secondary" type="button" :aria-label="`查看 ${row.title} 的存储详情`" @click="inspect(row)">查看详情</button>
        </li>
      </ul>
      <button v-if="next" type="button" class="button secondary" :disabled="searching" @click="list(next)">下一页资源</button>
      <p v-if="inspecting" role="status">正在重新核验资源并读取允许访问的文件…</p>
      <p v-else-if="detailError" role="alert">{{ detailError }}</p>
      <section v-if="detail" class="storage-detail" aria-labelledby="storage-detail-title">
        <h3 id="storage-detail-title" ref="detailHeading" tabindex="-1">{{ detail.title }} · 存储详情</h3>
        <p>{{ storageResourceLabels[detail.kind] }} · {{ detail.files }} 件原件（{{ storageBytes(detail.bytes) }}），其中 {{ detail.imageFiles }} 件已识别图片（{{ storageBytes(detail.imageBytes) }}）。</p>
        <div class="actions">
          <NuxtLink class="text-link" :to="storageOwnerPage(detail)">打开原业务页面<AppIcon name="arrow" :size="18" /></NuxtLink>
          <NuxtLink class="text-link" :to="{ path: '/admin/audit', query: { targetKind: detail.kind, targetId: detail.id } }">查看该资源的普通日志<AppIcon name="arrow" :size="18" /></NuxtLink>
          <button v-if="detail.kind === 'PROJECT'" type="button" class="button secondary" @click="browseProject(detail)">查看项目内资源</button>
          <button type="button" class="button secondary" @click="closeDetail">关闭详情</button>
        </div>
        <p v-if="files?.length === 0">当前没有可读取的文件。</p>
        <ProtectedFileList v-else-if="files" :files="files" />
        <button v-if="filesNext" type="button" class="button secondary" @click="inspect(detail, filesNext)">下一页文件</button>
      </section>
    </WorkspaceCard>

    <WorkspaceCard title="当前传输" icon="activity">
      <p v-if="!summary">暂未取得传输状态。请在存储概览刷新。</p>
      <template v-else>
        <p>下载合计 <strong>{{ summary.downloads }} / {{ summary.downloadLimit }}</strong> · 派生图待处理 {{ summary.derivatives.queued }}、处理中 {{ summary.derivatives.processing }}。</p>
        <dl class="storage-numbers">
          <div v-for="category in categories" :key="category.label">
            <dt>{{ category.label }}并发</dt>
            <dd>{{ category.value.active }} / {{ category.value.limit }} <small>每人最多 {{ category.value.principalLimit }}</small></dd>
            <dd class="transfer-note">已处理 {{ storageBytes(category.value.bytes) }} · 完成 {{ category.value.completed }} · 失败 {{ category.value.failed }}<br />拒绝：全站 {{ category.value.globalRejected }} / 每人限额 {{ category.value.principalRejected }}</dd>
          </div>
        </dl>
        <p class="transfer-note">计数从服务进程启动时累计，不代表浏览器已收到完整文件。派生图处理失败 {{ summary.derivatives.failed }} 次；原图回落使用普通下载额度。</p>
      </template>
    </WorkspaceCard>
  </div>
</template>

<style scoped>
.storage-numbers, .storage-filters, .resource-rows {
  display: grid;
  gap: .65rem;
}

.storage-numbers {
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 11rem), 1fr));
  margin-block: .8rem;
}

.storage-numbers > div {
  border: 1px solid var(--color-border);
  border-radius: .6rem;
  padding: .65rem;
  min-width: 0;
}

.storage-numbers dt, .transfer-note, .row-type { color: var(--color-muted); }

.storage-numbers dd {
  margin: .3rem 0 0;
  font-variant-numeric: tabular-nums;
  overflow-wrap: anywhere;
}

.storage-numbers dd:first-of-type { font-weight: 650; }

.storage-state span {
  display: block;
  color: var(--color-muted);
}

.storage-filters {
  margin-block: .8rem;
  align-items: end;
}

.storage-filters label {
  display: grid;
  gap: .3rem;
  min-width: 0;
}

.storage-filters :is(input, select), .button, summary { min-height: 44px; }
.storage-filters :is(input, select) { width: 100%; }

.resource-rows {
  padding: 0;
  list-style: none;
}

.resource-rows li {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  align-items: center;
  column-gap: .65rem;
  border-block-start: 1px solid var(--color-border);
  padding-block: .45rem;
  overflow-wrap: anywhere;
}

.resource-rows li > div, .row-size { grid-column: 1; }

.resource-rows li > button {
  grid-column: 2;
  grid-row: 1 / span 2;
}

.row-type {
  display: inline-block;
  margin-inline-end: .5rem;
}

.storage-detail {
  margin-block-start: 1rem;
  padding-block-start: 1rem;
  border-block-start: 1px solid var(--color-border);
  overflow-wrap: anywhere;
}

.storage-detail h3 { margin-block-start: 0; }

@media (width >= 950px) {
  .storage-filters { grid-template-columns: minmax(8rem, 1fr) minmax(7rem, auto) auto auto; }
  .resource-rows li { grid-template-columns: minmax(0, 1fr) minmax(8rem, auto) auto; }
  .resource-rows li > :is(div, .row-size, button) { grid-area: auto; }
}
</style>
