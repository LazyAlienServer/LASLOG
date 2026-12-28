<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '入站与邀请 · LAS LOG' })
</script>

<template>
  <SessionBoundary return-to="/onboarding">
    <EntryPanel />
  </SessionBoundary>
</template>
