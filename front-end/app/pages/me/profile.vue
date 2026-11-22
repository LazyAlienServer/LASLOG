<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '个人资料 · LAS LOG' })
</script>

<template>
  <PersonalArea title="个人资料" description="管理 LAS LOG 的展示资料与私人联系方式，不会修改 SSO 登录身份。"><EntryAccess><WorkspaceCard title="我的资料" icon="user"><OwnProfilePanel /></WorkspaceCard></EntryAccess></PersonalArea>
</template>
