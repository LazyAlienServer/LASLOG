<script setup lang="ts">
import { fetchProjectProfile } from '~/utils/project-profile'
import type { ProjectProfile } from '~/utils/project-profile'

const props = defineProps<{ projectId: string }>()
const checked = shallowRef<ProjectProfile | null>(null)
const busy = ref(false)
const error = ref('')
let generation = 0

async function inspect(refresh = false) {
  if (busy.value) return
  const current = ++generation
  if (!refresh) checked.value = null
  busy.value = true
  error.value = ''
  try {
    const result = await fetchProjectProfile(props.projectId)
    if (current === generation) checked.value = result
  } catch {
    if (current === generation) {
      checked.value = null
      error.value = '项目资料当前不可访问或服务未确认；旧资料已清除，不能据此判断永久删除。'
    }
  } finally {
    if (current === generation) busy.value = false
  }
}

watch(
  () => props.projectId,
  () => {
    generation++
    checked.value = null
    busy.value = false
    error.value = ''
  },
  { flush: 'sync' },
)
onBeforeUnmount(() => {
  generation++
  checked.value = null
})
</script>

<template>
  <section class="entry-panel" aria-labelledby="project-profile-heading" :aria-busy="busy">
    <h3 id="project-profile-heading">当前项目资料</h3>
    <p>当前可读受众由项目可见性、有效关系、独立访客双门槛及生命周期决定，不是匿名公开，也不披露成员名册或治理资料。</p>
    <button class="button secondary" :disabled="busy" @click="inspect()">明确读取当前项目资料</button>
    <div v-if="checked" class="entry-confirm">
      <h4>{{ checked.name }}</h4>
      <p class="project-summary">{{ checked.summary ?? '未设置简介' }}</p>
      <p class="mono-value">项目 {{ checked.projectId }} · 资料版本 {{ checked.revision }}</p>
      <ProjectBusinessStatePanel :profile="checked" @changed="inspect(true)" />
    </div>
    <p v-if="busy" role="status">正在读取当前项目资料。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>

<style scoped>
.project-summary {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
</style>
