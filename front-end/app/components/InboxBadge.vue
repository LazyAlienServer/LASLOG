<script setup lang="ts">
import { fetchUnreadCount } from '~/utils/notifications'

const { state: session } = useSession()
const account = computed(() => session.value.status === 'authenticated' ? session.value.user.sub : null)
const revision = useState('inbox-refresh', () => 0)
const { state: overview, busy } = useOverview()
const principal = computed(() => overview.value?.entry.initialization.state === 'READY' ? overview.value.entry.principalId : null)
const badge = ref('')
let owner: string | null = null
let subject: string | null = null
let generation = 0
let timer: ReturnType<typeof setTimeout> | undefined
let due = true

function clear() {
  clearTimeout(timer)
  generation++
  due = true
  owner = null
  subject = null
  badge.value = ''
}
async function refresh() {
  due = true
  if (document.hidden || !account.value || !principal.value) return
  clearTimeout(timer)
  due = false
  subject = account.value
  owner = principal.value
  const ticket = ++generation
  try {
    const value = await fetchUnreadCount()
    if (ticket === generation) badge.value = value === '0' ? '' : value.length > 2 ? '99+' : value
  } catch {
    if (ticket === generation) badge.value = ''
  } finally {
    if (ticket === generation) timer = setTimeout(refresh, 60_000)
  }
}
function scopeChanged() {
  // Route middleware temporarily publishes checking, even for the same login.
  if (session.value.status === 'checking') return
  if (!account.value || subject !== account.value) clear()
  if (busy.value || !account.value) return
  if (owner !== principal.value) clear()
  if (principal.value && due) void refresh()
}
function visibilityChanged() {
  // The application rechecks the visible login before polling can resume.
  if (document.hidden) clear()
}
watch(revision, refresh)
watch([principal, busy, () => session.value.status, account], scopeChanged)
onMounted(() => {
  document.addEventListener('visibilitychange', visibilityChanged)
  scopeChanged()
})
onBeforeUnmount(() => {
  clear()
  document.removeEventListener('visibilitychange', visibilityChanged)
})
</script>

<template>
  <NuxtLink v-if="account" to="/notifications" class="inbox-shortcut" aria-label="消息中心">
    <AppIcon name="bell" :size="22" />
    <span v-if="principal && badge" aria-hidden="true" class="unread-badge">{{ badge }}</span>
  </NuxtLink>
</template>

<style scoped>
.inbox-shortcut {
  position: relative;
  display: grid;
  place-items: center;
  width: 44px;
  height: 44px;
  color: var(--color-primary-hover);
  border-radius: 50%;
}

.inbox-shortcut:hover { background: var(--color-soft); }

.unread-badge {
  position: absolute;
  top: 2px;
  right: 0;
  border-radius: 99px;
  padding: 1px 5px;
  background: #ae2852;
  color: white;
  font-size: 11px;
  line-height: 1.4;
  font-weight: 600;
}
</style>
