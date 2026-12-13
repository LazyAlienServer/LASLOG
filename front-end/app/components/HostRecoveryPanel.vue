<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import {
  activateHostClaim,
  applyRecovery,
  bindHostClaim,
  fetchHostClaim,
  fetchRecoveryAdministrators,
  fetchRecoveryAudit,
  fetchRecoveryOperation,
  prepareRecovery,
} from '~/utils/recovery'
import type {
  HostClaim,
  RecoveryAction,
  RecoveryAdministrator,
  RecoveryAudit,
  RecoveryOperation,
} from '~/utils/recovery'

const emit = defineEmits<{ changed: [] }>()
const token = ref('')
const claimReference = ref('')
const claim = shallowRef<HostClaim | null>(null)
const operation = shallowRef<RecoveryOperation | null>(null)
const administrators = shallowRef<RecoveryAdministrator[]>([])
const audit = shallowRef<RecoveryAudit[]>([])
const confirmed = ref(false)
const busy = ref(false)
const error = ref('')
const action = ref<RecoveryAction>('ESTABLISH_SELF')
const target = ref('')
const reason = ref('')
const now = ref(Date.now())
const session = useSession()
let live = true
let timer: ReturnType<typeof setInterval> | undefined
const deadlinePassed = computed(
  () =>
    !!claim.value &&
    now.value >= Date.parse(claim.value.state === 'ACTIVATED' ? claim.value.recoveryExpiresAt! : claim.value.expiresAt),
)
const active = computed(
  () => claim.value?.mode === 'RECOVERY' && claim.value.state === 'ACTIVATED' && !deadlinePassed.value,
)
const inaccessible = computed(() => administrators.value.filter(row => row.active && !row.usable))
const phases: Record<HostClaim['state'], string> = {
  ISSUED: '等待绑定',
  BOUND: '等待主机确认',
  HOST_CONFIRMED: '主机已确认，等待你激活',
  ACTIVATED: '受限恢复已激活',
  CLOSED: '已关闭',
  EXPIRED: '已过期',
}

function clearAuthority() {
  claim.value = null
  operation.value = null
  administrators.value = []
  audit.value = []
  confirmed.value = false
}

async function run(work: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await work()
  } catch (failure) {
    if (!live) return
    clearAuthority()
    const code = failure instanceof ApiFailure ? failure.code : null
    error.value =
      code === 'RECENT_AUTHENTICATION_REQUIRED'
        ? '请先完成本浏览器的 SSO 密码重新认证，然后明确重试此操作。'
        : code === 'STATE_CONFLICT'
          ? '凭据、主机确认或恢复状态已变化。请重新检查引用；不会自动重试。'
          : '暂时无法确认主机恢复状态。请检查当前会话及服务后重新查询。'
  } finally {
    busy.value = false
    confirmed.value = false
  }
}

function accept(value: HostClaim) {
  if (!live) return
  claim.value = value
  claimReference.value = value.claimId
  now.value = Date.now()
}

async function loadRecovery() {
  if (!active.value || !claim.value) return
  const id = claim.value.claimId
  const [rows, pending, events] = await Promise.all([
    fetchRecoveryAdministrators(id),
    fetchRecoveryOperation(id),
    fetchRecoveryAudit(id),
  ])
  if (!live || claim.value?.claimId !== id) return
  administrators.value = rows
  operation.value = pending
  audit.value = events
}

async function bind() {
  if (!confirmed.value || !token.value.trim()) return
  await run(async () => {
    const value = await bindHostClaim(token.value.trim())
    if (!live) return
    token.value = ''
    accept(value)
    await loadRecovery()
  })
}

async function refresh() {
  await run(async () => {
    const id = claimReference.value.trim()
    clearAuthority()
    accept(await fetchHostClaim(id))
    await loadRecovery()
  })
}

async function activate() {
  if (!confirmed.value || claim.value?.state !== 'HOST_CONFIRMED' || deadlinePassed.value) return
  await run(async () => {
    accept(await activateHostClaim(claim.value!.claimId))
    if (!live) return
    emit('changed')
    await loadRecovery()
  })
}

async function prepare() {
  if (!confirmed.value || !active.value || !reason.value.trim() || operation.value) return
  await run(async () => {
    const result = await prepareRecovery(
      claim.value!.claimId,
      action.value,
      action.value === 'SUSPEND_ADMIN' ? target.value : null,
      reason.value.trim(),
    )
    if (live) operation.value = result
  })
}

async function apply() {
  if (!confirmed.value || !active.value || operation.value?.state !== 'HOST_CONFIRMED') return
  await run(async () => {
    accept(await applyRecovery(operation.value!.id))
    if (!live) return
    operation.value = null
    emit('changed')
    await loadRecovery()
  })
}

watch([token, action, target, reason], () => {
  confirmed.value = false
})
watch(claimReference, id => {
  if (claim.value && claim.value.claimId !== id.trim()) clearAuthority()
})
watch(
  () => session.state.value.status,
  status => {
    if (status !== 'authenticated') {
      live = false
      token.value = ''
      clearAuthority()
    }
  },
)
onMounted(() => {
  timer = setInterval(() => {
    now.value = Date.now()
  }, 1000)
})
onBeforeUnmount(() => {
  live = false
  clearInterval(timer)
  token.value = ''
  clearAuthority()
})
</script>

