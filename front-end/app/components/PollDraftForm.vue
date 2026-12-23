<script setup lang="ts">
import { futurePollDate, pollUuid } from '~/utils/polls'
import type { Poll, PollScope } from '~/utils/polls'
const props = defineProps<{ draft?: Poll, kind: PollScope, scopeId: string, disabled: boolean }>()
const emit = defineEmits<{ save: [body: Record<string, unknown>] }>()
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
const originalDeadline = initial?.deadline ?? null
const deadline = ref(''), changeDeadline = ref(!originalDeadline)
const options = ref(initial?.outcomeType === 'SURVEY' ? initial.options.map(o => o.label).join('\n') : '')
const confirmed = ref(false), error = ref('')
watch(() => props.disabled, disabled => { if (disabled) confirmed.value = false })
function decimal(input: string) {
  const value = input.trim()
  if (!value) return null
  if (!/^[1-9]\d{0,18}$/.test(value) || BigInt(value) > 9223372036854775807n) throw new Error('法定人数与比例必须是正整数。')
  return value
}
function save() {
  if (!confirmed.value || props.disabled) return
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
    emit('save', { scopeKind: props.kind, scopeId, title: title.value.trim(), description: description.value, privacy: privacy.value,
      selectionMode: mode, maxSelections: String(max), abstention: abstention.value, resultVisibility: resultVisibility.value,
      outcomeType: outcomeType.value, quorum: q, ratioNumerator: n, ratioDenominator: d, visitorAdmission: visitorAdmission.value,
      visitorVoting: visitorAdmission.value && visitorVoting.value, deadline: changeDeadline.value ? futurePollDate(deadline.value) : originalDeadline,
      options: labels, notifyEligible: notifyEligible.value, confirmed: true })
  }
  catch (e) { error.value = e instanceof Error ? e.message : '无法验证投票草稿。' }
}
</script>

<template>
  <form class="poll-draft" @submit.prevent="save">
    <fieldset :disabled="disabled">
      <legend>内容与选项</legend>
      <label>标题 <input v-model="title" required/></label>
      <ContentEditor v-model="description" label="说明" />
      <label>投票类型 <select v-model="outcomeType"><option value="SURVEY">调查</option><option value="DECISION">决策</option></select></label>
      <template v-if="outcomeType === 'SURVEY'">
        <label>选项（每行一项） <textarea v-model="options" rows="4" required /></label>
        <label>选择方式 <select v-model="selectionMode"><option value="SINGLE_CHOICE">单选</option><option value="MULTIPLE_CHOICE">多选</option></select></label>
        <label v-if="selectionMode === 'MULTIPLE_CHOICE'">最多可选 <input v-model.number="maxSelections" type="number" min="1" step="1" required/></label>
      </template>
      <template v-else>
        <p>决策固定为单选：赞成或反对。</p>
        <label>法定人数（留空不设） <input v-model="quorum" inputmode="numeric" maxlength="19" pattern="[1-9][0-9]*"/></label>
        <p>比例留空时使用严格简单多数，平票不通过。</p>
        <label>通过比例分子 <input v-model="numerator" inputmode="numeric" maxlength="19" pattern="[1-9][0-9]*"/></label>
        <label>通过比例分母 <input v-model="denominator" inputmode="numeric" maxlength="19" pattern="[1-9][0-9]*"/></label>
      </template>
      <label><input v-model="abstention" type="checkbox"/> 允许弃权</label>
    </fieldset>
    <fieldset :disabled="disabled">
      <legend>披露、访客与期限</legend>
      <label>选票隐私 <select v-model="privacy"><option value="PROTECTED">受保护</option><option value="NAMED">署名</option></select></label>
      <p>{{ privacy === 'NAMED' ? '最终署名选票仅在有效关闭后向获准受众披露。' : '普通结果仅披露汇总；受保护不等于匿名。' }}</p>
      <label>汇总何时公开 <select v-model="resultVisibility"><option value="AFTER_CLOSE">关闭后</option><option value="AFTER_VOTE">投票后</option><option value="LIVE">开放时实时显示</option></select></label>
      <label><input v-model="visitorAdmission" type="checkbox"/> 受众含有读取授权的访客</label>
      <label><input v-model="visitorVoting" type="checkbox" :disabled="!visitorAdmission"/> 允许具有该投票专属授权的访客投票</label>
      <label><input v-model="notifyEligible" type="checkbox"/> 开放时通知符合资格的人员（决策默认通知）</label>
      <label v-if="originalDeadline"><input v-model="changeDeadline" type="checkbox"/> 替换原截止时间 {{ originalDeadline }}</label>
      <label v-if="changeDeadline">截止时间（本地时间，留空为不限期） <input v-model="deadline" type="datetime-local"/></label>
    </fieldset>
    <label><input v-model="confirmed" type="checkbox" :disabled="disabled"/> 确认保存此作用域的草稿，不会自动开放。</label>
    <p v-if="error" role="alert">{{ error }}</p>
    <button class="button primary" :disabled="disabled || !confirmed">{{ draft ? '保存草稿' : '创建草稿' }}</button>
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
</style>
