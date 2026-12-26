<script setup lang="ts">
import { bulletinScopeLabels } from '~/utils/bulletins'
import { futurePollDate, pollUuid } from '~/utils/polls'
import type { CheckedPoll, Poll, PollDraftOutcome, PollScope } from '~/utils/polls'
import type { DraftFields } from '~/utils/content-draft-store'

import { scopedReferenceAuthoring } from '~/utils/reference-authoring'

const props = defineProps<{ draft?: CheckedPoll, principal?: string | null, readDraft?: () => Promise<CheckedPoll | null>, kind: PollScope, scopeId: string, disabled: boolean }>()
const referenceAuthoring = computed(() => props.draft?.state === 'DRAFT'
  ? scopedReferenceAuthoring({ kind: 'poll', id: props.draft.id, bulletinScope: { scopeKind: props.draft.kind, scopeId: props.draft.scopeId } })
  : undefined)
const emit = defineEmits<{
  save: [body: Record<string, unknown>, version?: CheckedPoll, completion?: PollDraftOutcome],
  dirty: [dirty: boolean],
}>()
const initial = props.draft
const title = ref(initial?.title ?? ''), description = ref(initial?.description ?? '')
const privacy = ref<Poll['privacy']>(initial?.privacy ?? 'PROTECTED')
const selectionMode = ref<Poll['selectionMode']>(initial?.selectionMode ?? 'SINGLE_CHOICE')
const maxSelections = ref(initial?.maxSelections ?? 2), abstention = ref(initial?.abstention ?? false)
const resultVisibility = ref<Poll['resultVisibility']>(initial?.resultVisibility ?? 'AFTER_CLOSE')
const outcomeType = ref<Poll['outcomeType']>(initial?.outcomeType ?? 'SURVEY')
const quorum = ref(String(initial?.quorum ?? '')), numerator = ref(String(initial?.ratioNumerator ?? '')), denominator = ref(String(initial?.ratioDenominator ?? ''))
const visitorAdmission = ref(initial?.visitorAdmission ?? false), visitorVoting = ref(initial?.visitorVoting ?? false)
const notifyEligible = ref(initial?.notifyEligible ?? false)
const checked = shallowRef<CheckedPoll | null>(initial ?? null)
const originalDeadline = computed(() => checked.value?.deadline ?? null)
function localDeadline(value: string | null | undefined) {
  if (!value) return ''
  const date = new Date(value)
  return new Date(date.getTime() - date.getTimezoneOffset() * 60_000).toISOString().slice(0, 16)
}
const deadline = ref(localDeadline(originalDeadline.value)), changeDeadline = ref(!originalDeadline.value)
const options = ref(initial?.outcomeType === 'SURVEY' ? initial.options.map(o => o.label).join('\n') : '')
const confirmed = ref(false), error = ref(''), saving = ref(false)
const draftLabels = {
  title: '标题', description: '说明', privacy: '选票隐私', selectionMode: '选择方式', maxSelections: '最多可选',
  abstention: '允许弃权', resultVisibility: '汇总披露', outcomeType: '投票类型', quorum: '法定人数',
  numerator: '通过比例分子', denominator: '通过比例分母', visitorAdmission: '访客可读',
  visitorVoting: '访客可投票', notifyEligible: '开放通知', deadline: '截止时间', options: '选项',
}
function fields(poll: Poll): DraftFields {
  return { title: poll.title, description: poll.description ?? '', privacy: poll.privacy, selectionMode: poll.selectionMode,
    maxSelections: String(poll.maxSelections), abstention: String(poll.abstention), resultVisibility: poll.resultVisibility,
    outcomeType: poll.outcomeType, quorum: String(poll.quorum ?? ''), numerator: String(poll.ratioNumerator ?? ''), denominator: String(poll.ratioDenominator ?? ''),
    visitorAdmission: String(poll.visitorAdmission), visitorVoting: String(poll.visitorVoting), notifyEligible: String(poll.notifyEligible),
    deadline: localDeadline(poll.deadline), options: poll.outcomeType === 'SURVEY' ? poll.options.map(o => o.label).join('\n') : '' }
}
function draftBase(poll: CheckedPoll) {
  return { version: poll.tag, fields: fields(poll), updatedAt: poll.updatedAt }
}
const localDraft = useContentDraft({
  key: () => props.draft && props.principal ? [props.principal, 'poll', props.draft.id] : null,
  fields: () => ({ title: title.value, description: description.value, privacy: privacy.value, selectionMode: selectionMode.value,
    maxSelections: String(maxSelections.value), abstention: String(abstention.value), resultVisibility: resultVisibility.value,
    outcomeType: outcomeType.value, quorum: quorum.value, numerator: numerator.value, denominator: denominator.value,
    visitorAdmission: String(visitorAdmission.value), visitorVoting: String(visitorVoting.value), notifyEligible: String(notifyEligible.value),
    deadline: deadline.value, options: options.value }),
  apply: (values) => {
    title.value = values.title ?? ''; description.value = values.description ?? ''; privacy.value = values.privacy as Poll['privacy']
    selectionMode.value = values.selectionMode as Poll['selectionMode']; maxSelections.value = Number(values.maxSelections)
    abstention.value = values.abstention === 'true'; resultVisibility.value = values.resultVisibility as Poll['resultVisibility']
    outcomeType.value = values.outcomeType as Poll['outcomeType']; quorum.value = values.quorum ?? ''
    numerator.value = values.numerator ?? ''; denominator.value = values.denominator ?? ''
    visitorAdmission.value = values.visitorAdmission === 'true'; visitorVoting.value = values.visitorVoting === 'true'
    notifyEligible.value = values.notifyEligible === 'true'; deadline.value = values.deadline ?? ''; options.value = values.options ?? ''
    changeDeadline.value = !originalDeadline.value || deadline.value !== localDeadline(originalDeadline.value)
    confirmed.value = false
  },
  async readRemote() {
    checked.value = await props.readDraft?.() ?? null
    return checked.value ? draftBase(checked.value) : null
  },
})
const locked = computed(() => props.disabled || saving.value || !!props.draft && (!localDraft.ready.value || !!localDraft.conflict.value))
watch(locked, disabled => { if (disabled) confirmed.value = false })
watch([title, description, privacy, selectionMode, maxSelections, abstention, resultVisibility, outcomeType,
  quorum, numerator, denominator, visitorAdmission, visitorVoting, notifyEligible, deadline, changeDeadline, options],
() => { confirmed.value = false })
watch([localDraft.unsynced, localDraft.conflict], ([dirty, conflict]) => emit('dirty', dirty || !!conflict))
onMounted(async () => {
  if (!props.draft) return
  try {
    const fresh = await props.readDraft?.()
    if (!fresh) { error.value = '草稿目前不可编辑。'; return }
    checked.value = fresh
    await localDraft.open(draftBase(fresh))
  } catch { error.value = '无法核验草稿的当前编辑权限。' }
})
function decimal(input: string) {
  const value = input.trim()
  if (!value) return null
  if (!/^[1-9]\d{0,18}$/.test(value) || BigInt(value) > 9223372036854775807n) throw new Error('法定人数与比例必须是正整数。')
  return value
}
async function save() {
  if (!confirmed.value || locked.value) return
  error.value = ''
  try {
    const scopeId = props.kind === 'PLATFORM' ? null : props.scopeId
    if (scopeId !== null && !pollUuid.test(scopeId)) throw new Error('请先选择有效的服务器或项目。')
    if (!title.value.trim() || /[\p{Cc}]/u.test(title.value) || /(?![\t\n\r])\p{Cc}/u.test(description.value)) throw new Error('请填写单行标题，并去除内容中的控制字符。')
    const decision = outcomeType.value === 'DECISION'
    const labels = decision ? ['APPROVE', 'REJECT'] : options.value.split('\n').map(s => s.trim()).filter(Boolean)
    if (!labels.length || new Set(labels).size !== labels.length || labels.some(s => /[\p{Cc}]/u.test(s))) throw new Error('选项需为不重复的单行文字。')
    const mode = decision ? 'SINGLE_CHOICE' : selectionMode.value
    const max = mode === 'SINGLE_CHOICE' ? 1 : maxSelections.value
    if (!Number.isInteger(max) || max < 1 || max > labels.length) throw new Error('选择上限应介于 1 与选项总数之间。')
    const q = decision ? decimal(quorum.value) : null, n = decision ? decimal(numerator.value) : null, d = decision ? decimal(denominator.value) : null
    if ((n === null) !== (d === null) || n && d && (BigInt(n) * 2n <= BigInt(d) || BigInt(n) > BigInt(d))) throw new Error('通过比例必须同时填写分子与分母，且大于 50%、不超过 100%。')
    const body = { scopeKind: props.kind, scopeId, title: title.value.trim(), description: description.value, privacy: privacy.value,
      selectionMode: mode, maxSelections: String(max), abstention: abstention.value, resultVisibility: resultVisibility.value,
      outcomeType: outcomeType.value, quorum: q, ratioNumerator: n, ratioDenominator: d, visitorAdmission: visitorAdmission.value,
      visitorVoting: visitorAdmission.value && visitorVoting.value, deadline: changeDeadline.value ? futurePollDate(deadline.value) : originalDeadline.value,
      options: labels, notifyEligible: notifyEligible.value, confirmed: true }
    if (!props.draft) { emit('save', body); return }
    saving.value = true
    if (!await localDraft.prepareCommit()) { saving.value = false; return }
    const expected = localDraft.base.value
    const remote = await localDraft.refreshRemote()
    if (!remote || remote.version !== expected?.version || localDraft.conflict.value || !checked.value) {
      saving.value = false
      localDraft.finishSubmission()
      return
    }
    const edited = { title: body.title, description: body.description, privacy: body.privacy, selectionMode: mode, maxSelections: String(max), abstention: String(body.abstention),
      resultVisibility: body.resultVisibility, outcomeType: body.outcomeType, quorum: q ?? '', numerator: n ?? '', denominator: d ?? '',
      visitorAdmission: String(body.visitorAdmission), visitorVoting: String(body.visitorVoting), notifyEligible: String(body.notifyEligible),
      options: decision ? '' : labels.join('\n'), deadline: localDeadline(body.deadline) }
    emit('save', body, checked.value, async (receipt) => {
      if (receipt) await localDraft.markSynced(edited, `saved:${receipt.operationId}`)
      else await localDraft.refreshRemote()
      localDraft.finishSubmission()
      saving.value = false
    })
  }
  catch (e) { saving.value = false; localDraft.finishSubmission(); error.value = e instanceof Error ? e.message : '无法验证投票草稿。' }
}
</script>

