<script setup lang="ts">
import { announcementContent, announcementExpiry, announcementFailure, announcementScope, createAnnouncement } from '~/utils/announcements'
import type { Content, Presentation, Scope, ScopeKind } from '~/utils/announcements'
import { useAnnouncementOperations } from '~/utils/announcements-operations'
import { bulletinCreationScope, bulletinScopeLabels, fixedBulletinScope } from '~/utils/bulletins'

const props = defineProps<{ selected: string | null, serverId?: string, projectId?: string, platformAllowed?: boolean, managementConsole?: boolean }>()
const route = useRoute()
const emit = defineEmits<{ created: [] }>()
const fixed = computed(() => fixedBulletinScope(props.serverId, props.projectId))
const scopeKind = ref<ScopeKind | ''>(props.platformAllowed ? 'PLATFORM' : '')
const scopeId = ref('')
const checked = shallowRef<Scope | null>(null)
const checkState = ref('')
const checking = ref(false)
const content = reactive<Content>({ title: '', body: '' })
const presentation = reactive<Presentation>({ priority: 'NORMAL', requiresAck: false, visitorAdmission: false, expiresAt: null })
const expiry = ref('')
const confirmed = ref(false)
const inputError = ref('')
const { busy, unknown, error, snapshot, receipt, submit, reconcile } = useAnnouncementOperations()

let generation = 0
async function verify() {
  checked.value = null; checkState.value = ''; confirmed.value = false
  const request = ++generation
  let scope: Scope
  try {
    const kind = fixed.value?.kind ?? scopeKind.value
    if (!kind || fixed.value === null || kind === 'PLATFORM' && !props.platformAllowed) throw new Error('Invalid scope')
    scope = announcementScope(kind, fixed.value?.id ?? scopeId.value.trim())
  }
  catch { checkState.value = '请选择有效的创建范围。'; return }
  checking.value = true
  try {
    await bulletinCreationScope('announcements', { kind: scope.scopeKind, id: scope.scopeId })
    if (request !== generation) return
    checked.value = scope; checkState.value = '已确认此范围的管理权限。'
  }
  catch (cause) { if (request === generation) checkState.value = announcementFailure(cause) }
  finally { if (request === generation) checking.value = false }
}
watch(scopeKind, () => { scopeId.value = '' })
watch([scopeKind, scopeId, fixed, () => props.platformAllowed, () => props.selected], () => {
  generation++; checked.value = null; checkState.value = ''; checking.value = false; confirmed.value = false
}, { flush: 'sync' })
watch(() => props.platformAllowed, allowed => { if (!allowed && scopeKind.value === 'PLATFORM') scopeKind.value = '' })
watch([() => content.title, () => content.body, presentation, expiry], () => { confirmed.value = false })
onBeforeUnmount(() => { generation++ })
watch(() => presentation.priority, (value) => { if (value === 'NORMAL') presentation.requiresAck = false })
async function createDraft() {
  const scope = checked.value
  if (!scope || !confirmed.value || busy.value || unknown.value || checking.value) return
  inputError.value = ''
  let submittedContent: Content, expiresAt: string | null
  try { submittedContent = announcementContent(content); expiresAt = announcementExpiry(expiry.value) }
  catch { inputError.value = '请填写单行标题，避免控制字符，并选用将来的到期时间。'; return }
  const submittedPresentation = { ...presentation, expiresAt }
  const result = await submit({ action: 'ANNOUNCEMENT_CREATED', announcementId: null }, async () => {
    await bulletinCreationScope('announcements', { kind: scope.scopeKind, id: scope.scopeId })
    return saved => createAnnouncement(scope, submittedContent, submittedPresentation, saved)
  })
  if (result) finish()
}
function finish() {
  content.title = ''; content.body = ''; confirmed.value = false
  emit('created')
}
async function readReceipt() {
  const unresolved = unknown.value
  if (await reconcile() && unresolved) finish()
}
</script>

