<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchOwnBans, fetchOwnAppeals, submitAppeal, fetchAppeal, withdrawAppeal } from '~/utils/bans'
import type { BanDetail, OwnAppeals, AppealDetail } from '~/utils/bans'
import { normalizeServerText } from '~/utils/servers'

const props = defineProps<{ serverRef: string, focused?: boolean }>()
const emit = defineEmits<{ accessChanged: [] }>()
const session = useSession()
const bans = shallowRef<BanDetail[] | null>(null)
const checked = shallowRef<OwnAppeals | null>(null)
const detailRecord = shallowRef<AppealDetail | null>(null)
// Presentation labels are derived; command checks use the original decoded record.
const detail = computed<AppealDetail | null>({
  get: () => {
    const row = detailRecord.value
    return row
      ? {
          ...row,
          statement: row.expiredTextFields?.includes('statement') ? '文字已按保留规则清理' : row.statement,
          note: row.expiredTextFields?.includes('note') ? '文字已按保留规则清理' : row.note,
        }
      : null
  },
  set: row => {
    detailRecord.value = row
  },
})
const selected = ref('')
const selectedAppeal = ref('')
const statement = ref('')
const confirmed = ref(false)
const withdrawalConfirmed = ref(false)
const busy = ref(false)
const error = ref('')
const message = ref('')
let generation = 0
let live = true
let key: string | null = null
const valid = computed(() => {
  try {
    normalizeServerText(statement.value, 2000, true, true)
    return true
  } catch {
    return false
  }
})
const ready = computed(
  () =>
    checked.value?.ban.state === 'ACTIVE' &&
    !checked.value.cooldownUntil &&
    !checked.value.items.some(row => row.state === 'SUBMITTED'),
)

function invalidate() {
  generation++
  checked.value = null
  detail.value = null
  confirmed.value = false
  withdrawalConfirmed.value = false
  key = null
}

function failure(value: unknown) {
  invalidate()
  const code = value instanceof ApiFailure ? value.code : null
  error.value =
    code === 'BAN_APPEAL_COOLDOWN'
      ? '同一封禁的7天申诉冷却尚未结束，请重新读取截止时间。'
      : ['STATE_CONFLICT', 'VERSION_CONFLICT'].includes(code ?? '')
        ? '封禁或申诉状态已变化，请重新读取本人记录；不会自动重试。'
        : '本人封禁／申诉暂时无法确认，请检查会话与服务后明确重读。'
}

async function run<T>(request: () => Promise<T>, apply: (row: T) => void) {
  if (busy.value) return
  const current = generation
  busy.value = true
  error.value = ''
  message.value = ''
  try {
    const result = await request()
    if (live && current === generation) {
      apply(result)
      return result
    }
  } catch (value) {
    if (live && current === generation) failure(value)
  } finally {
    if (live) busy.value = false
  }
}

async function load() {
  if (busy.value || !props.serverRef.trim()) return
  invalidate()
  bans.value = null
  const result = await run(
    () => fetchOwnBans(props.serverRef.trim()),
    rows => {
      bans.value = rows
    },
  )
  if (!live || !props.focused) return
  const active = result?.filter(row => row.state === 'ACTIVE')
  if (active?.length === 1) {
    selected.value = active[0]!.banId
    inspect()
  }
}

function inspect() {
  if (busy.value || !bans.value?.some(row => row.banId === selected.value)) return
  invalidate()
  void run(
    () => fetchOwnAppeals(props.serverRef.trim(), selected.value),
    row => {
      checked.value = row
    },
  )
}

function inspectAppeal() {
  if (busy.value || !checked.value?.items.some(row => row.appealId === selectedAppeal.value)) return
  detail.value = null
  withdrawalConfirmed.value = false
  void run(
    () => fetchAppeal(props.serverRef.trim(), selectedAppeal.value, true),
    row => {
      detail.value = row
    },
  )
}

function submit() {
  if (busy.value || !checked.value || !ready.value || !valid.value || !confirmed.value) return
  key ??= crypto.randomUUID()
  const current = checked.value
  const currentKey = key
  void run(
    () => submitAppeal(current, statement.value, currentKey),
    row => {
      invalidate()
      bans.value = null
      statement.value = ''
      message.value = `申诉${row.repeated ? '原始提交已确认' : '已提交'}：${row.id}。提交不解除封禁，请重新读取本人记录。`
      emit('accessChanged')
    },
  )
}

function withdraw() {
  if (busy.value || detailRecord.value?.state !== 'SUBMITTED' || !withdrawalConfirmed.value) return
  const current = detailRecord.value
  void run(
    () => withdrawAppeal(current),
    row => {
      invalidate()
      bans.value = null
      message.value =
        row.state === 'MOOT'
          ? '封禁已结束，申诉已无待决事项，不产生撤回冷却。'
          : '申诉已撤回，同一封禁需等待7天才能再次申诉。请重新读取本人记录。'
      emit('accessChanged')
    },
  )
}