<template>
  <form class="poll-draft" @submit.prevent="save">
    <ContentDraftStatus v-if="localDraft.ready.value" :unsynced="localDraft.unsynced.value" :writing="localDraft.writing.value" :error="localDraft.error.value" :conflict="localDraft.conflict.value" :labels="draftLabels" :disabled="disabled || saving" @discard="localDraft.discard" @review="localDraft.refreshRemote" @resolve="localDraft.resolve" />
    <p v-else-if="draft && !error && !localDraft.error.value" role="status">正在核对编辑权限并读取草稿…</p>
    <p v-else-if="localDraft.error.value" role="alert">{{ localDraft.error.value }}</p>
    <fieldset :disabled="locked">
      <legend>内容与选项</legend>
      <label>标题 <input v-model="title" required/></label>
      <LazyContentEditor v-model="description" label="说明" :readonly="locked" :reference-authoring="referenceAuthoring" />
      <label>投票类型 <select v-model="outcomeType"><option value="SURVEY">调查</option><option value="DECISION">决策</option></select></label>
      <template v-if="outcomeType === 'SURVEY'">
        <label>选项（每行一项） <textarea v-model="options" rows="4" required /></label>
        <label>选择方式 <select v-model="selectionMode"><option value="SINGLE_CHOICE">单选</option><option value="MULTIPLE_CHOICE">多选</option></select></label>
        <label v-if="selectionMode === 'MULTIPLE_CHOICE'">最多可选 <input v-model.number="maxSelections" type="number" min="1" step="1" required/></label>
      </template>
      <p v-else>决策固定为单选：赞成或反对。</p>
    </fieldset>
    <details>
      <summary>高级设置</summary>
      <fieldset :disabled="locked">
        <legend>资格、披露与期限</legend>
        <template v-if="outcomeType === 'DECISION'">
          <label>法定人数（留空不设） <input v-model="quorum" inputmode="numeric" maxlength="19" pattern="[1-9][0-9]*"/></label>
          <p>比例留空时使用严格简单多数，平票不通过。</p>
          <label>通过比例分子 <input v-model="numerator" inputmode="numeric" maxlength="19" pattern="[1-9][0-9]*"/></label>
          <label>通过比例分母 <input v-model="denominator" inputmode="numeric" maxlength="19" pattern="[1-9][0-9]*"/></label>
        </template>
        <label><input v-model="abstention" type="checkbox"/> 允许弃权</label>
        <label>选票隐私 <select v-model="privacy"><option value="PROTECTED">受保护</option><option value="NAMED">署名</option></select></label>
        <p>{{ privacy === 'NAMED' ? '署名模式遵守独立披露规则；此页面只展示汇总。' : '普通结果仅披露汇总；受保护不等于匿名。' }}</p>
        <label>汇总何时公开 <select v-model="resultVisibility"><option value="AFTER_CLOSE">关闭后</option><option value="AFTER_VOTE">投票后</option><option value="LIVE">开放时实时显示</option></select></label>
        <label><input v-model="visitorAdmission" type="checkbox"/> 受众含有读取授权的访客</label>
        <label><input v-model="visitorVoting" type="checkbox" :disabled="!visitorAdmission"/> 允许具有该投票专属授权的访客投票</label>
        <label><input v-model="notifyEligible" type="checkbox"/> 开放时通知符合资格的人员（决策默认通知）</label>
        <label v-if="originalDeadline"><input v-model="changeDeadline" type="checkbox" @change="!changeDeadline && (deadline = localDeadline(originalDeadline))"/> 替换原截止时间 {{ originalDeadline }}</label>
        <label v-if="changeDeadline">截止时间（本地时间，留空为不限期） <input v-model="deadline" type="datetime-local"/></label>
      </fieldset>
    </details>
    <p>配置：{{ bulletinScopeLabels[kind] }} · {{ outcomeType === 'DECISION' ? `决策（法定人数 ${quorum || '不限'}；通过比例 ${numerator || denominator ? `${numerator || '—'}/${denominator || '—'}` : '简单多数'}）` : selectionMode === 'SINGLE_CHOICE' ? '单选调查' : `多选调查（最多 ${maxSelections} 项）` }} · {{ privacy === 'PROTECTED' ? '受保护' : '署名' }} · {{ { AFTER_CLOSE: '关闭后', AFTER_VOTE: '投票后', LIVE: '实时' }[resultVisibility] }}披露汇总 · {{ visitorAdmission ? visitorVoting ? '接纳获授权访客读与投' : '仅接纳获授权访客阅读' : '不接纳访客' }} · {{ changeDeadline ? deadline ? `结束于 ${deadline.replace('T', ' ')}` : '不限期' : `保留截止时间 ${originalDeadline}` }}。</p>
    <label><input v-model="confirmed" type="checkbox" :disabled="locked"/> 确认按以上配置保存草稿，不会自动开放。</label>
    <p v-if="error" role="alert">{{ error }}</p>
    <button class="button primary" :disabled="locked || !confirmed">{{ draft ? '保存草稿' : '创建草稿' }}</button>
  </form>
</template>

<style scoped>
.poll-draft, fieldset {
  display: grid;
  gap: .75rem;
  min-width: 0;
}
label { display: block; }

textarea, input:not([type="checkbox"]), select {
  display: block;
  width: 100%;
  min-height: 2.75rem;
  font: inherit;
}
button { justify-self: start; }

summary {
  min-block-size: 44px;
  cursor: pointer;
  align-content: center;
}
</style>
