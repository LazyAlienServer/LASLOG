<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { bulletinScopeLabels } from '~/utils/bulletins'
import type { EntryState } from '~/utils/entry'
import { futurePollDate, inspectPoll, ownBallot, pollAuthority, pollError, pollFiles, pollPath, pollResults, readPollBody, readPollPublicationMentions } from '~/utils/polls'
import type { CheckedPoll, PollAuthority, PollBallot, PollDraftOutcome, PollFile, PollOwnBallot, PollResult, PollWrite } from '~/utils/polls'
import { inspectPollEligibility } from '~/utils/polls-eligibility'
import type { PollEligibility } from '~/utils/polls-eligibility'

const props = defineProps<{ poll: CheckedPoll, entry: EntryState, blocked: boolean, pendingEligible: boolean }>()
const emit = defineEmits<{ mutate: [command: PollWrite, completion?: PollDraftOutcome], refresh: [] }>()
const authority = shallowRef<PollAuthority | null>(null), authorityError = ref(''), authorityBusy = ref(true)
const referenceBody = shallowRef<Awaited<ReturnType<typeof readPollBody>>>()
const referenceError = ref(false)
watch([() => props.poll, () => props.entry.principalId], async ([poll, principal], _previous, onCleanup) => {
  referenceBody.value = undefined
  referenceError.value = false
  if (!poll.referenceContent || !principal) return
  const request = new AbortController()
  onCleanup(() => request.abort())
  try {
    const body = await readPollBody(poll, request.signal)
    if (!request.signal.aborted) referenceBody.value = body
  } catch {
    if (!request.signal.aborted) referenceError.value = true
  }
}, { immediate: true, flush: 'sync' })
const eligible = shallowRef<PollEligibility | null>(null)
const own = shallowRef<PollOwnBallot | null>(null), ownError = ref(''), ownBusy = ref(true)
const result = shallowRef<PollResult | null>(null), resultError = ref(''), resultBusy = ref(false)
const percentFormat = new Intl.NumberFormat('zh-CN', { style: 'percent', maximumFractionDigits: 1 })
function share(total: number, participation: number) { return participation === 0 ? 0 : total / participation }
const files = ref<PollFile[]>([]), filesBusy = ref(true), filesError = ref('')
const ballotConfirmed = ref(false), lifecycleConfirmed = ref(false), picked = ref<string[]>([]), ballotMode = ref<'choices' | 'abstain' | 'withdraw'>('choices')
const editing = ref(false), feedback = ref(''), ending = ref(''), reason = ref(''), deadline = ref('')
const notifyMentions = ref<string[]>([])
const mentionCandidates = (signal: AbortSignal) => readPollPublicationMentions(props.poll, signal)
watch([ending, () => props.poll.version, () => props.entry.principalId], () => { notifyMentions.value = [] }, { flush: 'sync' })
const editingDirty = ref(false)
const intervention = ref(false), context = ref(''), interventionReason = ref('')
const fileInput = ref<File | null>(null)
const expired = ref(false)
let deadlineTimer: ReturnType<typeof setTimeout> | undefined
const base = computed(() => pollPath(props.poll.id))
const isOpen = computed(() => props.poll.state === 'OPEN' && !expired.value)
const canVote = computed(() => isOpen.value && (eligible.value?.decision === 'candidate' || (props.pendingEligible && eligible.value?.decision !== 'denied')) && !ownBusy.value && !ownError.value)
const isDraft = computed(() => props.poll.state === 'DRAFT')
const manages = computed(() => !!authority.value && (intervention.value ? authority.value.canIntervene : authority.value.canManage))
const managementPath = computed(() => intervention.value ? `/api/v1/platform/polls/${props.poll.id}/interventions` : base.value)
const lifecycle = computed(() => {
  if (props.poll.archived) return []
  if (isDraft.value) return ['OPEN'] as const
  if (isOpen.value) return props.poll.deadline ? ['CLOSE', 'EXTEND', 'CANCEL'] as const : ['CLOSE', 'CANCEL'] as const
  if (props.poll.state === 'CLOSED') return ['CANCEL', 'ARCHIVE'] as const
  if (props.poll.state === 'CANCELLED') return ['ARCHIVE'] as const
  return []
})
const lifecycleLabels = { OPEN: '开放并冻结契约', CLOSE: '提前关闭', EXTEND: '延长截止时间', CANCEL: '取消并使结果失效', ARCHIVE: '归档' }
const states = { DRAFT: '草稿', OPEN: '开放', CLOSED: '已关闭', CANCELLED: '已取消' }
const resultLabels = { LIVE: '开放时实时显示', AFTER_VOTE: '投票后', AFTER_CLOSE: '关闭后' }
const visitorRule = computed(() => props.poll.visitorVoting ? '有专属授权的访客可投票' : props.poll.visitorAdmission ? '访客可按授权读取，不可投票' : '不接纳访客')
const decisionRule = computed(() => props.poll.ratioNumerator === null ? '严格简单多数' : `${props.poll.ratioNumerator}/${props.poll.ratioDenominator}`)
const conclusions = { PASSED: '通过', FAILED: '未通过', NO_QUORUM: '未达法定人数' }
const extensions: Record<string, string> = { jpg: 'image/jpeg', jpeg: 'image/jpeg', png: 'image/png', webp: 'image/webp', gif: 'image/gif', pdf: 'application/pdf', txt: 'text/plain', md: 'text/markdown' }
const requiresReason = computed(() => ['CLOSE', 'EXTEND', 'CANCEL'].includes(ending.value))
const optionsValid = computed(() => ballotMode.value === 'withdraw' ? !!own.value : ballotMode.value === 'abstain' ? props.poll.abstention : picked.value.length > 0 && picked.value.length <= props.poll.maxSelections)
function optionLabel(id: string) {
  const label = props.poll.options.find(o => o.id === id)?.label
  return props.poll.outcomeType === 'DECISION' && label === 'APPROVE' ? '赞成' : props.poll.outcomeType === 'DECISION' && label === 'REJECT' ? '反对' : label ?? '未知选项'
}
function voteLabel(ballot: PollBallot) { return ballot.abstention ? '弃权' : ballot.optionIds.map(optionLabel).join('、') }
function assertChoices(ballot: PollBallot) {
  if (ballot.abstention ? !props.poll.abstention || ballot.optionIds.length !== 0 : !ballot.optionIds.length || ballot.optionIds.length > props.poll.maxSelections || new Set(ballot.optionIds).size !== ballot.optionIds.length || ballot.optionIds.some(id => !props.poll.options.some(o => o.id === id))) throw new Error('Invalid ballot choices')
}
function expiryCheck() {
  if (props.poll.state !== 'OPEN' || !props.poll.deadline) return
  const remaining = Date.parse(props.poll.deadline) - Date.now()
  if (remaining <= 0) { expired.value = true; emit('refresh'); return }
  deadlineTimer = setTimeout(expiryCheck, Math.min(remaining, 2_147_483_647))
}
let resultRequest: AbortController | undefined
async function loadResults() {
  resultRequest?.abort()
  result.value = null; resultError.value = ''; resultBusy.value = false
  const poll = props.poll
  if (poll.state === 'DRAFT' || poll.state === 'CANCELLED') return
  const request = resultRequest = new AbortController()
  resultBusy.value = true
  try {
    const data = await pollResults(poll, request.signal)
    if (!request.signal.aborted) result.value = data
  }
  catch (e) {
    if (!request.signal.aborted) {
      resultError.value = e instanceof ApiFailure && e.status === 403 && e.code === 'ACCESS_DENIED'
        ? '服务未披露汇总结果。无法从隐藏状态判断参与人数或选项票数。' : pollError(e)
    }
  }
  finally {
    if (resultRequest === request) { resultRequest = undefined; resultBusy.value = false }
  }
}
watch([() => props.poll, () => props.entry.principalId], loadResults, { immediate: true, flush: 'sync' })
function choose(id: string, event: Event) {
  const selected = (event.target as HTMLInputElement).checked
  picked.value = props.poll.selectionMode === 'SINGLE_CHOICE' ? [id] : selected ? [...picked.value, id] : picked.value.filter(value => value !== id)
  ballotConfirmed.value = false
}
watch(ballotMode, () => { ballotConfirmed.value = false })
watch([ending, reason, deadline, intervention, context, interventionReason], () => { lifecycleConfirmed.value = false })
watch([intervention, editingDirty, manages], () => { notifyMentions.value = [] }, { flush: 'sync' })
watch(() => props.blocked, blocked => { if (blocked) { ballotConfirmed.value = false; lifecycleConfirmed.value = false } })
function submitBallot() {
  if (!canVote.value || !ballotConfirmed.value || props.blocked || !optionsValid.value) return
  if (props.poll.deadline && Date.parse(props.poll.deadline) <= Date.now()) { emit('refresh'); return }
  const withdraw = ballotMode.value === 'withdraw'
  emit('mutate', { path: `${base.value}/ballots`, method: 'POST', action: withdraw ? 'POLL_BALLOT_WITHDRAWN' : 'POLL_BALLOT_SUBMITTED', pollId: props.poll.id,
    payload: { body: { optionIds: ballotMode.value === 'choices' ? [...picked.value] : [], abstention: ballotMode.value === 'abstain', withdraw, confirmed: true } } })
}
function mutationFields() {
  if (!intervention.value) return {}
  const explanation = interventionReason.value.trim()
  if (!context.value || !explanation || [...explanation].length > 512 || /[\p{Cc}]/u.test(explanation)) throw new Error('平台干预需要选择背景并填写简明理由。')
  return { context: context.value, interventionReason: explanation }
}
async function readEditableDraft() {
  const [poll, access] = await Promise.all([inspectPoll(props.poll.id), pollAuthority(props.poll.id)])
  authority.value = access
  return manages.value && poll.state === 'DRAFT' && !poll.archived ? poll : null
}
function manageMutation(method: PollWrite['method'], path: string, action: PollWrite['action'], body: Record<string, unknown>, checked = props.poll, completion?: PollDraftOutcome) {
  if (!manages.value || props.blocked) { if (completion) void completion(null); return }
  feedback.value = ''
  try {
    const extra = mutationFields()
    const details = extra.context ? { context: extra.context, [path === 'commands' ? 'interventionReason' : 'reason']: extra.interventionReason } : {}
    emit('mutate', { path: `${managementPath.value}/${path}`, method, action, tag: checked.tag, pollId: checked.id,
      payload: { body: { ...body, ...details, version: checked.version, confirmed: true } } }, completion)
  }
  catch (e) {
    feedback.value = e instanceof Error ? e.message : '请检查管理操作输入。'
    if (completion) void completion(null)
  }
}
function submitLifecycle() {
  if (!lifecycleConfirmed.value) return
  const action = lifecycle.value.find(a => a === ending.value)
  if (!action || action === 'OPEN' && editingDirty.value) return
  try {
    const target = action === 'EXTEND' ? futurePollDate(deadline.value) : null
    if (action === 'EXTEND' && (!target || !props.poll.deadline || Date.parse(target) <= Date.parse(props.poll.deadline))) throw new Error('新截止时间必须晚于当前截止时间。')
    const explanation = requiresReason.value ? reason.value.trim() : null
    if (requiresReason.value && (!explanation || /[\p{Cc}]/u.test(explanation))) throw new Error('请填写单行理由。')
    const notify = action === 'OPEN' && !intervention.value && notifyMentions.value.length ? { notifyMentions: [...notifyMentions.value] } : {}
    manageMutation('POST', 'commands', `POLL_${action}`, { action, deadline: target, reason: explanation, ...notify })
  }
  catch (e) { feedback.value = e instanceof Error ? e.message : '请检查管理操作输入。' }
}
function confirmDraftDelete() {
  if (isDraft.value && window.confirm('确定永久删除此未开放草稿？')) manageMutation('DELETE', 'draft', 'POLL_DRAFT_DELETED', {})
}
function confirmFileDelete(file: PollFile) {
  if (isDraft.value && window.confirm(`确定移除附件 ${file.name}？`)) manageMutation('DELETE', `files/${file.id}`, 'POLL_FILE_DELETED', {})
}
function upload() {
  if (!manages.value || !isDraft.value || props.blocked || !fileInput.value) return
  feedback.value = ''
  try {
    const file = fileInput.value, mediaType = extensions[file.name.split('.').pop()?.toLowerCase() ?? '']
    if (!mediaType || !/\.[a-z]+$/i.test(file.name) || [...file.name].length > 255 || /[<>:"/\\|?*\p{Cc}\u2028\u2029]/u.test(file.name)) throw new Error('请选择受支持的附件格式，并检查文件名。')
    if (filesBusy.value || filesError.value || file.size < 1 || file.size > 20_000_000 || files.value.length >= 10 || files.value.reduce((total, f) => total + f.size, file.size) > 50_000_000) throw new Error('请先确认附件清单。单个文件上限 20 MB，最多 10 个、总计 50 MB。')
    const extra = mutationFields()
    const q = new URLSearchParams({ fileName: file.name, mediaType, size: String(file.size), confirmed: 'true' })
    if (extra.context && extra.interventionReason) { q.set('context', extra.context); q.set('reason', extra.interventionReason) }
    if (window.confirm(`确定上传 ${file.name}？`)) emit('mutate', { path: `${managementPath.value}/files?${q}`, method: 'POST', action: 'POLL_FILE_UPLOADED', pollId: props.poll.id, payload: { octetStream: file } })
  }
  catch (e) { feedback.value = e instanceof Error ? e.message : '请检查附件。' }
}
async function loadFiles() {
  filesBusy.value = true; filesError.value = ''; files.value = []
  try { files.value = await pollFiles(props.poll.id) }
  catch (e) { filesError.value = pollError(e) }
  finally { filesBusy.value = false }
}
onMounted(() => {
  expiryCheck()
  void pollAuthority(props.poll.id).then(data => { authority.value = data }).catch(e => { authorityError.value = pollError(e) }).finally(() => { authorityBusy.value = false })
  void inspectPollEligibility(props.poll, props.entry).then(data => { eligible.value = data }).catch(() => { eligible.value = { decision: 'unknown', message: '暂无法核验此作用域的资格；不以读取权限或管理权代替投票资格。' } })
  if (isDraft.value || props.poll.state === 'CANCELLED') ownBusy.value = false
  else {
    void ownBallot(props.poll.id).then(data => { assertChoices(data); own.value = data; picked.value = [...data.optionIds]; ballotMode.value = data.abstention ? 'abstain' : 'choices' })
      .catch(e => { if (!(e instanceof ApiFailure && e.status === 404)) ownError.value = pollError(e) }).finally(() => { ownBusy.value = false })
  }
  void loadFiles()
})
onBeforeUnmount(() => { clearTimeout(deadlineTimer); resultRequest?.abort() })
</script>

<template>
  <div class="poll-detail">
    <WorkspaceCard :title="poll.title" icon="cube">
      <p>{{ states[poll.state] }}{{ poll.archived ? ' · 已归档' : '' }} · {{ poll.kind === 'PLATFORM' ? '平台' : poll.kind === 'SERVER' ? '服务器' : '项目' }} <span v-if="poll.scopeId">{{ poll.scopeId }}</span></p>
      <p v-if="referenceError" role="alert">当前无法读取投票说明。</p>
      <p v-else-if="poll.referenceContent && !referenceBody" role="status">正在读取投票说明…</p>
      <ContentMarkdown v-else-if="referenceBody?.markdown || poll.description" :source="referenceBody?.markdown ?? poll.description" :resources="referenceBody?.resources" />
      <LazyResourceBacklinks v-if="!isDraft" :id="poll.id" kind="poll" :revision="poll.version" />
      <p>{{ poll.outcomeType === 'DECISION' ? '决策' : '调查' }} · {{ poll.privacy === 'NAMED' ? '署名选票' : '受保护选票（非匿名）' }} · 最多选择 {{ poll.maxSelections }} 项 · {{ poll.abstention ? '允许弃权' : '不允许弃权' }}</p>
      <p>汇总披露：{{ resultLabels[poll.resultVisibility] }} · {{ visitorRule }}</p>
      <p v-if="poll.deadline">截止：<time :datetime="poll.deadline">{{ poll.deadline }}</time></p>
      <p v-if="poll.cancellationReason">取消原因：{{ poll.cancellationReason }} · 操作者：{{ poll.cancelledBy ?? '不可读取' }} · {{ poll.cancelledAt }}</p>
      <ol><li v-for="o in poll.options" :key="o.id">{{ optionLabel(o.id) }}</li></ol>
      <button class="button secondary" @click="emit('refresh')">重新读取状态与权限</button>
    </WorkspaceCard>
    <WorkspaceCard title="资格与我的选票" icon="ticket">
      <p v-if="!eligible" role="status">正在核验当前资格…</p>
      <p v-else>{{ eligible.message }}</p>
      <p v-if="pendingEligible && isOpen && eligible?.decision !== 'denied'">服务最近一次待决策读取中确认了资格；提交会再次复核。</p>
      <p v-if="ownBusy" role="status">正在读取本人选票…</p>
      <p v-else-if="ownError" role="alert">{{ ownError }}</p>
      <p v-else-if="own">当前选票：{{ voteLabel(own) }}（{{ own.acceptedAt }}）</p>
      <p v-else-if="poll.state === 'CANCELLED'">取消投票不提供有效个人选票。</p>
      <p v-else-if="!isDraft">当前没有可读取的本人选票。</p>
      <form v-if="canVote" class="poll-form" @submit.prevent="submitBallot">
        <fieldset :disabled="blocked">
          <legend>{{ own ? '明确替换或撤回当前选票' : '提交本人选票' }}</legend>
          <label>操作 <select v-model="ballotMode"><option value="choices">选择选项</option><option v-if="poll.abstention" value="abstain">弃权</option><option v-if="own" value="withdraw">撤回当前选票</option></select></label>
          <label v-for="o in ballotMode === 'choices' ? poll.options : []" :key="o.id"><input name="poll-option" :type="poll.selectionMode === 'SINGLE_CHOICE' ? 'radio' : 'checkbox'" :checked="picked.includes(o.id)" @change="choose(o.id, $event)"/> {{ optionLabel(o.id) }}</label>
          <p v-if="ballotMode === 'choices' && picked.length > poll.maxSelections" role="alert">选择超过此投票的上限。</p>
          <label><input v-model="ballotConfirmed" type="checkbox"/> {{ ballotMode === 'withdraw' ? '确认撤回，当前选票不再计入结果。' : own ? '确认完整替换原选票。' : '确认提交本次选票。' }}</label>
          <button class="button primary" :disabled="!optionsValid || !ballotConfirmed">{{ ballotMode === 'withdraw' ? '撤回选票' : ballotMode === 'abstain' ? '提交弃权' : own ? '替换选票' : '提交选票' }}</button>
        </fieldset>
      </form>
    </WorkspaceCard>
    <WorkspaceCard v-if="!isDraft" title="结果披露" icon="cube">
      <p v-if="poll.state === 'CANCELLED'">此投票已取消，不产生有效结果。</p>
      <template v-else>
        <p v-if="resultBusy" role="status">正在读取服务披露的汇总…</p>
        <p v-if="resultError" role="status">{{ resultError }}</p>
        <template v-if="result">
          <p>有效参与：{{ result.participation }} 人<span v-if="poll.abstention">（含弃权）</span></p>
          <p v-if="poll.selectionMode === 'MULTIPLE_CHOICE'">每项比例以有效参与人数为分母；多选合计可超过 100%。</p>
          <ul class="result-options" aria-label="选项与参与比例">
            <li v-for="count in result.options" :key="count.id">
              <div class="result-label"><strong>{{ optionLabel(count.id) }}</strong><span>{{ count.total }} 人 · {{ percentFormat.format(share(count.total, result.participation)) }}</span></div>
              <div class="result-track" aria-hidden="true"><span :style="{ inlineSize: `${share(count.total, result.participation) * 100}%` }" /></div>
            </li>
          </ul>
          <p v-if="poll.outcomeType === 'DECISION'">
            法定人数：{{ poll.quorum === null ? '不限' : `${result.participation} / ${poll.quorum} · ${result.participation >= poll.quorum ? '已达到' : '未达到'}` }} · 通过比例：{{ decisionRule }}
          </p>
          <p v-if="result.conclusion"><strong>决策结论：{{ conclusions[result.conclusion] }}</strong>，不会自动执行业务操作。</p>
        </template>
        <button class="button secondary" :disabled="resultBusy" @click="loadResults">重读汇总</button>
      </template>
    </WorkspaceCard>
    <WorkspaceCard title="附件" icon="cube">
      <p v-if="filesBusy" role="status">正在读取附件…</p>
      <div v-else-if="filesError"><p role="alert">{{ filesError }}</p><button class="button secondary" @click="loadFiles">重读附件</button></div>
      <p v-else-if="!files.length">没有附件。</p>
      <ul v-else><li v-for="file in files" :key="file.id"><a :href="`${base}/files/${file.id}/content`">下载 {{ file.name }}</a> · {{ file.size }} 字节</li></ul>
    </WorkspaceCard>
    <WorkspaceCard title="管理此投票" icon="shield">
      <p v-if="authorityBusy" role="status">正在确认当前权威作用域的管理权限…</p>
      <p v-if="authorityError" role="alert">{{ authorityError }}</p>
      <p v-if="authority && !authority.canManage && !authority.canIntervene">当前没有管理或项目干预权限。</p>
      <template v-if="authority?.canIntervene">
        <label><input v-model="intervention" type="checkbox" :disabled="blocked"/> 使用平台项目干预（单独审计并通知负责人）</label>
        <div v-if="intervention" class="poll-form">
          <label>干预背景 <select v-model="context" :disabled="blocked"><option value="">请选择</option><option value="VIOLATION">违规</option><option value="SECURITY_EVENT">安全事件</option><option value="OWNER_UNAVAILABLE">负责人不可用</option><option value="DISPUTE">争议</option><option value="OWNER_REQUEST">负责人请求</option></select></label>
          <label>干预理由 <input v-model="interventionReason" maxlength="512" :disabled="blocked"/></label>
        </div>
      </template>
      <template v-if="manages">
        <p v-if="feedback" role="alert">{{ feedback }}</p>
        <form v-if="lifecycle.length" class="poll-form" @submit.prevent="submitLifecycle">
          <fieldset :disabled="blocked">
            <legend>生命周期</legend>
            <label>管理动作 <select v-model="ending" required><option value="">请选择</option><option v-for="action in lifecycle" :key="action" :value="action">{{ lifecycleLabels[action] }}</option></select></label>
            <label v-if="requiresReason">操作理由 <input v-model="reason" required/></label>
            <label v-if="ending === 'EXTEND'">新截止时间（本地时间） <input v-model="deadline" type="datetime-local" required/></label>
            <div v-if="ending === 'OPEN'" role="group" aria-label="开放前核对">
              <p>将开放「{{ poll.title }}」 · {{ bulletinScopeLabels[poll.kind] }} <template v-if="poll.scopeId">· {{ poll.scopeId }}</template> · {{ poll.options.length }} 个选项 · 最多可选 {{ poll.maxSelections }} 项。</p>
              <p>{{ poll.privacy === 'NAMED' ? '署名选票' : '受保护选票' }} · {{ poll.abstention ? '允许弃权' : '不允许弃权' }} · {{ resultLabels[poll.resultVisibility] }}披露汇总 · {{ visitorRule }}。</p>
              <p v-if="poll.outcomeType === 'DECISION'">法定人数：{{ poll.quorum ?? '不限' }} · 通过比例：{{ decisionRule }}。</p>
              <p>{{ poll.deadline ? `截止 ${poll.deadline}` : '不限期' }} · {{ poll.notifyEligible ? '通知符合资格的人员' : '不发送开放通知' }}。开放后将冻结投票契约。</p>
            </div>
            <LazyPublicationMentions v-if="ending === 'OPEN' && !editingDirty && !intervention" :key="poll.version" v-model="notifyMentions" :candidates="mentionCandidates" :disabled="blocked" />
            <label><input v-model="lifecycleConfirmed" type="checkbox" :disabled="!ending"/> {{ ending === 'OPEN' ? '确认按以上配置开放投票。' : '确认执行所选生命周期操作。' }}</label>
            <button class="button primary" :disabled="!ending || !lifecycleConfirmed || ending === 'OPEN' && editingDirty">执行管理动作</button>
          </fieldset>
        </form>
        <template v-if="isDraft">
          <div class="poll-actions">
            <button class="button secondary" :disabled="blocked" @click="editing = !editing">{{ editing ? '收起草稿编辑' : '编辑草稿' }}</button>
            <button class="button secondary" :disabled="blocked" @click="confirmDraftDelete">删除草稿</button>
          </div>
          <PollDraftForm v-if="editing" :draft="poll" :principal="entry.principalId" :read-draft="readEditableDraft" :kind="poll.kind" :scope-id="poll.scopeId ?? ''" :disabled="blocked" @dirty="editingDirty = $event" @save="(body, checked, completion) => manageMutation('PUT', 'draft', 'POLL_DRAFT_SAVED', body, checked, completion)" />
          <form class="poll-form" @submit.prevent="upload">
            <fieldset :disabled="blocked || filesBusy || !!filesError">
              <legend>编辑草稿附件</legend>
              <p>JPEG、PNG、WebP、GIF、PDF、TXT、Markdown；最多 10 个，单个 20 MB，共 50 MB。</p>
              <label>新附件 <input type="file" accept=".jpg,.jpeg,.png,.webp,.gif,.pdf,.txt,.md" @change="fileInput = ($event.target as HTMLInputElement).files?.[0] ?? null"/></label>
              <button class="button secondary" :disabled="!fileInput">上传附件</button>
              <ul v-if="files.length"><li v-for="file in files" :key="file.id"><button type="button" class="button secondary" @click="confirmFileDelete(file)">移除 {{ file.name }}</button></li></ul>
            </fieldset>
          </form>
        </template>
      </template>
    </WorkspaceCard>
  </div>
</template>

<style scoped>
.result-options {
  list-style: none;
  display: grid;
  gap: .75rem;
  padding: 0;
}

.result-label {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: .25rem .75rem;
  font-variant-numeric: tabular-nums;
  overflow-wrap: anywhere;
}

.result-track {
  block-size: .625rem;
  margin-block-start: .25rem;
  border-radius: .375rem;
  background: color-mix(in srgb, currentcolor 15%, transparent);
  overflow: hidden;
}

.result-track span {
  display: block;
  block-size: 100%;
  border-radius: inherit;
  background: currentcolor;
}

.poll-detail, .poll-form, fieldset {
  display: grid;
  gap: .75rem;
  min-width: 0;
}
.poll-detail { overflow-wrap: anywhere; }
.poll-description { white-space: pre-wrap; }

.poll-actions {
  display: flex;
  flex-wrap: wrap;
  gap: .5rem;
}
label { display: block; }

input:not([type="checkbox"], [type="radio"]), select {
  display: block;
  width: 100%;
  min-height: 2.75rem;
  font: inherit;
}
fieldset button { justify-self: start; }
</style>
