<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '项目治理详情 · LAS LOG' })
</script>

<template>
  <PlatformGovernanceRoute kind="projects" />
</template>
