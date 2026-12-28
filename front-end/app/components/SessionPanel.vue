<script setup lang="ts">
import { loginHref, safeReturnTo } from '~/utils/navigation'
defineProps<{ returnTo?: string }>()
const session = useSession()
const state = session.state
const persistLogin = ref(true)
</script>

<template>
  <section class="session-panel" aria-labelledby="session-title" :aria-busy="state.status === 'checking'">
    <div class="section-label">当前浏览器</div>
    <div aria-live="polite" aria-atomic="true">
      <template v-if="state.status === 'unknown' || state.status === 'checking'">
        <h2 id="session-title">正在检查会话</h2>
        <p>正在向 LAS LOG 确认当前浏览器的登录状态。</p>
        <div class="loading-line" aria-hidden="true" />
      </template>
      <template v-else-if="state.status === 'unavailable'">
        <span class="status-tag warning">会话暂不可用</span>
        <h2 id="session-title">暂时无法确认登录状态</h2>
        <p>会话服务未就绪或请求失败。请稍后重试。</p>
        <p v-if="state.error.status" class="technical-note">HTTP {{ state.error.status }}<span v-if="state.error.code"> · {{ state.error.code }}</span>
        </p>
      </template>
      <template v-else-if="state.status === 'expired'">
        <span class="status-tag warning">会话已过期</span>
        <h2 id="session-title">当前登录已失效</h2>
        <p>请使用 SSO 重新登录以建立新的本地会话。</p>
        <p v-if="state.error.status" class="technical-note">HTTP {{ state.error.status }}<span v-if="state.error.code"> · {{ state.error.code }}</span>
        </p>
      </template>
      <template v-else-if="state.status === 'anonymous'">
        <span class="status-tag">未登录</span>
        <h2 id="session-title">从你的 SSO 账号开始</h2>
        <p>继续后会跳转至 SSO 完成登录，再返回 LAS LOG。</p>
      </template>
      <template v-else-if="state.status === 'authenticated'">
        <span class="status-tag positive">身份已确认</span>
        <h2 id="session-title">你好，{{ state.user.username }}</h2>
        <p>当前浏览器已登录。成员资格与具体操作权限由 LAS LOG 分别确认。</p>
      </template>
    </div>
    <label
      v-if="state.status === 'anonymous' || state.status === 'expired'"
      class="checkbox-label persist-login-option"
    >
      <input v-model="persistLogin" type="checkbox" />
      <span>在此浏览器保持登录（最多至当前会话期限；公用设备请取消勾选或及时退出）</span>
    </label>
    <div class="actions">
      <a
        v-if="state.status === 'anonymous' || state.status === 'expired'"
        class="button primary"
        :href="loginHref(returnTo, persistLogin)"
      >使用 SSO 登录 <span aria-hidden="true">↗</span>
      </a>
      <NuxtLink v-else-if="state.status === 'authenticated'" class="button primary" :to="safeReturnTo(returnTo)">{{ safeReturnTo(returnTo) === '/workspace' ? '进入工作台' : '继续访问' }} <span aria-hidden="true">→</span>
      </NuxtLink>
      <button
        v-else
        class="button"
        :class="state.status === 'checking' ? 'secondary' : 'primary'"
        :disabled="state.status === 'checking'"
        @click="session.check()"
      >重新检查</button>
      <button
        v-if="state.status === 'anonymous' || state.status === 'expired' || state.status === 'authenticated'"
        class="button secondary"
        @click="session.check()"
      >刷新会话</button>
    </div>
    <LogoutActions v-if="state.status === 'authenticated'" />
    <p class="caption">账号与密码由 SSO 管理。此页面不收集密码。</p>
  </section>
</template>

<style scoped>
/* Keep the foreground and surface paired when the theme changes. */
.button.secondary {
  color: var(--color-primary-hover);
  background: var(--color-soft);
  transition: none;
}

.button.secondary:disabled {
  opacity: 1;
  color: var(--color-muted);
}

.button.secondary:hover:not(:disabled) { background: var(--color-soft-hover); }
</style>
