<script setup lang="ts">
definePageMeta({ middleware: ['session'], keepSessionView: true })
useHead({ title: '投票管理 · LAS LOG' })
</script>

<template>
  <BulletinManagement domain="polls" />
</template>
