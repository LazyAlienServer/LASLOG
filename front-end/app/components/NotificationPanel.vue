<script setup lang="ts">
import { fetchNotifications, fetchNotificationStatus, notificationLabel, readAllNotifications, readNotification } from '~/utils/notifications'
import type { DeliveryStatus, Notification } from '~/utils/notifications'

const props = defineProps<{ administrator: boolean }>()
const inbox = shallowRef<Notification[] | null>(null)
const delivery = shallowRef<DeliveryStatus | null>(null)
const busy = ref(false)
const page = ref(1)
const hasMore = ref(false)
const unread = ref(false)
const category = ref('')
const confirming = ref(false)
const badgeRefresh = useState('inbox-refresh', () => 0)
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

async function load(target: number) {
  confirming.value = false
  inbox.value = null
  const result = await fetchNotifications(target, unread.value, category.value)
  if (!live) return
  page.value = target
  inbox.value = result.items
  hasMore.value = result.hasMore
}

function refresh(target = 1) {
  return run(() => load(target))
}

function acknowledge(id?: string) {
  return run(async () => {
    if (id) await readNotification(id)
    else if (confirming.value) await readAllNotifications()
    else return
    if (!live) return
    badgeRefresh.value++
    await load(id && !unread.value ? page.value : 1)
  })
}

onMounted(() => refresh())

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
    <p>站内通知保留 90 天。阅读列表不会标记已读，也不会代替你接受邀请、确认公告或投票。</p>
    <div class="actions">
      <label>分类
        <select v-model="category" :disabled="busy" @change="refresh()">
          <option value="">全部</option>
          <option value="PLATFORM">平台与账号</option>
          <option value="SERVER">游戏与服务器</option>
          <option value="PROJECT">项目协作</option>
          <option value="CONTENT">作品、公告与投票</option>
        </select>
      </label>
      <label><input v-model="unread" :disabled="busy" type="checkbox" @change="refresh()" /> 只看未读</label>
      <button class="button secondary" :disabled="busy" @click="refresh()">检查我的通知</button>
      <button v-if="inbox && !confirming" class="button secondary" :disabled="busy" @click="confirming = true">全部已读</button>
    </div>
    <div v-if="confirming && inbox" class="entry-confirm">
      <p>将所有分类、所有分页中已投递的通知标记为已读？待办事项不受影响。</p>
      <div class="actions">
        <button class="button secondary" :disabled="busy" @click="confirming = false">取消</button>
        <button class="button primary" :disabled="busy" @click="acknowledge()">确认全部已读</button>
      </div>
    </div>
    <p v-if="inbox === null && !busy">通知尚未确认。</p>
    <p v-else-if="inbox?.length === 0">{{ unread || category || page > 1 ? '本页没有符合条件的通知。' : '当前没有已投递的通知。' }}</p>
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
    <nav v-if="inbox && (page > 1 || hasMore)" class="actions" aria-label="通知分页">
      <button class="button secondary" :disabled="busy || page === 1" @click="refresh(page - 1)">上一页</button>
      <span>第 {{ page }} 页</span>
      <button class="button secondary" :disabled="busy || !hasMore" @click="refresh(page + 1)">下一页</button>
    </nav>
    <NotificationPreferences />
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
