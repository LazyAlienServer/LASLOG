<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchMinecraftConnection, fetchMinecraftConnections } from '~/utils/minecraft-connections'
import type { MinecraftConnection, MinecraftConnectionPage } from '~/utils/minecraft-connections'
import { protectedLocalTime } from '~/utils/protected-page'

const props = defineProps<{ serverId?: string }>()
const session = useSession()
const page = shallowRef<MinecraftConnectionPage | null>(null)
const detail = shallowRef<MinecraftConnection | null>(null)
const busy = ref(false)
const error = ref('')
const selected = ref('')
let generation = 0

function clear() {
  page.value = null
  detail.value = null
  selected.value = ''
}

function failed(failure: unknown) {
  clear()
  error.value =
    failure instanceof ApiFailure && failure.code === 'INVALID_REQUEST'
      ? '连接续页凭据无效、篡改或过期。请明确重新读取第一页；不会自动重启查询。'
      : '此本人／服务器范围的连接记录暂不可确认。请检查当前权限与服务后重读；不可用不表示无人在线或没有记录。'
}

async function load(next = false) {
  if (busy.value || (next && !page.value?.nextCursor)) return
  const cursor = next ? page.value!.nextCursor : null
  const scope = props.serverId
  const current = ++generation
  clear()
  busy.value = true
  error.value = ''
  try {
    const result = await fetchMinecraftConnections(scope, cursor)
    if (current === generation) page.value = result
  } catch (failure) {
    if (current === generation) failed(failure)
  } finally {
    if (current === generation) busy.value = false
  }
}

async function inspect(row: MinecraftConnection) {
  if (busy.value || !page.value?.items.some(item => item.connectionId === row.connectionId)) return
  const current = ++generation
  const scope = props.serverId
  selected.value = row.connectionId
  detail.value = null
  busy.value = true
  error.value = ''
  try {
    const result = await fetchMinecraftConnection(row.connectionId, scope)
    if (current === generation) detail.value = result
  } catch (failure) {
    if (current === generation) failed(failure)
  } finally {
    if (current === generation) busy.value = false
  }
}

watch(
  () => props.serverId,
  () => {
    generation++
    clear()
    busy.value = false
    error.value = ''
  },
  { flush: 'sync' },
)
watch(
  () => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null),
  () => {
    generation++
    clear()
    busy.value = false
    error.value = ''
  },
  { flush: 'sync' },
)
onBeforeUnmount(() => {
  generation++
  clear()
})
</script>

<template>
  <section class="entry-panel" aria-labelledby="minecraft-connections-heading" :aria-busy="busy">
    <h3 id="minecraft-connections-heading">{{ serverId ? '所选服务器的Minecraft连接记录' : '我的Minecraft连接记录' }}</h3>
    <p>只读仍在既有保留期内、当前有权查看的已确认归属记录；不含未归属等待连接。保留记录、ENDED及最近准入允许时间均不代表在线、到达或当前所在服。没有物理关闭证据时为UNKNOWN。</p>
    <p v-if="serverId" class="mono-value">已选择服务器：{{ serverId }}。关联仅指该服仍保留的ALLOW历史，不披露其他服务器。</p>
    <button
      class="button secondary"
      :disabled="busy"
      @click="load()"
    >{{ serverId ? '读取所选服务器连接记录' : '读取本人Minecraft连接记录' }}</button>
    <template v-if="page">
      <p v-if="!page.items.length">本次可读范围没有记录；这不是在线人数统计。</p>
      <article v-for="row in page.items" :key="row.connectionId" class="entry-confirm">
        <h4>{{ row.exactName }} · {{ row.mode }}</h4>
        <p class="mono-value">连接记录 {{ row.connectionId }}</p>
        <p>领域记录：{{ row.state }} · 物理证据：{{ row.physicalState === 'UNKNOWN' ? 'UNKNOWN · 未知' : 'PHYSICAL_CLOSED · 已记录关闭' }}</p>
        <p>登记 {{ protectedLocalTime(row.createdAt) }} · UTC {{ row.createdAt }}</p>
        <p v-if="row.lastAllowedAt">最近保留的准入允许时间：{{ protectedLocalTime(row.lastAllowedAt) }} · UTC {{ row.lastAllowedAt }}（不是到达／在线）</p>
        <button class="button secondary" :disabled="busy" @click="inspect(row)">明确读取连接详情 {{ row.connectionId }}</button>
      </article>
      <button v-if="page.nextCursor" class="button secondary" :disabled="busy" @click="load(true)">读取下一页连接记录</button>
      <p v-else>已到本次查询末页，不提供全量计数。</p>
    </template>
    <div v-if="detail && detail.connectionId === selected" class="entry-confirm">
      <h4>已读取连接详情</h4>
      <p class="mono-value">{{ detail.connectionId }} · {{ detail.mode }} · Minecraft UUID {{ detail.minecraftUuid }}</p>
      <p>记录名 {{ detail.exactName }} · 领域状态 {{ detail.state }} · 状态版本 {{ detail.stateVersion }}（只读，不是写入许可）</p>
      <p>登记：{{ protectedLocalTime(detail.createdAt) }} · UTC {{ detail.createdAt }}</p>
      <p>归属确认：{{ protectedLocalTime(detail.confirmedAt) }} · UTC {{ detail.confirmedAt }}</p>
      <p>登记时待确认截止：{{ protectedLocalTime(detail.expiresAt) }} · UTC {{ detail.expiresAt }}（不是游戏会话寿命）</p>
      <p>领域结束：{{ detail.endedAt ? protectedLocalTime(detail.endedAt) : '未记录' }}<span v-if="detail.endedAt"> · UTC {{ detail.endedAt }}</span>
      </p>
      <p v-if="detail.physicalClosedAt">物理证据 PHYSICAL_CLOSED：{{ protectedLocalTime(detail.physicalClosedAt) }} · UTC {{ detail.physicalClosedAt }}</p>
      <p v-else>物理证据 UNKNOWN：不能据领域ENDED或未见关闭记录判断在线／离线。</p>
      <p v-if="detail.lastAllowedAt">此服务器最近保留的准入允许：{{ protectedLocalTime(detail.lastAllowedAt) }} · UTC {{ detail.lastAllowedAt }}；不是当前所在服或物理到达。</p>
    </div>
    <p>此处只读，不执行断开、解绑、封禁、白名单或 SSO 退出，也不授予游戏准入。</p>
    <p v-if="busy" role="status">正在只读检查连接记录。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
