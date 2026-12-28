<script setup lang="ts">
import { protectedLocalTimeParts } from '~/utils/protected-page'

const props = defineProps<{ instant: string }>()
const text = computed(() => protectedLocalTimeParts(props.instant))
</script>

<template>
  <time :datetime="instant">{{ text.date }} <span class="local-clock">{{ text.clock }}</span></time>
</template>

<style scoped>
.local-clock { white-space: nowrap; }
</style>
