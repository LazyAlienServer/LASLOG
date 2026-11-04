<script setup lang="ts">
defineProps<{ returnTo?: string }>()
const session = useSession()
const route = useRoute()
</script>

<template>
  <SessionPanel v-if="session.state.value.status !== 'authenticated'" :return-to="returnTo ?? route.path" />
  <slot v-else />
</template>
