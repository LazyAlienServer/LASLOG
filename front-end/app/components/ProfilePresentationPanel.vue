<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchProfilePresentation } from '~/utils/people'
import type { ProfilePresentation } from '~/utils/people'
import { personName } from '~/utils/known-principals'
import { gameDuration, profileActivityTime } from '~/utils/profile-activity'

const props = defineProps<{ target: string }>()
const showWorks = ref(useWorkCatalogueReturn().returning())
const viewer = useSession()
const principal = computed(() => viewer.state.value.status === 'authenticated' ? viewer.state.value.user.sub : null)
const profile = shallowRef<ProfilePresentation | null>(null)
const busy = ref(false)
const error = ref('')
let generation = 0

async function load() {
  const current = ++generation
  profile.value = null
  busy.value = true
  error.value = ''
  try {
    const result = await fetchProfilePresentation(props.target)
    if (current === generation) profile.value = result
  } catch (failure) {
    if (current !== generation) return
    const status = failure instanceof ApiFailure ? failure.status : null
    error.value =
      status === 404
        ? '此资料不可查看，或链接已失效。'
        : status === 403
          ? '当前账号没有查看社区资料的权限。'
          : status === 401
            ? '请重新登录后查看资料。'
            : '资料服务暂时不可用，请稍后重试。'
  } finally {
    if (current === generation) busy.value = false
  }
}

function reset() {
  generation++
  profile.value = null
  busy.value = false
  error.value = ''
}

function accessLost() {
  reset()
  error.value = '资料或查看权限已变化，请重新检查资料。'
}

const session = useSession()
watch(() => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null), reset, {
  flush: 'sync',
})
onMounted(load)
onBeforeUnmount(reset)
</script>

<template>
  <div class="entry-panel" :aria-busy="busy">
    <p v-if="busy" role="status">正在检查展示范围…</p>
    <template v-else-if="profile">
      <ProfileAvatar :target="profile.principalId" :saved="profile.hasAvatar" @access-lost="accessLost" />
      <h3 class="profile-text">{{ personName(profile) }}</h3>
      <p>
        <template v-if="profile.displayName">@{{ profile.handle }} · </template>{{ profile.relationship === 'MEMBER' ? '成员' : '访客' }}<template v-if="profile.administrator"> · 平台管理员</template>
      </p>
      <p class="profile-text">{{ profile.bio ?? '未设置简介' }}</p>
      <p v-if="profile.qq">QQ：{{ profile.qq }}</p>
      <nav class="profile-links" aria-label="个人资料链接">
        <NuxtLink class="text-link" :to="`/profiles/@${profile.handle}`">分享 @{{ profile.handle }} 链接</NuxtLink>
        <NuxtLink class="text-link" :to="`/profiles/${profile.principalId}`">固定资料链接</NuxtLink>
      </nav>
      <dl v-if="profile.activity" class="profile-facts">
        <div v-if="profile.activity.defaultGameName"><dt>默认 Minecraft 账号</dt><dd>{{ profile.activity.defaultGameName }}</dd></div>
        <div v-if="profile.activity.playtimeSeconds !== undefined"><dt>累计游玩时长</dt><dd>{{ gameDuration(profile.activity.playtimeSeconds) }}</dd></div>
        <div v-if="profile.activity.lastActive"><dt>最近活跃</dt><dd>{{ profileActivityTime(profile.activity.lastActive) }}</dd></div>
      </dl>
      <section v-if="profile.minecraftAccounts?.length" class="profile-overview" aria-labelledby="profile-minecraft">
        <h3 id="profile-minecraft">概览 · Minecraft</h3>
        <ul>
          <li v-for="(account, index) in profile.minecraftAccounts" :key="index">
            <strong>{{ account.gameName ?? (account.mode === 'PREMIUM' ? '正版身份' : '离线身份') }}</strong>
            <span v-if="account.gameName"> · {{ account.mode === 'PREMIUM' ? '正版' : '离线' }}</span>
            <span v-if="account.defaultDisplay"> · 默认</span>
            <dl class="profile-facts">
              <div v-if="account.playtimeSeconds !== undefined"><dt>本次绑定游玩时长</dt><dd>{{ gameDuration(account.playtimeSeconds) }}</dd></div>
              <div v-if="account.lastObserved"><dt>最后游戏观测</dt><dd>{{ profileActivityTime(account.lastObserved) }}</dd></div>
              <div v-if="account.playtimeSeconds === undefined && !account.lastObserved"><dt>游戏活动</dt><dd>暂无记录</dd></div>
            </dl>
          </li>
        </ul>
      </section>
      <button class="button secondary" type="button" :aria-expanded="showWorks" @click="showWorks = !showWorks">{{ showWorks ? '收起创作作品' : '查看创作作品' }}</button>
      <WorkLibrary v-if="showWorks" :person="profile.principalId" :principal="principal" member />
    </template>
    <p v-else-if="error" role="alert">{{ error }}</p>
    <button class="button secondary" :disabled="busy" @click="load">重新检查资料</button>
  </div>
</template>

<style scoped>
.profile-text {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.profile-links,
.profile-facts {
  display: flex;
  flex-wrap: wrap;
  gap: .6rem 1.4rem;
}

.profile-facts dd {
  margin: 0;
  font-weight: 600;
}

.profile-overview ul {
  display: grid;
  padding: 0;
  gap: .75rem;
  list-style: none;
}
</style>
