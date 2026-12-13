<script setup lang="ts">
import { fetchNotifications, fetchNotificationStatus, notificationLabel, readNotification } from '~/utils/notifications'
import type { DeliveryStatus, Notification } from '~/utils/notifications'

const props = defineProps<{ administrator: boolean }>()
const inbox = shallowRef<Notification[] | null>(null)
const delivery = shallowRef<DeliveryStatus | null>(null)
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
  } catch {
    if (live) {
      inbox.value = null
      delivery.value = null
      error.value = '通知或投递状态尚未确认，请检查服务和当前权限后明确重试。'
    }
  } finally {
    busy.value = false
  }
}

async function refresh() {
  await run(async () => {
    inbox.value = null
    const result = await fetchNotifications()
    if (live) inbox.value = result
  })
}

async function acknowledge(id: string) {
  await run(async () => {
    await readNotification(id)
    if (!live) return
    const result = await fetchNotifications()
    if (live) inbox.value = result
  })
}

async function status() {
  await run(async () => {
    delivery.value = null
    const result = await fetchNotificationStatus()
    if (live && props.administrator) delivery.value = result
  })
}

watch(
  () => props.administrator,
  value => {
    if (!value) delivery.value = null
  },
)
watch(
  () => session.state.value.status,
  value => {
    if (value !== 'authenticated') {
      live = false
      inbox.value = null
      delivery.value = null
    }
  },
)
onBeforeUnmount(() => {
  live = false
})
</script>

<template>
  <section class="entry-panel" aria-labelledby="notifications-heading" :aria-busy="busy">
    <h3 id="notifications-heading">我的站内通知</h3>
    <p>只显示当前账号最新 100 条安全事件提示。打开通知列表不会自动标记已读，也不会执行通知对应的业务动作。</p>
    <p>已投递通知保存90天，已读未读一致；旧记录从首次纳入保留治理时保守起算。读取不会延长保存期限，未投递通知不会因这一期限丢弃。</p>
    <NotificationPreferences />
    <button class="button secondary" :disabled="busy" @click="refresh">检查我的通知</button>
    <p v-if="inbox === null && !busy">通知尚未确认。</p>
    <p v-else-if="inbox?.length === 0">当前没有已投递的通知。</p>
    <ul v-if="inbox?.length" class="notification-list">
      <li v-for="notice in inbox" :key="notice.id" class="entry-confirm">
        <p>{{ notificationLabel(notice.kind) }}</p>
        <p>发生时间：{{ notice.createdAt }} · {{ notice.readAt ? '已读' : '未读' }}</p>
        <template v-if="notice.reminder">
          <p>历史汇总提醒 · {{ notice.reminder.stageDays }} 天内阶段 · 当时截止：{{ notice.reminder.effectiveUntil }} · 服务器引用：{{ notice.reminder.serverId }}</p>
          <p>资格可能已续期或结束；此提示不是当前资格、续期条件或游戏许可。</p>
          <NuxtLink to="/server-rules" class="button secondary">前往明确检查当前资格</NuxtLink>
        </template>
        <button
          v-if="!notice.readAt"
          class="button secondary"
          :disabled="busy"
          @click="acknowledge(notice.id)"
        >明确标记已读</button>
      </li>
    </ul>
    <template v-if="administrator">
      <button class="button secondary" :disabled="busy" @click="status">检查通知投递积压</button>
      <div v-if="delivery" class="entry-confirm">
        <p>待投递：{{ delivery.pending }} · 仍保留的已投递到站内信箱：{{ delivery.delivered }}</p>
        <p v-if="delivery.oldestPendingAt">最早待投递：{{ delivery.oldestPendingAt }}。持续积压需检查日志和数据库；不会回滚已提交的业务变更。</p>
      </div>
    </template>
    <p v-if="busy" role="status">正在检查或提交，请等待。</p>
    <p v-if="error" role="alert" class="caption">{{ error }}</p>
  </section>
</template>

<style scoped>
.notification-list {
  padding: 0;
  list-style: none;
}
</style>
