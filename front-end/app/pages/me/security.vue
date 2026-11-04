<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '会话与安全 · LAS LOG' })
const session = useSession()
</script>

<template>
  <PersonalArea title="会话与安全" description="检查当前浏览器。密码只在 SSO 输入，近期认证不会自动执行业务操作。"><div class="content-two-columns"><WorkspaceCard title="安全验证" icon="shield"><RecentPasswordPanel return-to="/me/security" /></WorkspaceCard><WorkspaceCard title="当前登录" icon="user"><template v-if="session.state.value.status === 'authenticated'"><h3>{{ session.state.value.user.username }}</h3><p class="mono-value">{{ session.state.value.user.sub }}</p></template><p>本地退出只结束此浏览器；退出 SSO 会话会前往 SSO。</p><LogoutActions /></WorkspaceCard></div></PersonalArea>
</template>
