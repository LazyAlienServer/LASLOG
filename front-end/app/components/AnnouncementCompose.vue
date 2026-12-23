<script setup lang="ts">
import { announcementContent, announcementExpiry, announcementFailure, announcementScope, checkAnnouncementScope, createAnnouncement } from '~/utils/announcements'
import type { Content, Presentation, Scope, ScopeKind } from '~/utils/announcements'
import { useAnnouncementOperations } from '~/utils/announcements-operations'

const props = defineProps<{ selected: string | null }>()
const emit = defineEmits<{ created: [] }>()
const scopeKind = ref<ScopeKind>('PLATFORM')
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

async function verify() {
  checked.value = null; checkState.value = ''; confirmed.value = false
  let scope: Scope
  try { scope = announcementScope(scopeKind.value, scopeId.value.trim()) }
  catch { checkState.value = '请输入有效的作用域标识。'; return }
  checking.value = true
  try {
    const reference = props.selected
    const result = await checkAnnouncementScope(scope, reference)
    if (reference !== props.selected) return
    if (result === 'allowed') { checked.value = scope; checkState.value = '已确认当前作用域管理权限。' }
    else if (result === 'candidate') { checked.value = scope; checkState.value = '已核验当前项目管理员身份。是否获委派管理公告，将由服务端在建立草稿时检查。' }
    else checkState.value = result === 'denied' ? '当前没有此作用域的普通公告管理权限。' : '暂不能确认此作用域的管理权限。'
  }
  catch (cause) { checkState.value = announcementFailure(cause) }
  finally { checking.value = false }
}
watch([scopeKind, scopeId, () => props.selected], () => { checked.value = null; checkState.value = ''; confirmed.value = false }, { flush: 'sync' })
watch(() => presentation.priority, (value) => { if (value === 'NORMAL') presentation.requiresAck = false })
async function createDraft() {
  const scope = checked.value
  if (!scope || !confirmed.value || busy.value || unknown.value || checking.value) return
  inputError.value = ''
  let submittedContent: Content, expiresAt: string | null
  try { submittedContent = announcementContent(content); expiresAt = announcementExpiry(expiry.value) }
  catch { inputError.value = '请填写单行标题，避免控制字符，并选用将来的到期时间。'; return }
  const submittedPresentation = { ...presentation, expiresAt }
  const reference = props.selected
  const result = await submit({ action: 'ANNOUNCEMENT_CREATED', announcementId: null }, async () => {
    const result = await checkAnnouncementScope(scope, reference)
    if (result !== 'allowed' && result !== 'candidate') throw new Error('Scope no longer confirmed')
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
  <WorkspaceCard title="新建公告草稿" icon="settings" subtitle="先核验精确作用域的当前权限。草稿保存与正式发布是独立操作。">
    <form class="announcement-form" @submit.prevent="verify">
      <label>作用域 <select v-model="scopeKind" :disabled="checking || busy"><option value="PLATFORM">平台</option><option value="SERVER">服务器</option><option value="PROJECT">项目</option></select></label>
      <label v-if="scopeKind !== 'PLATFORM'">作用域标识 <input v-model.trim="scopeId" required maxlength="36" :disabled="checking || busy" autocomplete="off" spellcheck="false"/></label>
      <div class="actions"><button class="button secondary" :disabled="checking || busy">核验作用域权限</button></div>
    </form>
    <p v-if="checking" role="status">正在核验权限…</p>
    <p v-else-if="checkState" role="status">{{ checkState }}</p>
    <form v-if="checked" class="announcement-form" @submit.prevent="createDraft">
      <fieldset :disabled="busy || unknown" class="announcement-form">
        <legend>初始草稿内容与受众</legend>
        <label>标题 <input v-model="content.title" required/></label>
        <ContentEditor v-model="content.body" label="正文" />
        <label>优先级 <select v-model="presentation.priority"><option value="NORMAL">普通</option><option value="IMPORTANT">重要</option><option value="URGENT">紧急</option></select></label>
        <label v-if="presentation.priority !== 'NORMAL'"><input v-model="presentation.requiresAck" type="checkbox"/> 要求当前修订的阅读确认</label>
        <label><input v-model="presentation.visitorAdmission" type="checkbox"/> 允许已有匹配授权的访客阅读</label>
        <label>到期时间（本地时间，留空表示不设到期） <input v-model="expiry" type="datetime-local"/></label>
        <label><input v-model="confirmed" type="checkbox" required/> 我确认在此作用域内建立草稿，不会立即发布</label>
        <div class="actions"><button class="button primary" :disabled="!confirmed || checking">建立草稿</button></div>
      </fieldset>
    </form>
    <p v-if="inputError" role="alert" class="state-message">{{ inputError }}</p>
    <p v-if="busy" role="status">正在处理操作…</p>
    <p v-else-if="error" role="alert" class="state-message">{{ error }}</p>
    <p v-else-if="receipt" role="status">已建立草稿。回执：{{ receipt.operationId }}。<NuxtLink class="text-link" :to="{ path: '/announcements', query: { id: receipt.announcementId } }">打开草稿继续发布</NuxtLink></p>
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

.announcement-form textarea {
  display: block;
  width: 100%;
}

.announcement-form :is(input:not([type="checkbox"]), select, textarea) {
  max-width: 100%;
  min-height: 44px;
}
</style>
