<script setup lang="ts">
useHead({ title: '概览 · LAS LOG' })
const session = useSession()
onMounted(() => { void session.check() })
const areas = [
  { number: '01', title: '身份与访问', text: '从 SSO 身份开始，明确接受平台邀请。', to: '/onboarding', action: '进入个人空间' },
  { number: '02', title: '服务器与连接', text: '查看规则、申请与独立权益，确认你的游戏连接。', to: '/servers', action: '浏览服务器' },
  { number: '03', title: '管理与治理', text: '让审核、授权和执行结果保持清晰。', to: '/manage/servers', action: '打开管理空间' },
]
</script>

<template>
  <div class="overview">
    <div class="hero-grid">
      <section class="hero" aria-labelledby="page-title">
        <p class="eyebrow"><span class="small-line" />一起建设，有序协作</p>
        <h1 id="page-title">让每一次连接，<br />成为共同的<span>进展。</span></h1>
        <p class="hero-copy">LAS LOG 将社区身份、服务器访问与项目协作连接起来。<br class="desktop-break" />从一个可信的身份，进入共同建设的空间。</p>
        <NuxtLink class="text-link" to="/workspace">前往工作台 <span aria-hidden="true">→</span></NuxtLink>
        <div class="hero-note"><span class="note-mark" aria-hidden="true">L</span><span>统一身份 · 独立授权 · 清晰协作</span></div>
      </section>
      <SessionPanel return-to="/workspace" />
    </div>
    <section class="areas" aria-labelledby="areas-title">
      <div class="section-heading"><h2 id="areas-title">一个空间，连接共同的事</h2><span>已接入的业务入口</span></div>
      <div class="area-grid">
        <article v-for="area in areas" :key="area.number" class="area-card">
          <span class="area-number">{{ area.number }}</span>
          <h3>{{ area.title }}</h3><p>{{ area.text }}</p>
          <NuxtLink class="text-link" :to="area.to">{{ area.action }}<AppIcon name="arrow" :size="18" /></NuxtLink>
        </article>
      </div>
    </section>
  </div>
</template>
