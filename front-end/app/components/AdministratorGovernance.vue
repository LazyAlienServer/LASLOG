<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { changeAdministrator, fetchAdministrators, fetchAdministratorTarget } from '~/utils/administrators'
import type { AdministratorOverview, AdministratorTarget } from '~/utils/administrators'

const emit = defineEmits<{ changed: [] }>()
const overview = shallowRef<AdministratorOverview | null>(null)
const preview = shallowRef<AdministratorTarget | null>(null)
const target = ref('')
const active = ref(true)
const reason = ref('')
const confirmed = ref(false)
const busy = ref(false)
const error = ref('')
const session = useSession()
let live = true

async function run(work: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await work()
  } catch (failure) {
    if (!live) return
    overview.value = null
    preview.value = null
    const code = failure instanceof ApiFailure ? failure.code : null
    error.value =
      code === 'RECENT_AUTHENTICATION_REQUIRED'
        ? '请先完成当前浏览器的 SSO 密码重新认证，再重新检查目标并明确提交。'
        : code === 'VERSION_CONFLICT' || code === 'STATE_CONFLICT'
          ? '管理员或目标状态已变化，或此操作会移除最后一位可用管理员。请重新检查，不会自动重试。'
          : '无法确认管理员状态或权限，请检查服务和当前账号后重新查询。'
  } finally {
    busy.value = false
    confirmed.value = false
  }
}

async function refresh() {
  await run(async () => {
    overview.value = null
    preview.value = null
    const result = await fetchAdministrators()
    if (live) overview.value = result
  })
}

async function inspect() {
  await run(async () => {
    preview.value = null
    const result = await fetchAdministratorTarget(target.value.trim())
    if (live) preview.value = result
  })
}

async function change() {
  if (!confirmed.value || !preview.value || !reason.value.trim()) return
  await run(async () => {
    await changeAdministrator(
      preview.value!.target.principalId,
      active.value,
      reason.value.trim(),
      preview.value!.revision,
    )
    if (!live) return
    preview.value = null
    overview.value = null
    reason.value = ''
    emit('changed')
  })
}

watch([target, active], () => {
  preview.value = null
  confirmed.value = false
})
watch(reason, () => {
  confirmed.value = false
})
watch(
  () => session.state.value.status,
  status => {
    if (status !== 'authenticated') {
      live = false
      overview.value = null
      preview.value = null
    }
  },
)
onMounted(() => { void refresh() })
onBeforeUnmount(() => {
  live = false
})
</script>

<template>
  <section class="entry-panel" aria-labelledby="administrator-governance-heading" :aria-busy="busy">
    <h3 id="administrator-governance-heading">平台管理员任免</h3>
    <p>任命会授予全平台业务管理权限；撤销不删除成员关系。所有变更需近期密码、明确原因和确认，不能移除最后一位可用管理员。</p>
    <button class="button secondary" :disabled="busy" @click="refresh">检查管理员列表</button>
    <div v-if="overview" class="entry-confirm">
      <p>已检查平台版本：{{ overview.revision }}</p>
      <ul>
        <li v-for="admin in overview.administrators" :key="admin.principalId">
          <NuxtLink class="text-link" :to="{ path: '/admin/members', query: { principalId: admin.principalId } }">{{ admin.principalId }}</NuxtLink>
          · {{ admin.active ? '分配有效' : '分配已撤销' }} · {{ admin.usable ? '可用' : '不可用' }}
          <button v-if="admin.active" class="button secondary" :disabled="busy" @click="target = admin.principalId; active = false">选择撤销目标</button>
        </li>
      </ul>
    </div>
    <form class="entry-form" @submit.prevent="inspect">
      <GovernancePersonPicker label="选择任免目标" :selected-id="target" :disabled="busy" @selected="target = $event.principalId" />
      <label for="administrator-target">已知成员的 LAS LOG 主体引用</label>
      <input id="administrator-target" v-model="target" autocomplete="off" spellcheck="false" :disabled="busy" />
      <label for="administrator-action">管理员动作</label>
      <select id="administrator-action" v-model="active" :disabled="busy">
        <option :value="true">任命平台管理员</option>
        <option :value="false">撤销平台管理员</option>
      </select>
      <button class="button secondary" :disabled="busy || !target.trim()">检查任免目标</button>
    </form>
    <div v-if="preview" class="entry-confirm">
      <p>已验证目标：{{ preview.target.principalId }}</p>
      <p>成员：{{ preview.target.member ? '是' : '否' }} · 平台暂停：{{ preview.target.suspended ? '是' : '否' }} · 管理员分配：{{ preview.target.active ? '有效' : '未生效' }} · 平台版本 {{ preview.revision }}</p>
      <p>{{ active ? '将为该已入站成员授予全平台管理员权限，不创建新成员。' : '将立即结束此管理员分配，其现有成员关系保持；服务端会重查剩余可用管理员。' }}</p>
      <label for="administrator-reason">任免原因</label>
      <textarea id="administrator-reason" v-model="reason" maxlength="512" rows="3" :disabled="busy" />
      <label class="checkbox-label">
        <input v-model="confirmed" type="checkbox" :disabled="busy" />确认以当前账号对上述主体执行{{ active ? '任命' : '撤销' }}，了解权限影响。</label>
      <button
        class="button primary"
        :disabled="busy || !confirmed || !reason.trim() || (active && (!preview.target.member || preview.target.suspended))"
        @click="change"
      >明确提交管理员任免</button>
    </div>
    <p v-if="busy" role="status">正在检查或提交，请等待。</p>
    <p v-if="error" role="alert" class="caption">{{ error }}</p>
  </section>
</template>