<template>
  <WorkspaceCard title="新建公告草稿" icon="settings" subtitle="先选择并核验发布范围。保存草稿不会立即发布。">
    <form class="announcement-form" @submit.prevent="verify">
      <p v-if="fixed">创建范围：{{ bulletinScopeLabels[fixed.kind] }}</p>
      <template v-else>
        <label>创建范围 <select v-model="scopeKind" required :disabled="checking || busy || unknown"><option value="">请选择</option><option v-if="platformAllowed" value="PLATFORM">平台</option><option value="SERVER">服务器</option><option value="PROJECT">项目</option></select></label>
        <BulletinScopePicker v-if="scopeKind === 'SERVER' || scopeKind === 'PROJECT'" v-model="scopeId" :kind="scopeKind" required management :disabled="checking || busy || unknown" />
      </template>
      <div class="actions"><button class="button secondary" :disabled="checking || busy || unknown">核验发布范围</button></div>
    </form>
    <p v-if="checking" role="status">正在核验权限…</p>
    <p v-else-if="checkState" role="status">{{ checkState }}</p>
    <form v-if="checked" class="announcement-form" @submit.prevent="createDraft">
      <fieldset :disabled="busy || unknown" class="announcement-form">
        <legend>初始草稿内容与受众</legend>
        <label>标题 <input v-model="content.title" required/></label>
        <LazyContentEditor v-model="content.body" label="正文" />
        <details>
          <summary>高级设置</summary>
          <label>优先级 <select v-model="presentation.priority"><option value="NORMAL">普通</option><option value="IMPORTANT">重要</option><option value="URGENT">紧急</option></select></label>
          <label v-if="presentation.priority !== 'NORMAL'"><input v-model="presentation.requiresAck" type="checkbox"/> 要求当前修订的阅读确认</label>
          <label><input v-model="presentation.visitorAdmission" type="checkbox"/> 允许已有匹配授权的访客阅读</label>
          <label>到期时间（本地时间，留空表示不设到期） <input v-model="expiry" type="datetime-local"/></label>
        </details>
        <p>配置：{{ bulletinScopeLabels[checked.scopeKind] }} · {{ { NORMAL: '普通', IMPORTANT: '重要', URGENT: '紧急' }[presentation.priority] }} · {{ presentation.requiresAck ? '要求阅读确认' : '不要求阅读确认' }} · {{ presentation.visitorAdmission ? '接纳获授权访客' : '不接纳访客' }} · {{ expiry ? `到期 ${expiry.replace('T', ' ')}` : '不限期' }}</p>
        <label><input v-model="confirmed" type="checkbox" required/> 确认按以上配置保存草稿</label>
        <div class="actions"><button class="button primary" :disabled="!confirmed || checking">建立草稿</button></div>
      </fieldset>
    </form>
    <p v-if="inputError" role="alert" class="state-message">{{ inputError }}</p>
    <p v-if="busy" role="status">正在处理操作…</p>
    <p v-else-if="error" role="alert" class="state-message">{{ error }}</p>
    <p v-else-if="receipt" role="status">
      已建立草稿。回执：{{ receipt.operationId }}。
      <NuxtLink
        class="text-link" :to="fixed?.kind === 'PROJECT'
          ? { path: '/announcements', query: { id: receipt.announcementId, view: 'manage' } }
          : { path: route.path, query: { ...route.query, id: receipt.announcementId, view: fixed || managementConsole ? undefined : 'manage' } }"
      >
        打开草稿继续发布
      </NuxtLink>
    </p>
    <button v-if="snapshot" class="button secondary" :disabled="busy" @click="readReceipt">查询此次操作回执</button>
  </WorkspaceCard>
</template>

<style scoped>
.announcement-form {
  display: grid;
  gap: .75rem;
  min-inline-size: 0;
}
.announcement-form label { display: block; }

.announcement-form summary {
  cursor: pointer;
  min-block-size: 44px;
  align-content: center;
}
.announcement-form details label { margin-block-end: .5rem; }

.announcement-form textarea {
  display: block;
  width: 100%;
}

.announcement-form :is(input:not([type="checkbox"]), select, textarea) {
  max-width: 100%;
  min-height: 44px;
}
</style>
