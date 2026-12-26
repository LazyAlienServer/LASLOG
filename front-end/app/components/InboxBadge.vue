<script setup lang="ts">
import { listenForInboxInvalidation } from '~/utils/inbox-invalidation'
import { fetchUnreadCount } from '~/utils/notifications'

const { state: session, resuming } = useSession()
const account = computed(() => session.value.status === 'authenticated' ? session.value.user.sub : null)
const revision = useState('inbox-refresh', () => 0)
const { pending: opened } = useInboxRead()
const { state: overview, busy } = useOverview()
const key = computed(() => {
  if (session.value.status === 'checking' || (account.value && busy.value)) return undefined
  const entry = overview.value?.entry
  return account.value && entry?.principalId && entry.initialization.state === 'READY'
    ? `${account.value}:${entry.principalId}:${entry.relationship}:${entry.revision}`
    : null
})
const { active, data, failure, stale, pending, lastSuccess, refresh, invalidate } = useVisibleRefresh({
  key: () => key.value,
  paused: () => resuming.value,
  policy: 'regular',
  refreshOnResume: true,
  read: fetchUnreadCount,
})
const badge = computed(() => {
  if (!data.value || resuming.value) return ''
  const count = BigInt(data.value.count) - BigInt(opened.value && opened.value.login === data.value.login ? opened.value.ids.length : 0)
  return count <= 0 ? '' : count > 99 ? '99+' : count.toString()
})
const retryLabel = computed(() => {
  if (stale.value && lastSuccess.value !== null) {
    const last = new Date(lastSuccess.value).toLocaleTimeString('zh-CN')
    return `未读数更新失败，上次更新于 ${last}。重试读取未读数`
  }
  return '未读数暂不可用。重试读取未读数'
})
watch(revision, invalidate)
let unsubscribe: (() => void) | undefined
onMounted(() => { unsubscribe = listenForInboxInvalidation(invalidate) })
onBeforeUnmount(() => { unsubscribe?.() })
</script>

<template>
  <div v-if="account" class="inbox-controls">
    <NuxtLink to="/notifications" class="inbox-shortcut" aria-label="消息中心" :aria-description="active && badge ? `${badge} 条未读消息` : undefined">
      <AppIcon name="bell" :size="22" />
      <span v-if="active && badge" aria-hidden="true" class="unread-badge">{{ badge }}</span>
    </NuxtLink>
    <button
      v-if="active && (failure || stale)"
      class="inbox-retry"
      type="button"
      :aria-label="retryLabel"
      :title="retryLabel"
      :disabled="pending"
      @click="refresh"
    >
      <AppIcon name="refresh" :size="20" />
    </button>
  </div>
</template>

<style scoped>
.inbox-controls {
  display: flex;
  align-items: center;
}

.inbox-retry {
  display: grid;
  place-items: center;
  min-width: 44px;
  min-height: 44px;
  border: 0;
  border-radius: 50%;
  background: transparent;
  color: var(--color-primary-hover);
}

.inbox-retry:hover:enabled { background: var(--color-soft); }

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
