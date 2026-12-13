<script setup lang="ts">
import {
  capabilityLabel,
  executionCheckLabel,
  explainAuthorization,
  fetchAuthorizationCatalog,
  visitorResourceTypes,
} from '~/utils/authorization'
import type { AuthorizationCatalog, AuthorizationExplanation } from '~/utils/authorization'

const props = defineProps<{ administrator: boolean; ownPrincipalId: string }>()
const session = useSession()
const catalog = shallowRef<AuthorizationCatalog | null>(null)
const result = shallowRef<AuthorizationExplanation | null>(null)
const capability = ref('profile.self.read')
const resourceType = ref('SELF')
const resourceId = ref('')
const other = ref(false)
const principalId = ref('')
const busy = ref(false)
const error = ref('')
const now = ref(Date.now())
let generation = 0
let live = true
let timer: ReturnType<typeof setInterval> | null = null
const selected = computed(() => catalog.value?.capabilities.find(row => row.key === capability.value))
const stale = computed(() => !!result.value && Date.parse(result.value.recheckAt) <= now.value)
const answer = computed(() =>
  stale.value
    ? '检查结果已到重查时间'
    : result.value?.decision === 'CANDIDATE'
      ? '当前候选权限存在'
      : result.value?.decision === 'DENIED'
        ? '当前所查路径未满足'
        : '所需条件暂不可用',
)
const requiresResource = computed(
  () =>
    !!selected.value && (selected.value.path === 'VISITOR' || ['SERVER', 'PROJECT'].includes(selected.value.scopeType)),
)
const resourceTypes = computed(() =>
  selected.value?.path === 'VISITOR' ? visitorResourceTypes : selected.value ? [selected.value.scopeType] : [],
)

function invalidate() {
  generation++
  result.value = null
  error.value = ''
}

async function load() {
  if (busy.value) return
  invalidate()
  catalog.value = null
  busy.value = true
  const check = generation
  try {
    const checked = await fetchAuthorizationCatalog()
    if (live && check === generation) {
      catalog.value = checked
      if (!checked.capabilities.some(row => row.key === capability.value))
        capability.value = checked.capabilities[0]?.key ?? ''
    }
  } catch {
    if (live && check === generation) error.value = '能力目录暂时无法确认，请检查当前入站权限与服务后重新查询。'
  } finally {
    busy.value = false
  }
}

async function explain() {
  const checkedCatalog = catalog.value
  if (
    busy.value ||
    !checkedCatalog ||
    !selected.value ||
    (other.value && (!props.administrator || !principalId.value.trim()))
  )
    return
  invalidate()
  busy.value = true
  const check = generation
  try {
    const checked = await explainAuthorization(
      checkedCatalog,
      capability.value,
      resourceType.value,
      requiresResource.value ? resourceId.value.trim() : null,
      other.value ? principalId.value.trim() : null,
      props.ownPrincipalId,
    )
    if (live && check === generation && checked.capability === capability.value) result.value = checked
  } catch {
    if (live && check === generation)
      error.value = '本次权限解释尚未确认。请检查目标、资源、当前权限与服务后重新查询；不会自动重试。'
  } finally {
    busy.value = false
    now.value = Date.now()
  }
}

watch(selected, value => {
  if (value) {
    invalidate()
    resourceType.value = value.scopeType
    resourceId.value = ''
  }
})
watch([other, principalId, resourceType, resourceId], invalidate)
watch(
  () => props.administrator,
  value => {
    invalidate()
    if (!value) {
      other.value = false
      principalId.value = ''
    }
  },
)
watch(
  [
    () => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null),
    () => props.ownPrincipalId,
  ],
  () => {
    invalidate()
    catalog.value = null
    principalId.value = ''
  },
)
onMounted(() => {
  timer = setInterval(() => {
    now.value = Date.now()
  }, 1000)
})
onBeforeUnmount(() => {
  live = false
  invalidate()
  if (timer) clearInterval(timer)
})
</script>

