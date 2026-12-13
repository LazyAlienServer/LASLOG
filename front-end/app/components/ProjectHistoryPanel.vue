<script setup lang="ts">
import { fetchProjectHistory } from '~/utils/project-history'
import type { ProjectHistory, ProjectHistoryResource } from '~/utils/project-history'

const props = defineProps<{ projectId: string; generalAudit: boolean }>()
const resourceType = ref<ProjectHistoryResource>('MEMBER_INVITATION')
const resourceId = ref('')
const general = ref(false)
const page = shallowRef<ProjectHistory | null>(null)
const busy = ref(false)
const error = ref('')
let generation = 0

function clear() {
  generation++
  page.value = null
  error.value = ''
  busy.value = false
}

async function load(next = false) {
  if (busy.value || (next && !page.value?.nextCursor)) return
  const cursor = next ? page.value!.nextCursor : null
  const current = ++generation
  page.value = null
  busy.value = true
  error.value = ''
  try {
    const result = await fetchProjectHistory(
      props.projectId,
      props.generalAudit && general.value ? null : { type: resourceType.value, id: resourceId.value.trim() },
      cursor,
    )
    if (current === generation) page.value = result
  } catch {
    if (current === generation)
      error.value =
        '当前审计／资源历史范围不可确认，旧页面已清除；不能用角色管理权读取一般审计、负责人投票或安全资料。续页失效须明确重读第一页。'
  } finally {
    if (current === generation) busy.value = false
  }
}

watch([resourceType, resourceId, general], clear, { flush: 'sync' })
watch(() => props.projectId, clear, { flush: 'sync' })
onBeforeUnmount(clear)
</script>

<template>
  <section class="entry-panel" aria-labelledby="project-history-heading" :aria-busy="busy">
    <h3 id="project-history-heading">项目业务审计／精确资源历史</h3>
    <p>负责人／平台审阅可读有界业务审计；受委派管理员只读当前可管理资源普通历史及本人回执。负责人共识同意／拒绝属于合法治理证据，不是私密投票选票。项目根删除后只有当前平台审阅可读原保留期内的独立证据，不恢复旧负责人ACL；没有网络安全来源、退役资料或私密投票。</p>
    <label v-if="generalAudit" class="checkbox-label">
      <input v-model="general" type="checkbox" :disabled="busy" />读取此项目一般业务审计（负责人／平台审阅）</label>
    <template v-if="!general || !generalAudit">
      <label for="project-history-type">精确资源类型</label>
      <select id="project-history-type" v-model="resourceType" :disabled="busy">
        <option value="MEMBER_INVITATION">成员邀请</option>
        <option value="MEMBERSHIP">成员关系</option>
        <option value="ROLE_ASSIGNMENT">普通角色分配</option>
        <template v-if="generalAudit">
          <option value="ROLE">普通角色定义</option>
          <option value="ADMINISTRATOR_ASSIGNMENT">管理员分配</option>
          <option value="OWNER_PROPOSAL">负责人提案及合法共识证据</option>
        </template>
      </select>
      <label for="project-history-id">已知精确业务资源引用</label>
      <input id="project-history-id" v-model="resourceId" :disabled="busy" autocomplete="off" />
    </template>
    <button
      class="button secondary"
      :disabled="busy || (!(general && generalAudit) && !resourceId.trim())"
      @click="load()"
    >明确读取项目业务历史第一页</button>
    <div v-if="page" class="entry-confirm">
      <p v-if="!page.items.length">当前有界范围没有历史，不提供不可读记录计数。</p>
      <div v-for="row in page.items" :key="row.eventId">
        <p>{{ row.action }} · {{ row.outcome }} · {{ row.occurredAt }}</p>
        <p>操作主体 {{ row.actor.kind === 'SYSTEM' ? '系统' : row.actor.kind === 'DELETED_USER' ? '已删除用户' : '用户' }} {{ row.actor.principalId ?? '' }}</p>
        <p>理由：<RetainedText :text="row.reason" :expired="row.reasonExpired" />
        </p>
        <p v-if="row.previousVisibility || row.resultingVisibility">原可见性 {{ row.previousVisibility }} → {{ row.resultingVisibility }}</p>
        <p v-if="row.consent">实际负责人共识证据：提案人 {{ row.consent.proposerId }} · 候选 {{ row.consent.candidateId }} · {{ row.consent.response }} · {{ row.consent.respondedAt }} · 原负责人集合 {{ row.consent.ownerSetVersion }}。保留原事实，不是当前所有权许可。</p>
      </div>
      <button v-if="page.nextCursor" class="button secondary" :disabled="busy" @click="load(true)">读取下一页项目业务历史</button>
      <p v-else>已到本次范围末页，无全量计数。</p>
    </div>
    <p v-if="busy" role="status">正在读取当前授权项目历史。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