<template>
  <section class="entry-panel" aria-labelledby="host-recovery-heading" :aria-busy="busy">
    <h3 id="host-recovery-heading">主机确认与受限恢复</h3>
    <p>首位管理员或无可用管理员时，由已识别的主机操作员签发十分钟凭据。先完成本浏览器的密码重新认证，再绑定当前 SSO 账号。</p>
    <form v-if="!claim" class="entry-form" @submit.prevent="bind">
      <label for="host-token">主机领取凭据</label>
      <input id="host-token" v-model="token" type="text" autocomplete="off" spellcheck="false" :disabled="busy" />
      <label class="checkbox-label">
        <input v-model="confirmed" type="checkbox" :disabled="busy" />确认绑定当前 SSO 主体 {{ session.state.value.status === 'authenticated' ? session.state.value.user.sub : '' }}；此步不授予权限。</label>
      <button class="button secondary" :disabled="busy || !confirmed || !token.trim()">绑定主机凭据</button>
    </form>
    <form class="entry-form" @submit.prevent="refresh">
      <label for="host-reference">领取引用（不含秘密）</label>
      <input
        id="host-reference"
        v-model="claimReference"
        type="text"
        autocomplete="off"
        spellcheck="false"
        :disabled="busy"
      />
      <button class="button secondary" :disabled="busy || !claimReference.trim()">检查主机确认状态</button>
    </form>
    <div v-if="claim" class="entry-confirm">
      <p>模式：{{ claim.mode === 'BOOTSTRAP' ? '首位管理员初始化' : '受限恢复' }} · {{ deadlinePassed && claim.state !== 'CLOSED' ? '已过期' : phases[claim.state] }}</p>
      <p>领取有效至：{{ claim.expiresAt }}</p>
      <p v-if="claim.state === 'BOUND'">把领取引用交给主机操作员核对已验证的 issuer / subject。操作员写入双审计后，你再检查并明确激活。</p>
      <template v-if="claim.state === 'HOST_CONFIRMED' && !deadlinePassed">
        <label class="checkbox-label">
          <input v-model="confirmed" type="checkbox" :disabled="busy" />确认激活此账号的{{ claim.mode === 'BOOTSTRAP' ? '首位正式管理员' : '一小时受限恢复' }}权限。</label>
        <button class="button primary" :disabled="busy || !confirmed" @click="activate">明确激活主机确认</button>
      </template>
      <p v-if="claim.state === 'CLOSED'">此领取已关闭。正式权限请重新检查入站状态；关闭本身不证明授予成功。</p>
    </div>
    <div v-if="active" class="entry-confirm">
      <p>恢复截至：{{ claim?.recoveryExpiresAt }}。只能检查管理员、暂停不可用管理员、建立当前账号为唯一一位正式管理员或关闭恢复。</p>
      <ul>
        <li
          v-for="admin in administrators"
          :key="admin.id"
        >{{ admin.subject }} · {{ admin.usable ? '可用' : '不可用' }} · {{ admin.active ? '分配有效' : '分配已暂停' }}</li>
      </ul>
      <form v-if="!operation" class="entry-form" @submit.prevent="prepare">
        <label for="recovery-action">恢复动作</label>
        <select id="recovery-action" v-model="action" :disabled="busy">
          <option value="ESTABLISH_SELF">建立当前账号为正式管理员并立即结束恢复</option>
          <option value="SUSPEND_ADMIN">暂停不可用管理员分配</option>
          <option value="CLOSE_RECOVERY">关闭恢复，不授予正式权限</option>
        </select>
        <template v-if="action === 'SUSPEND_ADMIN'">
          <label for="recovery-target">不可用管理员</label>
          <select id="recovery-target" v-model="target" :disabled="busy">
            <option value="">请选择</option>
            <option v-for="admin in inaccessible" :key="admin.id" :value="admin.id">{{ admin.subject }}</option>
          </select>
        </template>
        <label for="recovery-reason">操作原因</label>
        <input id="recovery-reason" v-model="reason" maxlength="512" :disabled="busy" />
        <label class="checkbox-label">
          <input v-model="confirmed" type="checkbox" :disabled="busy" />确认准备此动作并交由主机操作员核对；准备本身不改变正式权限。</label>
        <button
          class="button secondary"
          :disabled="busy || !confirmed || !reason.trim() || (action === 'SUSPEND_ADMIN' && !target)"
        >准备恢复操作</button>
      </form>
      <template v-else>
        <p>操作引用：{{ operation.id }} · {{ operation.action }} · {{ operation.state }}</p>
        <p>原因：{{ operation.reason }} · 目标：{{ operation.target ?? '当前主体 / 无目标' }}</p>
        <p>主机操作员需确认该操作引用、动作和目标，然后重新检查状态。</p>
        <template v-if="operation.state === 'HOST_CONFIRMED'">
          <label class="checkbox-label">
            <input v-model="confirmed" type="checkbox" :disabled="busy" />确认执行已由主机核对的恢复动作。</label>
          <button class="button primary" :disabled="busy || !confirmed" @click="apply">执行已确认恢复操作</button>
        </template>
      </template>
      <details>
        <summary>本次恢复审计（最多 100 条）</summary>
        <ul>
          <li v-for="event in audit" :key="event.id">{{ event.time }} · {{ event.phase }} · {{ event.reason }}</li>
        </ul>
      </details>
    </div>
    <p v-if="busy" role="status">正在检查或提交，请等待。</p>
    <p v-if="error" role="alert" class="caption">{{ error }}</p>
  </section>
</template>
