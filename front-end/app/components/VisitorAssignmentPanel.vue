<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import {
  changeVisitorExpiry,
  createVisitorAssignment,
  fetchOwnVisitorAssignments,
  fetchVisitorCatalog,
  fetchVisitorTarget,
  revokeVisitorAssignment,
  visitorLabel,
} from '~/utils/visitor-assignments'
import type { VisitorAssignment, VisitorCapability, VisitorTarget } from '~/utils/visitor-assignments'
import type { ExecutionReference } from '~/utils/game-execution'
import type { AdminAssignment } from '~/utils/admin-history'

const props = defineProps<{ administrator: boolean; historySelection?: AdminAssignment | null }>()
const emit = defineEmits<{ changed: [] }>()
const own = shallowRef<VisitorAssignment[] | null>(null)
const catalog = shallowRef<VisitorCapability[] | null>(null)
const target = shallowRef<VisitorTarget | null>(null)
const targetId = ref('')
const capability = ref('')
const scopeId = ref('')
const mode = ref<'CREATE' | 'EXPIRY' | 'REVOKE'>('CREATE')
const assignmentId = ref('')
const expiresAt = ref('')
const reason = ref('')
const confirmed = ref(false)
const busy = ref(false)
const error = ref('')
const message = ref('')
const execution = shallowRef<ExecutionReference | null>(null)
const session = useSession()
let live = true
const available = computed(() => catalog.value?.find(c => c.key === capability.value)?.ownerAvailable === true)
const selected = computed(() => target.value?.assignments.find(row => row.id === assignmentId.value))
const impact = useOperationImpact(() => {
  const row = selected.value
  if (!props.administrator || mode.value !== 'REVOKE' || !target.value || targetId.value.trim() !== target.value.principalId
    || row?.state !== 'ACTIVE' || !row.ownerAvailable) return null
  return {
    action: 'VISITOR_REVOKE', scopeId: row.scopeId, targetId: row.id,
    versions: [target.value.revision, row.revision], intent: reason.value,
  }
}, () => { confirmed.value = false })

async function run(work: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  message.value = ''
  confirmed.value = false
  try {
    await work()
  } catch (failure) {
    if (!live) return
    own.value = null
    target.value = null
    catalog.value = null
    const code = failure instanceof ApiFailure ? failure.code : null
    error.value =
      code === 'RECENT_AUTHENTICATION_REQUIRED'
        ? '请完成当前浏览器的密码重新认证，再检查目标并明确提交。'
        : code === 'VERSION_CONFLICT' || code === 'STATE_CONFLICT'
          ? '目标、平台版本、有效期或授权状态已变化，请重新检查，不会自动重试。'
          : '访客授权暂时无法确认。请检查当前权限、所属领域与服务后重新查询。'
  } finally {
    busy.value = false
    confirmed.value = false
  }
}

async function refreshOwn() {
  await run(async () => {
    own.value = null
    const rows = await fetchOwnVisitorAssignments()
    if (live) own.value = rows
  })
}

async function inspect() {
  await run(async () => {
    const id = targetId.value.trim()
    target.value = null
    catalog.value = null
    const [caps, checked] = await Promise.all([fetchVisitorCatalog(), fetchVisitorTarget(id)])
    if (!live || !props.administrator || targetId.value.trim() !== id || checked.principalId !== id) return
    catalog.value = caps
    target.value = checked
  })
}

async function submit() {
  if (busy.value || !confirmed.value || !target.value || !props.administrator || !reason.value.trim()) return
  if (
    mode.value === 'CREATE'
      ? !available.value || !scopeId.value.trim()
      : !selected.value || !selected.value.ownerAvailable || selected.value.state !== 'ACTIVE'
  )
    return
  if (mode.value === 'REVOKE' && (!await impact.verify() || !confirmed.value)) return
  const checked = target.value
  if (!checked) return
  await run(async () => {
    if (mode.value === 'CREATE')
      await createVisitorAssignment(
        checked,
        capability.value,
        scopeId.value.trim(),
        expiresAt.value,
        reason.value.trim(),
      )
    else if (mode.value === 'EXPIRY') {
      const result = await changeVisitorExpiry(checked, assignmentId.value, expiresAt.value, reason.value.trim())
      if (live) execution.value = { kind: 'VISITOR', reference: result.id, initialState: result.executionState }
    } else {
      const result = await revokeVisitorAssignment(checked, assignmentId.value, reason.value.trim())
      if (live) execution.value = { kind: 'VISITOR', reference: result.id, initialState: result.executionState }
    }
    if (!live) return
    target.value = null
    own.value = null
    reason.value = ''
    message.value = '访客授权变更已提交。请重新检查记录；资源访问仍需当前所属资源检查。'
    emit('changed')
  })
}

watch(() => props.historySelection, (row) => {
  if (!row || !props.administrator) return
  target.value = null
  confirmed.value = false
  targetId.value = row.principalId
  assignmentId.value = row.assignmentId
  mode.value = 'REVOKE'
}, { immediate: true })

watch(targetId, () => {
  target.value = null
  execution.value = null
  confirmed.value = false
})
watch(
  [mode, capability, scopeId, assignmentId, expiresAt, reason],
  () => {
    confirmed.value = false
  },
  { flush: 'sync' },
)
watch(
  () => props.administrator,
  value => {
    if (!value) {
      target.value = null
      catalog.value = null
      execution.value = null
      confirmed.value = false
    }
  },
)
watch(
  () => session.state.value.status,
  value => {
    if (value !== 'authenticated') {
      live = false
      own.value = null
      catalog.value = null
      target.value = null
    }
  },
)
onBeforeUnmount(() => {
  live = false
})
</script>

