<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchAuthorizationCatalog } from '~/utils/authorization'
import { fetchMinecraftConnection, fetchMinecraftConnections } from '~/utils/minecraft-connections'
import type { ConnectionScope, MinecraftConnection, MinecraftConnectionPage } from '~/utils/minecraft-connections'
import { protectedLocalTime } from '~/utils/protected-page'

const props = defineProps<{ serverId?: string, gatewayId?: string, viewOnly?: boolean }>()
const scope = computed<ConnectionScope>(() => props.serverId ? { kind: 'server', id: props.serverId }
  : props.gatewayId ? { kind: 'gateway', id: props.gatewayId } : { kind: 'own' })
const filter = ref<'' | MinecraftConnection['state']>('')
const caps = shallowRef<readonly string[]>([])
const rows = computed(() => filter.value ? page.value?.items.filter(item => item.state === filter.value) : page.value?.items)
const session = useSession()
const { state: overview } = useOverview()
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
  caps.value = []
}

function failed(failure: unknown) {
  clear()
  error.value =
    failure instanceof ApiFailure && failure.code === 'INVALID_REQUEST'
      ? '连接续页凭据无效、篡改或过期。请明确重新读取第一页；不会自动重启查询。'
      : '当前范围的连接记录暂不可确认。请检查当前权限与服务后重读；不可用不表示无人在线或没有记录。'
}

async function load(next = false) {
  if (busy.value || (next && !page.value?.nextCursor)) return
  const cursor = next ? page.value!.nextCursor : null
  const selectedScope = scope.value
  const current = ++generation
  clear()
  busy.value = true
  error.value = ''
  try {
    const result = await fetchMinecraftConnections(selectedScope, cursor)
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
  const selectedScope = scope.value
  selected.value = row.connectionId
  detail.value = null
  caps.value = []
  busy.value = true
  error.value = ''
  try {
    const result = await fetchMinecraftConnection(row.connectionId, selectedScope)
    if (current !== generation) return
    detail.value = result
    if (!props.viewOnly && selectedScope.kind !== 'own') {
      const catalog = await fetchAuthorizationCatalog()
      if (current === generation) caps.value = catalog.capabilities.filter(cap => cap.ownerAvailable).map(cap => cap.key)
    }
  } catch (failure) {
    if (current === generation) {
      if (detail.value && !(failure instanceof ApiFailure && (failure.status === 401 || failure.status === 403))) {
        error.value = '暂不能确认此范围的可选功能。可重新检查详情；不会启用未确认的操作。'
      } else failed(failure)
    }
  } finally {
    if (current === generation) busy.value = false
  }
}

watch(
  () => props.serverId ?? props.gatewayId,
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
watch(() => {
  const entry = overview.value?.entry
  return entry && `${entry.principalId}:${entry.relationship}:${entry.administrator}:${entry.revision}`
}, (access, before) => {
  if (!before || access === before) return
  generation++
  clear()
  busy.value = false
  error.value = ''
}, { flush: 'sync' })
watch(filter, () => {
  if (!selected.value || rows.value?.some(item => item.connectionId === selected.value)) return
  generation++
  detail.value = null
  caps.value = []
  selected.value = ''
  busy.value = false
  error.value = ''
})
onBeforeUnmount(() => {
  generation++
  clear()
})
</script>

<template>
  <section class="entry-panel" aria-labelledby="minecraft-connections-heading" :aria-busy="busy">
    <h3 id="minecraft-connections-heading">{{ serverId ? '所选服务器的Minecraft连接记录' : gatewayId ? '所选网关的 Minecraft 连接记录' : '我的Minecraft连接记录' }}</h3>
    <p>只读仍在既有保留期内、当前有权查看的已确认归属记录；不含未归属等待连接。保留记录、ENDED及最近准入允许时间均不代表在线、到达或当前所在服。没有物理关闭证据时为UNKNOWN。</p>
    <p v-if="serverId" class="mono-value">已选择服务器：{{ serverId }}。关联仅指该服仍保留的ALLOW历史，不披露其他服务器。</p>
    <button
      class="button secondary"
      :disabled="busy"
      @click="load()"
    >{{ serverId ? '读取所选服务器连接记录' : gatewayId ? '读取所选网关连接记录' : '读取本人Minecraft连接记录' }}</button>
    <template v-if="page">
      <label>按本页记录状态筛选
        <select v-model="filter">
          <option value="">全部记录状态</option>
          <option value="IDENTITY_CONFIRMED">归属已确认</option>
          <option value="ENDED">LAS LOG 已记录结束</option>
        </select>
      </label>
      <p v-if="!page.items.length">本次可读范围没有记录；这不是在线人数统计。</p>
      <p v-else-if="!rows?.length">本页没有此状态的记录。</p>
      <article v-for="row in rows" :key="row.connectionId" class="entry-confirm">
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
      <MinecraftConnectionEnd
        v-if="!viewOnly && detail.state === 'IDENTITY_CONFIRMED' && detail.physicalState === 'UNKNOWN' && (
          scope.kind === 'own' || scope.kind === 'gateway' || caps.includes('server.session.end')
        )"
        :key="`${detail.connectionId}:${detail.stateVersion}`"
        :scope="scope"
        :checked="detail"
      />
      <MinecraftConnectionSource
        v-if="!viewOnly && (scope.kind === 'server' || (scope.kind === 'gateway' && caps.includes('platform.minecraft_source.investigate')))"
        :key="detail.connectionId"
        :scope="scope"
        :connection="detail.connectionId"
      />
    </div>
    <p v-if="viewOnly">此处只读。要结束自己的游戏连接，请前往<NuxtLink to="/me/security">会话与安全</NuxtLink>。</p>
    <p v-if="busy" role="status">正在检查连接记录与可用能力。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
