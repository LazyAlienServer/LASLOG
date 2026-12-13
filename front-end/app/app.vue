<script setup lang="ts">
import { workspaceNavigation } from '~/utils/workspace-navigation'

const route = useRoute()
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
const active = (path: string) =>
  path === '/me/profile'
    ? route.path.startsWith('/me/') || route.path === '/onboarding'
    : path === '/manage/servers'
      ? route.path.startsWith('/manage/') || route.path.startsWith('/admin/')
      : route.path === path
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
  <div class="site-shell">
    <header class="site-header">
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
        <span class="header-environment">社区协作空间</span>
        <NuxtLink
          class="header-account"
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
    <footer class="site-footer">
      <span>LAS LOG · 社区协作空间</span>
      <span>统一身份 · 独立授权 · 清晰协作</span>
    </footer>
    <nav class="floating-navigation" aria-label="主要导航">
      <NuxtLink
        v-for="item in workspaceNavigation"
        :key="item.path"
        :to="item.path"
        :class="{ 'is-active': active(item.path) }"
        :aria-current="active(item.path) ? 'page' : undefined"
      >
        <AppIcon :name="item.icon" />
        <span>{{ item.label }}</span>
      </NuxtLink>
    </nav>
  </div>
</template>
