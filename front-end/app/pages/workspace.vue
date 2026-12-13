<script setup lang="ts">
import { fetchEntry } from '~/utils/entry'
import type { EntryState } from '~/utils/entry'

definePageMeta({ middleware: ['session'] })
useHead({ title: '工作台 · LAS LOG' })
const session = useSession()
const state = session.state
const entry = shallowRef<EntryState | null>(null)
const checking = ref(false)
let generation = 0

async function checkEntry() {
  const current = ++generation
  entry.value = null
  checking.value = true
  try {
    const value = await fetchEntry()
    if (current === generation) entry.value = value
  } catch {
    /* A failed check is unknown,not unentered. */
  } finally {
    if (current === generation) checking.value = false
  }
}

watch(
  () => (state.value.status === 'authenticated' ? state.value.user.sub : null),
  () => {
    generation++
    entry.value = null
  },
)
onMounted(() => {
  if (state.value.status === 'authenticated') void checkEntry()
})
onBeforeUnmount(() => {
  generation++
})
const relationship = computed(() =>
  entry.value?.relationship === 'MEMBER'
    ? '平台成员'
    : entry.value?.relationship === 'VISITOR'
      ? '平台访客'
      : entry.value
        ? '尚未入站'
        : '尚未确认',
)
const shortcuts = [
  {
    to: '/servers',
    title: '我的服务器访问',
    icon: 'server',
    description: '规则、申请、续期与独立权益，集中查看。',
    tag: '参与服务器',
  },
  {
    to: '/activity',
    title: 'Minecraft 活动',
    icon: 'activity',
    description: '查看在线趋势、我的游玩时长与排行。',
    tag: '游玩统计',
  },
  {
    to: '/notifications',
    title: '站内通知',
    icon: 'bell',
    description: '读取已投递的业务通知与到期提醒。',
    tag: '消息中心',
  },
  {
    to: '/people',
    title: '人员目录',
    icon: 'users',
    description: '按 @handle 或昵称查找社区成员和访客。',
    tag: '成员可用',
  },
  {
    to: '/me/security',
    title: '会话与安全',
    icon: 'shield',
    description: '检查当前登录和近期密码认证。',
    tag: '当前浏览器',
  },
]
</script>

<template>
  <div class="dashboard-page">
    <PageHeading eyebrow="YOUR SPACE / 共同建设，从这里开始" title="工作台" description="你的身份、服务器访问和待办入口，各自清晰。">
      <template #actions>
        <span class="status-tag">LAS LOG / V1</span>
      </template>
    </PageHeading>
    <SessionPanel v-if="state.status !== 'authenticated'" return-to="/workspace" />
    <div v-else class="dashboard-grid">
      <div class="dashboard-primary">
        <WorkspaceCard title="个人信息" icon="user">
          <div class="identity-summary">
            <span class="profile-monogram">{{ state.user.username.slice(0, 1).toUpperCase() }}</span>
            <div>
              <p class="welcome-label">很高兴再次见到你</p>
              <h2 class="welcome-title">欢迎，{{ state.user.username }}</h2>
              <div class="inline-tags">
                <span class="status-tag positive">身份已确认</span>
                <span class="status-tag">{{ relationship }}</span>
                <span v-if="entry?.administrator" class="status-tag">平台管理员</span>
              </div>
            </div>
          </div>
          <dl class="identity-details">
            <dt>SSO 主体</dt>
            <dd>{{ state.user.sub }}</dd>
            <dt>平台关系</dt>
            <dd>{{ checking ? '正在确认…' : relationship }}</dd>
          </dl>
          <p class="caption">登录身份、入站关系与服务器资格独立确认。工作台展示状态，不代替每次操作的权限检查。</p>
          <div class="actions">
            <NuxtLink class="button primary" to="/me/profile">我的个人空间<AppIcon name="arrow" :size="18" />
            </NuxtLink>
            <button class="button secondary" :disabled="checking" @click="checkEntry">重新检查入站状态</button>
            <button class="button secondary" @click="session.check()">重新检查会话</button>
          </div>
        </WorkspaceCard>
        <WorkspaceCard title="常用入口" icon="cube" subtitle="从想做的事情开始，不必在一张长表单里寻找。">
          <div class="shortcut-grid">
            <NuxtLink v-for="item in shortcuts" :key="item.to" :to="item.to" class="shortcut-card">
              <AppIcon :name="item.icon" :size="26" />
              <span class="shortcut-tag">{{ item.tag }}</span>
              <h3>{{ item.title }}</h3>
              <p>{{ item.description }}</p>
              <span class="shortcut-arrow">
                <AppIcon name="arrow" :size="20" />
              </span>
            </NuxtLink>
          </div>
        </WorkspaceCard>
        <WorkspaceCard title="Minecraft 连接" icon="server">
          <div class="feature-row">
            <span class="feature-symbol">
              <AppIcon name="cube" :size="34" />
            </span>
            <div>
              <h3>从游戏中的链接确认身份</h3>
              <p>保持当前连接在线，打开游戏给出的专属链接。浏览器确认和目标服准入是两个独立步骤。</p>
              <NuxtLink class="text-link" to="/minecraft-confirm">打开连接确认页<AppIcon name="arrow" :size="18" />
              </NuxtLink>
            </div>
          </div>
        </WorkspaceCard>
      </div>
      <aside class="dashboard-secondary">
        <WorkspaceCard title="下一步" icon="check">
          <template v-if="entry?.relationship === 'UNENTERED'">
            <h3>让身份成为平台关系</h3>
            <p>你已登录，接受有效邀请后即可成为访客或成员。</p>
            <NuxtLink class="button primary" to="/onboarding">接受入站邀请</NuxtLink>
          </template>
          <template v-else-if="entry?.initialization.state === 'PENDING_INITIALIZATION'">
            <h3>完成本人资料初始化</h3>
            <p>你的平台关系已经建立；补齐资料后即可使用相应的社区功能。邀请附带权益请另查兑换回执。</p>
            <NuxtLink class="button primary" to="/me/profile">前往本人资料初始化</NuxtLink>
          </template>
          <template v-else-if="entry">
            <h3>查看你的服务器资格</h3>
            <p>先读取规则与当前状态，再明确申请、续期或查看权益。</p>
            <NuxtLink class="button primary" to="/servers">进入服务器空间</NuxtLink>
          </template>
          <template v-else>
            <h3>入站状态尚未确认</h3>
            <p>服务不可用不代表你没有成员关系。重新检查后继续。</p>
            <NuxtLink class="text-link" to="/onboarding">检查入站关系</NuxtLink>
          </template>
        </WorkspaceCard>
        <WorkspaceCard title="管理空间" icon="settings">
          <h3>{{ entry?.administrator ? '平台治理，各归其位' : '管理你负责的服务器' }}</h3>
          <p>审核、权益、封禁和配置使用独立页面；平台治理仅向当前管理员开放。</p>
          <NuxtLink class="button secondary" to="/manage/servers">打开管理空间</NuxtLink>
        </WorkspaceCard>
        <WorkspaceCard title="首次设置与恢复" icon="key">
          <p>如果你是安装操作员，使用主机确认流程初始化首位管理员，或恢复不可用的管理关系。</p>
          <NuxtLink class="text-link" to="/setup">打开设置向导<AppIcon name="arrow" :size="18" />
          </NuxtLink>
        </WorkspaceCard>
      </aside>
    </div>
  </div>
</template>
