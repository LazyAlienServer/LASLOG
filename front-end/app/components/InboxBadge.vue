<script setup lang="ts">
import { fetchUnreadCount } from '~/utils/notifications'
const revision = useState('inbox-refresh', () => 0)
const badge = ref('')
let generation = 0
let timer: ReturnType<typeof setInterval>
async function update() {
  if (document.hidden) return
  const ticket = ++generation
  try {
    const value = await fetchUnreadCount()
    if (ticket === generation) badge.value = value === '0' ? '' : value.length > 2 ? '99+' : value
  } catch { if (ticket === generation) badge.value = '' }
}
watch(revision, update)
onMounted(() => {
  void update()
  document.addEventListener('visibilitychange', update)
  timer = setInterval(update, 60000)
})
onBeforeUnmount(() => {
  generation++
  clearInterval(timer)
  document.removeEventListener('visibilitychange', update)
})
</script>

<template>
  <span v-if="badge" aria-hidden="true" class="unread-badge">{{ badge }}</span>
</template>

<style scoped>
.unread-badge {
  position: absolute;
  top: 2px;
  right: 4px;
  border-radius: 99px;
  padding: 1px 5px;
  background: #ae2852;
  color: white;
  font-size: 11px;
  line-height: 1.4;
  font-weight: 600;
}
</style>
