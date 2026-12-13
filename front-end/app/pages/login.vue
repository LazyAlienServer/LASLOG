<script setup lang="ts">
import { parseAuthFailure, safeReturnTo } from '~/utils/navigation'
useHead({ title: '会话 · LAS LOG' })
const route = useRoute()
const returnTo = computed(() => safeReturnTo(route.query.returnTo))
const authFailure = computed(() => parseAuthFailure(route.query.authError, route.query.requestId))
const failureCopy = computed(() => {
  if (!authFailure.value) return null
  if (authFailure.value.reason === 'unavailable') {
    return { tag: '服务暂不可用', title: '登录服务暂时不可用', detail: '身份认证依赖暂时无法完成本次登录。请稍后重新点击下方按钮发起登录。' }
  }
  if (authFailure.value.reason === 'denied') {
    return { tag: '访问被拒绝', title: '当前账号无法登录 LAS LOG', detail: '你的账号当前未被允许进入本服务。如有疑问请联系管理员。' }
  }
  return { tag: '登录未完成', title: '上次登录未能完成', detail: '本次认证回调无效、已过期或已被其他登录覆盖。请点击下方按钮重新发起一次新的 SSO 登录。' }
})
const session = useSession()
onMounted(() => { void session.check() })
</script>

<template>
  <div class="auth-page">
    <div class="auth-art" aria-hidden="true">
      <span class="auth-art-brand">LAS / LOG</span>
      <div class="block-world">
        <i />
        <i />
        <i />
        <i />
        <i />
      </div>
      <p>每一个世界，<br />都有共同建设的人。</p>
      <span class="auth-art-note">BUILD TOGETHER. CONNECT WITH TRUST.</span>
    </div>
    <div class="auth-content">
      <div class="page-intro">
        <p class="eyebrow">WELCOME BACK / 欢迎回来</p>
        <h1>继续你的协作</h1>
        <p>使用 SSO 账号登录 LAS LOG。</p>
      </div>
      <section v-if="failureCopy" class="auth-failure-banner" role="alert" aria-live="assertive">
        <span class="status-tag warning">{{ failureCopy.tag }}</span>
        <h2>{{ failureCopy.title }}</h2>
        <p>{{ failureCopy.detail }}</p>
        <p v-if="authFailure?.requestId" class="technical-note">请求编号 · {{ authFailure.requestId }}</p>
      </section>
      <SessionPanel :return-to="returnTo" />
      <NuxtLink class="text-link" to="/">返回概览<AppIcon name="arrow" :size="18" />
      </NuxtLink>
    </div>
  </div>
</template>