watch(
  selected,
  () => {
    invalidate()
    selectedAppeal.value = ''
    message.value = ''
  },
  { flush: 'sync' },
)
watch(
  selectedAppeal,
  () => {
    detail.value = null
    withdrawalConfirmed.value = false
  },
  { flush: 'sync' },
)
watch(
  statement,
  () => {
    confirmed.value = false
    key = null
  },
  { flush: 'sync' },
)
watch(
  () => props.serverRef,
  () => {
    invalidate()
    bans.value = null
    selected.value = ''
    statement.value = ''
    error.value = ''
    message.value = ''
  },
  { flush: 'sync' },
)
watch(
  () => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null),
  () => {
    live = false
    invalidate()
    bans.value = null
    statement.value = ''
  },
  { flush: 'sync' },
)
onMounted(() => { if (props.focused) void load() })
onBeforeUnmount(() => {
  live = false
  invalidate()
  bans.value = null
  statement.value = ''
})
</script>
<template>
  <section class="entry-panel own-bans" aria-labelledby="own-bans-heading" :aria-busy="busy">
    <h3 id="own-bans-heading">本人服务器封禁与申诉</h3>
    <p>只能查看及申诉本人的当前有效封禁。申诉不解除封禁；拒绝或主动撤回产生同一封禁7天申诉冷却。接受申诉只解封，仍须独立有效白名单及其他准入条件。</p>
    <button class="button secondary" :disabled="busy || !serverRef.trim()" @click="load">读取本人服务器封禁</button>
    <p v-if="bans && !bans.length">本人没有此服务器的封禁记录。</p>
    <form v-if="bans?.length" class="entry-form" @submit.prevent="inspect">
      <label for="own-ban-selection">本人封禁记录</label>
      <select id="own-ban-selection" v-model="selected" :disabled="busy">
        <option value="">请选择</option>
        <option v-for="row in bans" :key="row.banId" :value="row.banId">{{ row.state }} · {{ row.banId }}</option>
      </select>
      <button class="button secondary" :disabled="busy || !selected">明确读取本人封禁与申诉状态</button>
    </form>
    <div v-if="checked" class="entry-confirm">
      <BanFacts :ban="checked.ban" />
      <p v-if="checked.cooldownUntil">同一封禁申诉冷却至：{{ checked.cooldownUntil }}</p>
      <p v-if="focused && checked.items.some(row => row.state === 'SUBMITTED')">已有待审申诉，请查看下方记录。</p>
      <form v-if="!focused || ready" class="entry-form" @submit.prevent="submit">
        <label for="appeal-statement">申诉说明（必填，最多2000码点）</label>
        <textarea id="appeal-statement" v-model="statement" :disabled="busy" rows="5" />
        <p>{{ [...statement].length }} / 2000 · 纯文本，无附件，提交后不能编辑。</p>
        <p v-if="statement && !valid" role="alert">请检查申诉说明长度与纯文本格式。</p>
        <label class="checkbox-label">
          <input v-model="confirmed" type="checkbox" :disabled="busy || !ready || !valid" />确认以本人账号对已检查的有效封禁提交这份申诉。</label>
        <button class="button primary" :disabled="busy || !ready || !valid || !confirmed">明确提交本人申诉</button>
      </form>
      <form v-if="checked.items.length" class="entry-form" @submit.prevent="inspectAppeal">
        <label for="own-appeal-selection">本人申诉历史</label>
        <select id="own-appeal-selection" v-model="selectedAppeal" :disabled="busy">
          <option value="">请选择</option>
          <option
            v-for="row in checked.items"
            :key="row.appealId"
            :value="row.appealId"
          >{{ row.state }} · {{ row.appealId }}</option>
        </select>
        <button class="button secondary" :disabled="busy || !selectedAppeal">明确读取本人申诉详情</button>
      </form>
    </div>
    <div v-if="detail" class="entry-confirm">
      <p>申诉 {{ detail.appealId }} · {{ detail.state }} · 已检查版本 {{ detail.revision }}</p>
      <p class="appeal-text">{{ detail.statement }}</p>
      <p v-if="detail.endedAt">结束 {{ detail.endedAt }} · 审核人 {{ detail.reviewerId ?? '本人／SYSTEM' }} · {{ detail.note ?? '无附加意见' }}</p>
      <form v-if="detail.state === 'SUBMITTED'" class="entry-form" @submit.prevent="withdraw">
        <label class="checkbox-label">
          <input v-model="withdrawalConfirmed" type="checkbox" :disabled="busy" />确认撤回本人申诉，并接受同一封禁7天申诉冷却。</label>
        <button class="button secondary" :disabled="busy || !withdrawalConfirmed">明确撤回本人申诉</button>
      </form>
    </div>
    <p v-if="busy" role="status">正在确认本人封禁与申诉状态。</p>
    <p v-if="error" role="alert" class="caption">{{ error }}</p>
    <p v-if="message" role="status" class="caption">{{ message }}</p>
  </section>
  <GameExecutionState
    v-if="checked"
    :key="checked.ban.banId"
    :checked="{ kind: 'BAN_OWN', reference: checked.ban.banId, scope: serverRef }"
  />
</template>
<style scoped>
.own-bans { overflow-wrap: anywhere; }
.appeal-text { white-space: pre-wrap; }
</style>
