<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { acceptServerRules, fetchAvailableServers, inspectServerRules } from '~/utils/server-rules'
import type { AvailableServers, CheckedServerRules } from '~/utils/server-rules'

const session = useSession()
const props = withDefaults(defineProps<{
  initialServer?: string, initialStatus?: string | null, section?: 'rules' | 'access' | null
}>(), { initialServer: '', initialStatus: null, section: null })
const emit = defineEmits<{
  applicationSubmitted: [kind: 'INITIAL' | 'RENEWAL', repeated: boolean], accessChanged: []
}>()
const available = shallowRef<AvailableServers | null>(null)
const checked = shallowRef<CheckedServerRules | null>(null)
const selected = ref('')
const confirmed = ref(false)
const busy = ref(false)
const error = ref('')
const message = ref('')
let live = true

const panels = { rules: '服务器规则', application: '申请与续期', grants: '白名单权益', appeals: '封禁与申诉' }
type Panel = keyof typeof panels
function firstPanel(): Panel {
  switch (props.initialStatus) {
    case 'BANNED': return 'appeals'
    case 'ACTIVE': return 'grants'
    case 'EXPIRING': case 'OPEN': case 'PENDING': case 'RENEWING': case 'COOLDOWN': return 'application'
    default: return props.section === 'access' ? 'application' : 'rules'
  }
}
const panel = ref<Panel>(props.section === 'rules' ? 'rules' : firstPanel())
const visiblePanels = computed(() => {
  if (props.section !== 'access') return panels
  const { application, grants, appeals } = panels
  return { application, grants, appeals }
})
const focused = computed(() => !!props.initialServer)
const showRules = computed(() => !focused.value || panel.value === 'rules' ||
  (panel.value === 'application' && !checked.value?.acceptance.acceptedAt))

function selectPanel(value: Panel) {
  if (value === panel.value || busy.value) return
  confirmed.value = false
  message.value = ''
  panel.value = value
}

function invalidate() {
  checked.value = null
  confirmed.value = false
  message.value = ''
}

function failure(value: unknown) {
  if (!live) return
  invalidate()
  available.value = null
  const code = value instanceof ApiFailure ? value.code : null
  error.value =
    code === 'VERSION_CONFLICT' || code === 'STATE_CONFLICT'
      ? '服务器或规则版本已变化。本次接受尚未确认，请重新读取列表与当前规则，再明确确认；不会自动重试。'
      : '当前规则或本人状态暂时无法确认。请检查会话、成员资格与服务，再明确重新读取。'
}

async function loadList() {
  if (busy.value) return
  invalidate()
  available.value = null
  busy.value = true
  error.value = ''
  try {
    const result = await fetchAvailableServers()
    if (!live) return
    available.value = result
    if (!result.items.some(row => row.serverId === selected.value)) selected.value = ''
  } catch (value) {
    failure(value)
  } finally {
    busy.value = false
  }
}

async function inspect() {
  if (busy.value || !live || !available.value?.items.some(row => row.serverId === selected.value)) return
  invalidate()
  busy.value = true
  error.value = ''
  const id = selected.value
  try {
    const result = await inspectServerRules(id)
    if (live && id === selected.value) checked.value = result
  } catch (value) {
    failure(value)
  } finally {
    busy.value = false
  }
}

async function accept() {
  if (busy.value || !checked.value || !confirmed.value || !checked.value.acceptance.rulesId) return
  busy.value = true
  error.value = ''
  message.value = ''
  const current = checked.value
  try {
    const result = await acceptServerRules(current)
    if (!live) return
    checked.value = { preview: current.preview, acceptance: result }
    message.value = '本人的规则接受记录已确认。申请、白名单和游戏访问仍须各自检查。'
  } catch (value) {
    failure(value)
  } finally {
    busy.value = false
    confirmed.value = false
  }
}

watch(
  selected,
  () => {
    invalidate()
    error.value = ''
  },
  { flush: 'sync' },
)
watch(
  () => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null),
  () => {
    live = false
    invalidate()
    available.value = null
    selected.value = ''
  },
)
async function inspectInitial() {
  if (!props.initialServer) return
  await loadList()
  if (!live || !available.value?.items.some(row => row.serverId === props.initialServer)) return
  selected.value = props.initialServer
  await inspect()
}

onMounted(inspectInitial)
onBeforeUnmount(() => {
  live = false
  invalidate()
  available.value = null
  selected.value = ''
})
</script>

