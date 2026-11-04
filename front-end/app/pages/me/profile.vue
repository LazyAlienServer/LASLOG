<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '个人资料 · LAS LOG' })
</script>

<template>
  <PersonalArea title="个人资料" description="属于 LAS LOG 的显示名称与简介，与 SSO 登录身份分别管理。"><EntryAccess><WorkspaceCard title="我的资料" icon="user"><OwnProfilePanel /></WorkspaceCard></EntryAccess></PersonalArea>
</template>
