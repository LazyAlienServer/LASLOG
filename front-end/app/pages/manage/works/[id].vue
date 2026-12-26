<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '作品治理详情 · LAS LOG' })
</script>

<template>
  <PlatformGovernanceRoute kind="works" />
</template>
