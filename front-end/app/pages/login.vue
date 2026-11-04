<script setup lang="ts">
import { safeReturnTo } from '~/utils/navigation'
useHead({ title: '会话 · LAS LOG' })
const route = useRoute()
const returnTo = computed(() => safeReturnTo(route.query.returnTo))
const session = useSession()
onMounted(() => { void session.check() })
</script>

<template>
  <div class="auth-page">
    <div class="auth-art" aria-hidden="true"><span class="auth-art-brand">LAS / LOG</span><div class="block-world"><i /><i /><i /><i /><i /></div><p>每一个世界，<br />都有共同建设的人。</p><span class="auth-art-note">BUILD TOGETHER. CONNECT WITH TRUST.</span></div>
    <div class="auth-content"><div class="page-intro"><p class="eyebrow">WELCOME BACK / 欢迎回来</p><h1>继续你的协作</h1><p>使用 SSO 账号登录 LAS LOG。</p></div><SessionPanel :return-to="returnTo" /><NuxtLink class="text-link" to="/">返回概览<AppIcon name="arrow" :size="18" /></NuxtLink></div>
  </div>
</template>
