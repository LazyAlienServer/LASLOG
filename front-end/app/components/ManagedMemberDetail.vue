<script setup lang="ts">
import type { ExecutionReference } from '~/utils/game-execution'
import { adminReference } from '~/utils/admin-history'
import { ApiFailure } from '~/utils/api'
import { fetchManagedPerson } from '~/utils/people'
import { memberTab, memberTabs } from '~/utils/managed-members'

const props = defineProps<{ viewer: string; selector: string; execution: ExecutionReference | null }>()
const emit = defineEmits<{ changed: []; execution: [checked: ExecutionReference] }>()
const route = useRoute()
const session = useSession()
const person = shallowRef<Awaited<ReturnType<typeof fetchManagedPerson>> | null>(null)
const busy = ref(false)
const error = ref('')
const contactOpen = ref(false)
const tab = computed(() => memberTab(route.query.tab))
const back = computed(() => {
  const { q, relationship, state } = route.query
  return { path: '/admin/members', query: { q, relationship, state } }
})
let generation = 0

function clear() {
  generation++
  person.value = null
  contactOpen.value = false
  error.value = ''
  busy.value = false
}

async function read() {
  clear()
  if (props.selector !== 'me' && !adminReference(props.selector)) {
    error.value = '此人员当前不可查看。请检查主体引用。'
    return
  }
  const current = generation
  busy.value = true
  try {
    const result = await fetchManagedPerson(props.selector, props.viewer)
    if (current === generation) person.value = result
  } catch (failure) {
    if (current !== generation) return
    error.value = failure instanceof ApiFailure && [401, 403, 404].includes(failure.status ?? 0)
      ? '此人员当前不可查看。请核对主体引用和当前权限。'
      : '暂时无法确认该人员的治理资料。请明确重新读取。'
  } finally {
    if (current === generation) busy.value = false
  }
}

watch(() => session.state.value.status === 'authenticated' ? session.state.value.user.sub : null, clear, { flush: 'sync' })
watch(tab, () => { contactOpen.value = false })
onMounted(read)
onBeforeUnmount(clear)
</script>

<template>
  <WorkspaceCard title="成员管理详情" icon="users">
    <NuxtLink :to="back" class="text-link" no-prefetch>返回人员列表</NuxtLink>
    <p v-if="busy" role="status">正在核对所选人员…</p>
    <template v-else-if="error">
      <p role="alert">{{ error }}</p>
      <button type="button" class="button secondary" @click="read">重新读取详情</button>
    </template>
    <template v-else-if="person">
      <ManagedMemberSummary :person="person" />
      <nav class="member-tabs" aria-label="成员详情标签">
        <NuxtLink
          v-for="(label, key) in memberTabs" :key="key" :aria-current="tab === key ? 'page' : undefined"
          :to="{ path: route.path, query: { ...back.query, tab: key === 'basic' ? undefined : key } }"
          class="button secondary" no-prefetch
        >{{ label }}</NuxtLink>
      </nav>
      <GameExecutionState v-if="execution?.reference === person.principalId" :key="execution.reference" :checked="execution" />
      <section v-if="tab === 'basic'" class="entry-panel" aria-label="基本信息">
        <PlatformAccessGovernance :person="person" :administrator-id="viewer" @changed="emit('changed')" @execution="emit('execution', $event)" />
        <RecentPasswordPanel :return-to="`/admin/members/${person.principalId}`" />
        <template v-if="person.relationship === 'MEMBER'">
          <button type="button" class="button secondary" :aria-expanded="contactOpen" @click="contactOpen = !contactOpen">{{ contactOpen ? '关闭成员联络' : '成员联络的受控查阅' }}</button>
          <MemberContactPanel v-if="contactOpen" :target="person.principalId" :disabled="false" />
        </template>
      </section>
      <ManagedMemberHistory v-else-if="tab === 'games' || tab === 'projects'" :key="tab" :principal-id="person.principalId" :games="tab === 'games'" />
      <ManagedMemberServers v-else-if="tab === 'servers' || tab === 'penalties'" :key="tab" :principal-id="person.principalId" :penalties="tab === 'penalties'" :suspended="person.suspended" />
      <ManagedMemberPermissions v-else-if="tab === 'permissions'" :viewer="viewer" :person="person" />
      <ManagedMemberAudit v-else-if="tab === 'governance'" :principal-id="person.principalId" />
    </template>
  </WorkspaceCard>
</template>

<style scoped>
.member-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: .5rem;
  margin: .75rem 0 1rem;
}

.member-tabs a[aria-current="page"] {
  border-color: var(--color-primary);
  color: var(--color-primary);
  font-weight: 600;
}
</style>
