<script setup lang="ts">
import type { BrowserSessionEndCommand } from '~/utils/browser-sessions'

definePageMeta({ middleware: ['session'] })
useHead({ title: '会话与安全 · LAS LOG' })
const session = useSession()
const sessionNotice = ref('')
const browserSnapshot = ref(0)
const identitySnapshot = ref(0)
const recovery = useBrowserCommandRecovery<BrowserSessionEndCommand>()

function invalidateBrowser() {
  recovery.clear()
  browserSnapshot.value++
}

let live = true
onBeforeUnmount(() => {
  live = false
})

async function recheckCurrent(message: string) {
  sessionNotice.value = message
  session.reset()
  const state = await session.check()
  if (!live) return
  sessionNotice.value =
    state.status === 'anonymous'
      ? '当前浏览器已无可用 LASLOG 登录。这不证明原结束命令成败，也不表示 SSO 会话或远端令牌已全部撤销。'
      : state.status === 'authenticated'
        ? '已重新检查：当前浏览器仍有可用 LASLOG 登录。请明确重新读取清单，不会自动重发结束命令。'
        : '当前浏览器状态仍无法确认，请检查会话服务后明确重读；不会自动重试结束命令。'
}
</script>

<template>
  <div>
    <p v-if="sessionNotice" role="status" class="notice">{{ sessionNotice }}</p>
    <PersonalArea title="会话与安全" description="检查本人 LASLOG 本地登录和 Minecraft 绑定。密码只在 SSO 输入，页面不会自动执行业务命令。">
      <div class="stack-cards">
        <div class="content-two-columns">
          <WorkspaceCard title="安全验证" icon="shield">
            <RecentPasswordPanel return-to="/me/security" />
          </WorkspaceCard>
          <WorkspaceCard title="当前登录" icon="user">
            <template v-if="session.state.value.status === 'authenticated'">
              <h3>{{ session.state.value.user.username }}</h3>
              <p class="mono-value">{{ session.state.value.user.sub }}</p>
            </template>
            <p>本地退出只结束此浏览器；退出 SSO 会话会前往 SSO，不等于结束已建立的 Minecraft 连接。</p>
            <LogoutActions />
          </WorkspaceCard>
        </div>
        <WorkspaceCard title="本人浏览器登录清单" icon="shield">
          <SessionManagementPanel
            :key="browserSnapshot"
            :recovery="recovery"
            @recheck-current="recheckCurrent"
            @invalidate-sibling="identitySnapshot++"
          />
        </WorkspaceCard>
        <WorkspaceCard title="本人游戏身份" icon="user">
          <MinecraftIdentityPanel
            :key="identitySnapshot"
            @recheck-current="recheckCurrent"
            @invalidate-sibling="invalidateBrowser"
          />
          <MinecraftConnectionPanel :key="`connections:${identitySnapshot}`" />
        </WorkspaceCard>
      </div>
    </PersonalArea>
  </div>
</template>
