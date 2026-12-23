<script setup lang="ts">
useHead({ title: '会话检查 · LAS LOG' })
const session = useSession()
onMounted(() => {
  session.reset()
  void session.check()
})
</script>

<template>
  <AccessFrame>
    <h1>确认当前会话</h1>
    <SessionPanel />
  </AccessFrame>
</template>