<template>
  <section class="entry-panel" aria-labelledby="authorization-heading" :aria-busy="busy">
    <h3 id="authorization-heading">能力目录与权限解释</h3>
    <p>目录定义能力，解释只说明所查路径的当前候选权限。实际操作仍会检查业务条件、版本、确认和适用的近期密码。</p>
    <button class="button secondary" :disabled="busy" @click="load">检查共享能力目录</button>
    <details v-if="catalog" class="entry-form">
      <summary>发布能力定义与接入状态（{{ catalog.capabilities.length }} 项）</summary>
      <ul class="authorization-list">
        <li v-for="row in catalog.capabilities" :key="row.key">
          <strong>{{ capabilityLabel(row.key) }}</strong>
          <br />{{ row.key }} · {{ row.source }} · {{ row.scopeType }}<br />{{ row.ownerAvailable ? '当前路径已接入，执行仍需检查' : '领域尚未接入，不能据此操作' }}<span v-if="row.requiredCapabilities.length"> · 同时需要 {{ row.requiredCapabilities.join('、') }}</span>
        </li>
      </ul>
    </details>
    <form v-if="catalog" class="entry-form" @submit.prevent="explain">
      <label for="authorization-capability">要解释的能力</label>
      <select id="authorization-capability" v-model="capability" :disabled="busy">
        <option
          v-for="row in catalog.capabilities"
          :key="row.key"
          :value="row.key"
        >{{ capabilityLabel(row.key) }} · {{ row.key }}</option>
      </select>
      <p v-if="selected?.path === 'VISITOR'">本项检查访客授权路径。成员、负责人、作用域角色和管理员的资源权限由实际领域接入；读取不代表投票或游戏准入。</p>
      <p v-else-if="selected?.path === 'SERVER_PARTICIPANT'">本项只检查本人确认规则的参与者路径。接受记录不授予白名单或游戏资格。</p>
      <p v-else-if="selected?.path === 'SERVER_APPLICATION'">本项只检查当前成员申请来源；实际提交仍须开放入口、本人接受当前规则、无待处理申请和冷却。候选结果不是白名单。</p>
      <p v-else-if="selected?.path === 'SERVER_SELF'">本项只检查本人服务器关系的自助路径。实际读取或撤回仍逐条检查归属与状态，不授予查看他人申请或游戏许可。</p>
      <p v-else-if="requiresResource">请提供所属领域的确切资源引用。已核对的来源仍不能代替当前业务权限或提交条件。</p>
      <template v-if="requiresResource">
        <label for="authorization-resource-type">实际资源类型</label>
        <select id="authorization-resource-type" v-model="resourceType" :disabled="busy">
          <option v-for="type in resourceTypes" :key="type" :value="type">{{ type }}</option>
        </select>
        <label for="authorization-resource-id">实际资源引用</label>
        <input id="authorization-resource-id" v-model="resourceId" autocomplete="off" :disabled="busy" required />
      </template>
      <template v-if="administrator">
        <label class="checkbox-label">
          <input v-model="other" type="checkbox" :disabled="busy" />解释一个已知 LAS LOG 主体的权限</label>
        <template v-if="other">
          <label for="authorization-principal-id">解释目标的 LAS LOG 主体引用</label>
          <input id="authorization-principal-id" v-model="principalId" autocomplete="off" :disabled="busy" required />
          <p>只查询已知主体的权限事实，不使用对方会话或密码证据。</p>
        </template>
      </template>
      <button
        class="button secondary"
        :disabled="busy || !selected || (requiresResource && !resourceId.trim()) || (other && !principalId.trim())"
      >{{ other ? '明确查询目标权限解释' : '检查我的权限解释' }}</button>
    </form>
    <div v-if="result" class="entry-confirm authorization-result" role="status">
      <strong>{{ answer }}</strong>
      <p>能力：{{ result.capability }} · 检查路径：{{ result.evaluatedPath }}</p>
      <p v-if="!stale">结果原因：{{ result.reason }} · 来源：{{ result.sources.join('、') || '未确认候选来源' }}</p>
      <p v-if="!stale && result.scopeType">已验证范围：{{ result.scopeType }}<span v-if="result.scopeId"> / {{ result.scopeId }}</span>
      </p>
      <p>最晚重新检查时间：{{ result.recheckAt }}。权限变化可更早使本结果过时；本结果不供执行复用。</p>
      <template v-if="!stale">
        <p>当前依赖版本：{{ result.dependencies.map(row => `${row.kind} ${row.revision}`).join(' · ') }}</p>
        <p>执行时还会检查：</p>
        <ul>
          <li v-for="condition in result.remainingChecks" :key="condition">{{ executionCheckLabel(condition) }}</li>
        </ul>
      </template>
      <p v-else>请明确重新查询，页面不会自动执行或重试任何业务命令。</p>
    </div>
    <p v-if="busy" role="status">正在检查当前能力与权限事实。</p>
    <p v-if="error" role="alert" class="caption">{{ error }}</p>
  </section>
</template>

<style scoped>
.authorization-list {
  display: grid;
  gap: 16px;
  padding-left: 20px;
  overflow-wrap: anywhere;
}
.authorization-result { overflow-wrap: anywhere; }
</style>
