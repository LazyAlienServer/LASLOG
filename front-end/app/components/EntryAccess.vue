<script setup lang="ts">
import { fetchEntry } from '~/utils/entry'
import type { EntryState } from '~/utils/entry'

const props = withDefaults(defineProps<{ administrator?: boolean; entered?: boolean; initialized?: boolean; refreshOnResume?: boolean }>(), {
  administrator: false,
  initialized: false,
  entered: true,
})
const entry = shallowRef<EntryState | null>(null)
const busy = ref(false)
const unavailable = ref(false)
const rechecking = ref(false)
let generation = 0
const session = useSession()
const { canManage } = useOverview()

async function readEntry(background = false) {
  const login = session.state.value
  if (login.status !== 'authenticated') return
  const current = ++generation
  if (!background) {
    entry.value = null
    unavailable.value = false
    busy.value = true
  }
  rechecking.value = true
  try {
    const result = await fetchEntry()
    const currentLogin = session.state.value
    if (current === generation && currentLogin.status === 'authenticated' && currentLogin.user.sub === login.user.sub) entry.value = result
  } catch {
    if (current === generation) {
      entry.value = null
      unavailable.value = true
    }
  } finally {
    if (current === generation) {
      busy.value = false
      rechecking.value = false
    }
  }
}

const refresh = () => readEntry()
watch(
  () => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null),
  (principal) => {
    generation++
    entry.value = null
    if (principal) void refresh()
  },
)
watch(session.resumeRevision, () => {
  if (props.refreshOnResume && entry.value && !busy.value) void readEntry(true)
})
onMounted(() => { void refresh() })
onBeforeUnmount(() => { generation++ })
const allowed = computed(
  () =>
    !!entry.value &&
    (!props.entered || entry.value.relationship !== 'UNENTERED') &&
    (!props.administrator || entry.value.administrator),
)
</script>

<template>
  <div class="entry-access" :aria-busy="busy">
    <p v-if="busy" role="status" class="state-message">正在确认当前账号的入站关系与页面访问范围…</p>
    <div v-else-if="unavailable || !entry" class="state-message">
      <h2>访问状态暂不可用</h2>
      <p>没有把服务错误当成未入站或无权限。请明确重新检查。</p>
      <button class="button secondary" @click="refresh">重新检查访问状态</button>
    </div>
    <div v-else-if="!allowed" class="state-message">
      <h2>{{ entry.relationship === 'UNENTERED' ? '先完成平台入站' : '此页面需要平台管理员权限' }}</h2>
      <p>{{ entry.relationship === 'UNENTERED' ? 'SSO 登录已确认身份。还需要接受 LAS LOG 邀请，才能使用平台功能。' : '服务器管理员可在服务器管理中处理自己的作用域。平台管理权限不会从 SSO 身份继承。' }}</p>
      <NuxtLink v-if="entry.relationship === 'UNENTERED'" class="button primary" to="/onboarding">前往入站</NuxtLink>
      <NuxtLink v-else-if="canManage('SERVER')" class="button primary" to="/manage/servers">查看可管理服务器</NuxtLink>
      <NuxtLink v-else class="button primary" to="/workspace">返回工作台</NuxtLink>
    </div>
    <div v-else-if="(administrator || initialized) && entry.initialization.state === 'PENDING_INITIALIZATION'" class="state-message">
      <h2>请先完成本人资料初始化</h2>
      <p v-if="administrator">管理员任命仍有效。普通管理功能需本人资料就绪，不必重新接受邀请或开启恢复。</p>
      <p v-else>请填写必需的个人资料，再使用社区功能。</p>
      <NuxtLink class="button primary" to="/me/profile">前往本人资料初始化</NuxtLink>
    </div>
    <slot v-else :entry="entry!" :refresh="refresh" :rechecking="rechecking" />
  </div>
</template>
