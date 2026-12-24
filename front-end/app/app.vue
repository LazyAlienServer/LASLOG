<script setup lang="ts">
import { discoveryNavigation } from '~/utils/workspace-navigation'

const route = useRoute()
const isPortal = computed(() => ['/', '/login', '/signed-out', '/onboarding'].includes(route.path))
useHead(() => ({
  meta: [
    {
      name: 'referrer',
      content: route.path === '/minecraft-confirm' ? 'no-referrer' : 'strict-origin-when-cross-origin',
    },
  ],
}))
const main = useTemplateRef('main')
const session = useSession()
const { refresh, reset } = useOverview()
const account = computed(() => session.state.value.status === 'authenticated' ? session.state.value.user.sub : null)

const explore = useTemplateRef('explore')
const exploreTrigger = useTemplateRef('exploreTrigger')
function closeExplore() {
  if (explore.value) explore.value.open = false
  exploreTrigger.value?.focus()
}
watch([account, () => route.path], () => {
  if (explore.value) explore.value.open = false
  if (!account.value) reset()
  else if (!isPortal.value) void refresh()
}, { immediate: true })
function onVisibilityChange() {
  if (!document.hidden && account.value && !isPortal.value) {
    void refresh({ background: route.path === '/workspace' || route.path === '/activity' })
  }
}
onMounted(() => document.addEventListener('visibilitychange', onVisibilityChange))
onBeforeUnmount(() => document.removeEventListener('visibilitychange', onVisibilityChange))

watch(
  () => route.path,
  async () => {
    await nextTick()
    main.value?.focus()
  },
)
</script>

<template>
  <NuxtRouteAnnouncer />
  <a class="skip-link" href="#main-content">跳到主要内容</a>
  <div :class="isPortal ? 'portal-shell' : 'site-shell'">
    <header v-if="!isPortal" class="site-header">
      <NuxtLink class="brand" to="/" aria-label="LAS LOG 首页">
        <svg viewBox="0 0 40 40" aria-hidden="true">
          <rect width="40" height="40" rx="10" fill="currentColor" />
          <path d="M12 10v20h18v-5H17V10z" fill="white" />
          <path d="M23 10h7v7h-7z" fill="#a7f3d0" />
        </svg>
        <span>LAS <strong>LOG</strong>
        </span>
      </NuxtLink>
      <div class="header-context">
        <InboxBadge />
        <details ref="explore" class="nav-directory" @keydown.esc="closeExplore">
          <summary ref="exploreTrigger" aria-label="探索"><AppIcon name="globe" :size="18" /><span class="explore-label">探索</span></summary>
          <nav aria-label="探索社区">
            <NuxtLink v-for="link in discoveryNavigation" :key="link.path" :to="link.path" @click="closeExplore">
              <AppIcon :name="link.icon" :size="18" />{{ link.label }}
            </NuxtLink>
          </nav>
        </details>
        <NuxtLink
          class="header-account"
          :aria-label="account ? `会话与安全：${session.state.value.status === 'authenticated' ? session.state.value.user.username : ''}` : 'SSO 登录'"
          :to="session.state.value.status === 'authenticated' ? '/me/security' : '/login'"
        >
          <span class="avatar-small">
            <AppIcon name="user" :size="18" />
          </span>
          <span>{{ session.state.value.status === 'authenticated' ? session.state.value.user.username : 'SSO 登录' }}</span>
        </NuxtLink>
      </div>
    </header>
    <main id="main-content" ref="main" tabindex="-1">
      <NuxtPage />
    </main>
    <footer v-if="!isPortal" class="site-footer">
      <span>LAS LOG · 社区协作空间</span>
      <span>统一身份 · 独立授权 · 清晰协作</span>
    </footer>
    <WorkspaceDock v-if="account && !isPortal" />
  </div>
</template>

<style scoped>


.nav-directory { position: relative; }

.nav-directory summary, .nav-directory a {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 44px;
  padding: 8px 12px;
  font-weight: 500;
  border-radius: 12px;
  color: var(--color-primary-hover);
}

.nav-directory summary {
  cursor: pointer;
  list-style: none;
}
.nav-directory summary::-webkit-details-marker { display: none; }
.nav-directory a:hover, .nav-directory[open] summary { background: var(--color-soft); }

.nav-directory nav {
  display: grid;
  position: absolute;
  top: calc(100% + 8px);
  right: 0;
  z-index: 60;
  width: 180px;
  max-height: 64dvh;
  overflow-y: auto;
  background: white;
  border: 1px solid var(--color-border);
  border-radius: 16px;
  padding: 6px;
  box-shadow: 0 16px 50px #3931551a;
}

@media (width <= 680px) {
  .nav-directory nav { right: -32px; }

  .nav-directory summary {
    font-size: 13px;
    padding: 6px;
  }
  .header-context { gap: 5px; }
  .header-account > span:last-child { display: none; }

}

@media (width <= 360px) {
  .nav-directory summary {
    justify-content: center;
    width: 44px;
  }

  .explore-label { display: none; }
}
</style>