<template>
  <section class="entry-panel" aria-labelledby="visitor-assignment-heading" :aria-busy="busy">
    <h3 id="visitor-assignment-heading">资源范围访客授权</h3>
    <p>授权记录不等于内容准入、投票资格或 Minecraft 访问。还需所属资源的当前准入、生命周期和其他条件。</p>
    <button class="button secondary" :disabled="busy" @click="refreshOwn">检查我的访客授权</button>
    <p v-if="own?.length === 0">当前没有访客授权记录。</p>
    <ul v-if="own?.length" class="entry-confirm">
      <li
        v-for="row in own"
        :key="row.id"
      >{{ row.capability }} · {{ row.scopeType }} / {{ row.scopeId }} · {{ row.state }} · 截止 {{ row.expiresAt ?? '无限期' }} · {{ row.ownerAvailable ? '领域已接入，访问仍需检查' : '所属领域不可用' }}</li>
    </ul>
    <template v-if="administrator">
      <form class="entry-form" @submit.prevent="inspect">
        <GovernancePersonPicker label="选择访客授权对象" :selected-id="targetId" :disabled="busy" @selected="targetId = $event.principalId" />
        <label for="visitor-target">访客授权目标的 LAS LOG 主体引用</label>
        <input id="visitor-target" v-model="targetId" autocomplete="off" :disabled="busy" />
        <button class="button secondary" :disabled="busy || !targetId.trim()">检查访客授权目标</button>
      </form>
      <div v-if="target && catalog" class="entry-confirm">
        <p>已验证目标：{{ target.principalId }} · 平台版本 {{ target.revision }}</p>
        <p v-if="catalog.every(c => !c.ownerAvailable)">当前资源领域尚未接入，不能对任意 UUID 建立授权。可检查记录与能力目录。</p>
        <details>
          <summary>固定访客能力目录与领域状态</summary>
          <ul>
            <li
              v-for="cap in catalog"
              :key="cap.key"
            >{{ visitorLabel(cap.key) }} · {{ cap.key }} · {{ cap.scopeType }} · {{ cap.ownerAvailable ? '已接入' : '尚未接入' }}</li>
          </ul>
        </details>
        <label for="visitor-mode">访客授权动作</label>
        <select id="visitor-mode" v-model="mode" :disabled="busy">
          <option value="CREATE">建立独立授权</option>
          <option value="EXPIRY">延长或缩短有效期</option>
          <option value="REVOKE">撤销授权</option>
        </select>
        <template v-if="mode === 'CREATE'">
          <label for="visitor-capability">访客能力</label>
          <select id="visitor-capability" v-model="capability" :disabled="busy">
            <option value="">请选择已接入能力</option>
            <option
              v-for="cap in catalog"
              :key="cap.key"
              :value="cap.key"
              :disabled="!cap.ownerAvailable"
            >{{ cap.key }} · {{ cap.scopeType }}</option>
          </select>
          <p v-if="capability">{{ visitorLabel(capability) }}</p>
          <label for="visitor-scope">所属资源引用</label>
          <input id="visitor-scope" v-model="scopeId" autocomplete="off" :disabled="busy" />
        </template>
        <template v-else>
          <label for="visitor-existing">当前授权记录</label>
          <select id="visitor-existing" v-model="assignmentId" :disabled="busy">
            <option value="">请选择有效记录</option>
            <option
              v-for="row in target.assignments"
              :key="row.id"
              :value="row.id"
              :disabled="row.state !== 'ACTIVE' || !row.ownerAvailable"
            >{{ row.capability }} · {{ row.scopeId }} · {{ row.id }}</option>
          </select>
        </template>
        <template v-if="mode !== 'REVOKE'">
          <label for="visitor-expiry">授权截止时间（UTC，可留空为无限期）</label>
          <input id="visitor-expiry" v-model="expiresAt" placeholder="2026-12-31T00:00:00Z" :disabled="busy" />
        </template>
        <p>每条授权独立。结束最后一份服务器资格支持会结束依赖权益，后来新建授权不会恢复旧权益。</p>
        <label for="visitor-reason">访客授权原因</label>
        <textarea id="visitor-reason" v-model="reason" maxlength="512" rows="3" :disabled="busy" />
        <OperationImpact
          v-if="selected?.state === 'ACTIVE' && selected.ownerAvailable && mode === 'REVOKE'"
          inspectable
          :items="impact.reading.value?.items"
          :status="impact.status.value"
          :pending="impact.pending.value"
          :disabled="busy || !reason.trim()"
          @inspect="impact.inspect"
        />
        <label class="checkbox-label">
          <input v-model="confirmed" type="checkbox" :disabled="busy || (mode === 'REVOKE' && (!impact.ready.value || impact.pending.value))" />确认对上述主体、资源与动作提交独立访客授权变更。</label>
        <button
          class="button primary"
          :disabled="busy || !confirmed || !reason.trim() || impact.pending.value || (mode === 'CREATE' ? !available || !scopeId.trim() : !selected || selected.state !== 'ACTIVE' || !selected.ownerAvailable)"
          @click="submit"
        >明确提交访客授权</button>
      </div>
    </template>
    <GameExecutionState v-if="execution" :key="execution.reference" :checked="execution" />
    <template v-if="own">
      <GameExecutionState
        v-for="row in own.filter(item => item.capability === 'server.access.qualify')"
        :key="row.id"
        :checked="{ kind: 'VISITOR_OWN', reference: row.id }"
      />
    </template>
    <p v-if="busy" role="status">正在检查或提交，请等待。</p>
    <p v-if="error" role="alert" class="caption">{{ error }}</p>
    <p v-if="message" role="status" class="caption">{{ message }}</p>
  </section>
</template>