<template>
  <section class="entry-panel rules-panel" :class="{ focused }" :aria-label="focused ? checked?.preview.name ?? '服务器资格' : undefined" :aria-labelledby="focused ? undefined : 'participant-rules-heading'" :aria-busy="busy">
    <template v-if="focused">
      <div v-if="checked && section !== 'rules'" class="access-panels" role="group" aria-label="查看我的服务器资格">
        <button v-for="(label, name) in visiblePanels" :key="name" type="button" :aria-pressed="panel === name" :disabled="busy" @click="selectPanel(name)">{{ label }}</button>
      </div>
      <template v-else-if="!checked && !busy">
        <p v-if="!error">当前服务器不在可预览范围内。你仍可以在服务器规则页查看本人历史。</p>
        <button type="button" class="button secondary" @click="inspectInitial">读取可预览服务器</button>
        <NuxtLink class="text-link" to="/server-rules">查看本人历史</NuxtLink>
      </template>
    </template>
    <template v-else>
      <h3 id="participant-rules-heading">服务器预览与本人规则接受</h3>
      <p>成员可预览活动服务器；访客需要独立有效的服务器资格。规则是服务器文案，接受记录只确认你阅读并同意的版本。</p>
      <p class="caption">新版用于以后申请或续期；文案更新本身不影响既有白名单。规则接受和下方申请分别确认，均不授予白名单或自动执行游戏内规则。</p>
      <button class="button secondary" :disabled="busy" @click="loadList">读取可预览服务器</button>
      <p v-if="available && !available.qualificationOwnerAvailable" class="caption">当前成员预览已接入；访客资格仍待完整领域接入，不能通过规则接受获得。</p>
      <p v-if="available && available.items.length === 0">当前没有可预览的服务器，请检查成员资格或独立服务器资格。</p>
      <form v-if="available?.items.length" class="entry-form" @submit.prevent="inspect">
        <label for="participant-server">预览服务器</label>
        <select id="participant-server" v-model="selected" :disabled="busy">
          <option value="">请选择</option>
          <option v-for="row in available.items" :key="row.serverId" :value="row.serverId">{{ row.name }}</option>
        </select>
        <button class="button secondary" :disabled="busy || !selected">明确读取当前规则</button>
      </form>
    </template>
    <div v-if="checked && showRules" class="entry-confirm">
      <p v-if="!focused">服务器：{{ checked.preview.name }} · {{ checked.preview.serverId }}</p>
      <h3 v-else-if="!section && !initialStatus">{{ checked.preview.name }}</h3>
      <p v-if="!section && (!focused || checked.preview.summary)" class="rules-text">简介：{{ checked.preview.summary ?? '未设置' }}</p>
      <p v-if="!section && focused">{{ checked.preview.intake === 'OPEN' ? '开放申请' : '暂不接受新申请' }}</p>
      <p v-else-if="!focused">申请入口：{{ checked.preview.intake }}（{{ checked.preview.intake === 'OPEN' ? '开放' : '暂停' }}） · 已检查服务器版本 {{ checked.preview.revision }}</p>
      <ul v-if="!section && checked.preview.links.length" class="rules-links">
        <li v-for="(link, index) in checked.preview.links" :key="index">
          <a :href="link.url" rel="noopener noreferrer" target="_blank">{{ link.label }}（外部 HTTPS 链接）</a>
        </li>
      </ul>
      <p>
        <strong>当前规则版本 {{ checked.preview.rulesVersion }}</strong>
      </p>
      <p class="rules-text">{{ checked.preview.rules ?? '管理员尚未发布规则，当前不能接受。' }}</p>
      <p v-if="checked.acceptance.acceptedAt" role="status">本人已接受当前版本 · 原始接受时间 {{ checked.acceptance.acceptedAt }}</p>
      <p v-else>本人尚未接受这个版本。</p>
      <form
        v-if="checked.acceptance.rulesId && !checked.acceptance.acceptedAt"
        class="entry-form"
        @submit.prevent="accept"
      >
        <label class="checkbox-label">
          <input v-model="confirmed" type="checkbox" :disabled="busy" />我已阅读并接受本页所示服务器的当前规则版本 {{ checked.preview.rulesVersion }}。</label>
        <button class="button primary" :disabled="busy || !confirmed">明确接受当前规则</button>
      </form>
    </div>
    <p v-if="busy" role="status">正在读取规则或确认本人接受记录，请等待。</p>
    <p v-if="error" role="alert" class="caption">{{ error }}</p>
    <p v-if="message" role="status" class="caption">{{ message }}</p>
    <WhitelistApplicationPanel v-if="!focused" :checked-rules="checked" :server-ref="selected" />
    <template v-else-if="checked">
      <WhitelistApplicationPanel
        v-if="panel === 'application'"
        :checked-rules="checked"
        :server-ref="selected"
        focused
        @reload-rules="inspectInitial"
        @submitted="(kind, repeated) => emit('applicationSubmitted', kind, repeated)"
        @access-changed="emit('accessChanged')"
      />
      <OwnEntitlementPanel v-else-if="panel === 'grants'" :server-ref="selected" focused @ended="emit('accessChanged')" />
      <OwnBanPanel v-else-if="panel === 'appeals'" :server-ref="selected" focused @access-changed="emit('accessChanged')" />
    </template>
  </section>
</template>

<style scoped>
.rules-panel { overflow-wrap: anywhere; }

.rules-panel.focused {
  margin: 0;
  padding: 0;
  border-top: 0;
}

.focused :deep(.entry-panel p), .focused :deep(.entry-form), .focused :deep(.checkbox-label) { font-size: 0.875rem; }

.focused :deep(.entry-confirm) {
  grid-template-columns: minmax(0, 1fr);
  gap: 0.75rem;
  padding: 1rem;
}

.focused :deep(.entry-form) { margin-block: 0.875rem; }

.access-panels {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
}

.access-panels button {
  color: var(--color-primary-hover);
  border: 1px solid var(--color-border);
  background: var(--color-surface);
  border-radius: 0.5rem;
  min-height: 44px;
  padding: 0.5rem 0.75rem;
  font-size: 0.875rem;
}

.access-panels button[aria-pressed="true"] {
  color: var(--color-on-action);
  background: var(--color-action);
}
.rules-text { white-space: pre-wrap; }

.rules-links {
  display: grid;
  gap: 12px;
  padding-left: 20px;
}

.rules-links a {
  display: inline-block;
  min-height: 44px;
  text-decoration: underline;
}
</style>
