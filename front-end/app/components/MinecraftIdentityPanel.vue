<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { chooseMinecraftDefault, fetchMinecraftIdentities } from '~/utils/minecraft-identities'
import type { MinecraftIdentities, MinecraftIdentity } from '~/utils/minecraft-identities'
import { bindingObservationTime, gameDuration } from '~/utils/profile-activity'

const emit = defineEmits<{ recheckCurrent: [message: string]; invalidateSibling: [] }>()
const session = useSession()
const page = shallowRef<MinecraftIdentities | null>(null)
const busy = ref(false)
const error = ref('')
const defaultSaved = ref(false)
const savingDefault = ref(false)
const selectedOffline = ref('')
const offlineSelection = ref(0)
const rowDescription = useId()
const selectedPremium = shallowRef<MinecraftIdentity | null>(null)
const premiumLocked = ref(false)
const readButton = useTemplateRef<HTMLButtonElement>('readButton')
let premiumOpener: HTMLElement | null = null
let generation = 0

function clearPremium() {
  selectedPremium.value = null
  premiumLocked.value = false
  premiumOpener = null
}

function selectPremium(row: MinecraftIdentity, event: MouseEvent) {
  if (busy.value || savingDefault.value || premiumLocked.value) return
  selectedOffline.value = ''
  premiumOpener = event.currentTarget instanceof HTMLElement ? event.currentTarget : null
  selectedPremium.value = row
}

async function closePremium() {
  const opener = premiumOpener
  clearPremium()
  await nextTick()
  if (opener?.isConnected) opener.focus()
  else readButton.value?.focus()
}

