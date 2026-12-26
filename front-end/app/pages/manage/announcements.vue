<script setup lang="ts">
definePageMeta({ middleware: ['session'], keepSessionView: true })
useHead({ title: '公告管理 · LAS LOG' })
</script>

<template>
  <BulletinManagement domain="announcements" />
</template>
