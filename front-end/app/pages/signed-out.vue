<script setup lang="ts">
useHead({ title: '会话检查 · LAS LOG' })
const session = useSession()
onMounted(() => {
  session.reset()
  void session.check()
})
</script>

<template>
  <div class="focused-page">
    <div class="page-intro"><p class="eyebrow">返回 LAS LOG</p><h1>确认当前会话</h1><p>以服务端状态为准，确认此浏览器是否仍处于登录状态。</p></div>
    <SessionPanel />
    <NuxtLink class="text-link" to="/">返回概览 <span aria-hidden="true">→</span></NuxtLink>
  </div>
</template>