async function load(next = false, afterDefaultSaved = false) {
  if (busy.value || savingDefault.value || premiumLocked.value || (next && !page.value?.nextCursor)) return
  const cursor = next ? page.value!.nextCursor : null
  const current = ++generation
  page.value = null
  selectedOffline.value = ''
  clearPremium()
  busy.value = true
  error.value = ''
  defaultSaved.value = afterDefaultSaved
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

async function setDefault(row: MinecraftIdentity) {
  if (busy.value || savingDefault.value || premiumLocked.value || row.defaultDisplay) return
  const current = ++generation
  const subject = session.state.value.status === 'authenticated' ? session.state.value.user.sub : null
  const stillCurrent = () => current === generation && session.state.value.status === 'authenticated' && session.state.value.user.sub === subject
  savingDefault.value = true
  selectedOffline.value = ''
  clearPremium()
  error.value = ''
  defaultSaved.value = false
  try {
    await chooseMinecraftDefault(row.linkRef, stillCurrent)
    if (!stillCurrent()) return
    savingDefault.value = false
    await load(false, true)
  } catch (failure) {
    if (!stillCurrent()) return
    savingDefault.value = false
    page.value = null
    if (failure instanceof ApiFailure && failure.status === 401) {
      emit('recheckCurrent', '登录已失效，未自动重试默认账号变更。')
      return
    }
    error.value = failure instanceof ApiFailure && failure.status === 409
      ? '此绑定已不可选，请重新读取当前绑定后再选择。'
      : '未能确认默认账号是否保存。请重新读取当前绑定，不会自动重试。'
  }
}

function invalidateFromRelease() {
  generation++
  page.value = null
  busy.value = false
  savingDefault.value = false
  error.value = ''
  defaultSaved.value = false
  emit('invalidateSibling')
}

watch(
  () => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null),
  () => {
    generation++
    page.value = null
    selectedOffline.value = ''
    clearPremium()
    error.value = ''
    defaultSaved.value = false
    busy.value = false
    savingDefault.value = false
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
  <section class="entry-panel" aria-labelledby="minecraft-identities-heading" :aria-busy="busy || savingDefault">
    <h3 id="minecraft-identities-heading">我的Minecraft绑定与账号状态</h3>
    <p>只显示本人当前有效的身份绑定，不列已释放历史。PREMIUM与OFFLINE为独立身份；绑定不代表在线、服务器白名单或当前入服许可。离线身份每次新连接仍须本人确认。</p>
    <button ref="readButton" class="button secondary" :disabled="busy || savingDefault || premiumLocked" @click="load()">读取本人Minecraft绑定与账号状态</button>
    <template v-if="page">
      <div class="notice">
        <p>本次授权检查：SSO服务访问允许 · LASLOG平台访问正常 · {{ page.account.relationship === 'MEMBER' ? '正式成员' : '平台访客' }}。这是本次读取时状态，不是持续有效的准入许可。</p>
        <p>
          <ProtectedLocalTime :instant="page.observedAt" /> · UTC {{ page.observedAt }}
        </p>
      </div>
      <p v-if="!page.items.length">本页没有本人当前有效的Minecraft绑定。这是已确认的空页，不是连接在线状态。</p>
      <article v-for="(row, index) in page.items" :key="row.linkRef" class="entry-confirm">
        <h4>{{ row.gameName ?? (row.mode === 'PREMIUM' ? '正版身份' : '离线身份') }}</h4>
        <p>{{ row.mode === 'PREMIUM' ? 'PREMIUM · 正版身份' : 'OFFLINE · 离线身份' }}<template v-if="row.defaultDisplay"> · 当前默认展示</template></p>
        <p :id="`${rowDescription}-${index}`" class="mono-value">Minecraft UUID：{{ row.identityUuid }}</p>
        <p>绑定时间：<ProtectedLocalTime :instant="row.linkedAt" /> · UTC {{ row.linkedAt }}</p>
        <p v-if="row.playtimeSeconds !== undefined">本次绑定游玩时长：{{ gameDuration(row.playtimeSeconds) }}</p>
        <p v-if="row.lastObservedAt">最后游戏观测：{{ bindingObservationTime(row.lastObservedAt, page.observedAt) }}</p>
        <p v-if="row.playtimeSeconds === undefined && !row.lastObservedAt">本次绑定暂无游戏活动记录。</p>
        <button v-if="!row.defaultDisplay" class="button secondary" :aria-describedby="`${rowDescription}-${index}`" :disabled="busy || savingDefault || premiumLocked" @click="setDefault(row)">
          {{ row.gameName ? `将 ${row.gameName} 设为默认展示` : '设为默认展示' }}
        </button>
        <button
          v-if="row.mode === 'OFFLINE'"
          class="button secondary"
          :aria-describedby="`${rowDescription}-${index}`"
          :disabled="busy || savingDefault || premiumLocked"
          @click="clearPremium(); selectedOffline = row.identityUuid; offlineSelection++"
        >选择管理离线身份</button>
        <button
          v-else
          class="button secondary"
          :aria-describedby="`${rowDescription}-${index}`"
          :disabled="busy || savingDefault || premiumLocked || selectedPremium?.linkRef === row.linkRef"
          @click="selectPremium(row, $event)"
        >解绑正版身份{{ row.gameName ? ` ${row.gameName}` : '' }}</button>
      </article>
      <button
        v-if="page.nextCursor"
        class="button secondary"
        :disabled="busy || savingDefault || premiumLocked"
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
    <PremiumIdentityManagementPanel
      v-if="selectedPremium"
      :key="selectedPremium.linkRef"
      :selected="selectedPremium"
      @close="closePremium"
      @lock="premiumLocked = $event"
      @invalidate-sibling="invalidateFromRelease"
    />
    <p>默认账号仅用于展示，不改变认证、白名单或入服资格。解绑需单独读取所选身份详情并确认。</p>
    <p v-if="savingDefault" role="status">正在保存默认展示账号…</p>
    <p v-else-if="busy" role="status">正在读取本人绑定与本次账号状态。</p>
    <p v-else-if="defaultSaved && page" role="status">默认展示账号已保存。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
