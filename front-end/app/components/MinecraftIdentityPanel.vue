<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchMinecraftIdentities } from '~/utils/minecraft-identities'
import type { MinecraftIdentities } from '~/utils/minecraft-identities'
import { securityLocalTime } from '~/utils/browser-sessions'

const emit = defineEmits<{ recheckCurrent: [message: string]; invalidateSibling: [] }>()
const session = useSession()
const page = shallowRef<MinecraftIdentities | null>(null)
const busy = ref(false)
const error = ref('')
const selectedOffline = ref('')
const offlineSelection = ref(0)
let generation = 0

async function load(next = false) {
  if (busy.value || (next && !page.value?.nextCursor)) return
  const cursor = next ? page.value!.nextCursor : null
  const current = ++generation
  page.value = null
  selectedOffline.value = ''
  busy.value = true
  error.value = ''
  try {
    const result = await fetchMinecraftIdentities(cursor)
    if (current === generation) page.value = result
  } catch (failure) {
    if (current !== generation) return
    emit('invalidateSibling')
    if (failure instanceof ApiFailure && failure.status === 401)
      emit('recheckCurrent', '本人身份读取时认证已失效，已清除结果并重新检查此浏览器。')
    else
      error.value =
        failure instanceof ApiFailure && failure.code === 'INVALID_REQUEST'
          ? '身份续页凭据无效或过期，请明确重新读取第一页；不会自动续页。'
          : '本人Minecraft绑定与账号状态暂不可确认。未知或不可用不代表账号正常，也不代表没有绑定；请检查当前权限与服务后重读。'
  } finally {
    if (current === generation) busy.value = false
  }
}

function invalidateFromRelease() {
  generation++
  page.value = null
  busy.value = false
  error.value = ''
  emit('invalidateSibling')
}

watch(
  () => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null),
  () => {
    generation++
    page.value = null
    selectedOffline.value = ''
    error.value = ''
    busy.value = false
  },
  { flush: 'sync' },
)
onBeforeUnmount(() => {
  generation++
  page.value = null
  selectedOffline.value = ''
})
</script>

<template>
  <section class="entry-panel" aria-labelledby="minecraft-identities-heading" :aria-busy="busy">
    <h3 id="minecraft-identities-heading">我的Minecraft绑定与账号状态</h3>
    <p>只显示本人当前有效的身份绑定，不列已释放历史。PREMIUM与OFFLINE为独立身份；绑定不代表在线、服务器白名单或当前入服许可。离线身份每次新连接仍须本人确认。</p>
    <button class="button secondary" :disabled="busy" @click="load()">读取本人Minecraft绑定与账号状态</button>
    <template v-if="page">
      <div class="notice">
        <p>本次授权检查：SSO服务访问允许 · LASLOG平台访问正常 · {{ page.account.relationship === 'MEMBER' ? '正式成员' : '平台访客' }}。这是本次读取时状态，不是持续有效的准入许可。</p>
        <p>
          <time :datetime="page.observedAt">{{ securityLocalTime(page.observedAt) }}</time> · UTC {{ page.observedAt }}</p>
      </div>
      <p v-if="!page.items.length">本页没有本人当前有效的Minecraft绑定。这是已确认的空页，不是连接在线状态。</p>
      <article v-for="row in page.items" :key="`${row.mode}:${row.identityUuid}`" class="entry-confirm">
        <h4>{{ row.mode === 'PREMIUM' ? 'PREMIUM · 正版身份' : 'OFFLINE · 离线身份' }}</h4>
        <p class="mono-value">Minecraft UUID：{{ row.identityUuid }}</p>
        <p>绑定时间：{{ securityLocalTime(row.linkedAt) }} · UTC {{ row.linkedAt }}</p>
        <p>名称未提供；不通过外部资料或连接提示推断身份名称。</p>
        <button
          v-if="row.mode === 'OFFLINE'"
          class="button secondary"
          :disabled="busy"
          @click="selectedOffline = row.identityUuid; offlineSelection++"
        >选择管理离线身份 {{ row.identityUuid }}</button>
      </article>
      <button
        v-if="page.nextCursor"
        class="button secondary"
        :disabled="busy"
        @click="load(true)"
      >读取下一页本人Minecraft绑定</button>
      <p v-else>当前绑定已到本次查询末页，无全量计数。</p>
    </template>
    <OfflineIdentityManagementPanel
      v-if="selectedOffline"
      :key="`${selectedOffline}:${offlineSelection}`"
      :identity-uuid="selectedOffline"
      @invalidate-sibling="invalidateFromRelease"
      @recheck-current="emit('recheckCurrent', $event)"
    />
    <p>此处仅支持另读详情后明确解除 OFFLINE 绑定。不管理 PREMIUM 绑定、SSO 会话或游戏连接；服务器资格请在对应服务器中检查。</p>
    <p v-if="busy" role="status">正在读取本人绑定与本次账号状态。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
