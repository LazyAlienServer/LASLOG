<script setup lang="ts">
import { fetchProjectTombstone } from '~/utils/project-settings'

const projectId = ref('')
const result = shallowRef<{ projectId: string; deletedAt: string; auditRef: string } | null>(null)
const busy = ref(false)
const error = ref('')
let generation = 0

async function inspect() {
  if (busy.value) return
  const current = ++generation
  result.value = null
  error.value = ''
  busy.value = true
  try {
    const value = await fetchProjectTombstone(projectId.value.trim())
    if (current === generation) result.value = value
  } catch {
    if (current === generation)
      error.value = '项目已不可访问，未确认删除状态；没有把404、倒计时到期或请求回执当成已删除。'
  } finally {
    if (current === generation) busy.value = false
  }
}

watch(
  projectId,
  () => {
    generation++
    result.value = null
    error.value = ''
    busy.value = false
  },
  { flush: 'sync' },
)
onBeforeUnmount(() => {
  generation++
  result.value = null
  projectId.value = ''
})
</script>

<template>
  <section class="entry-panel" aria-labelledby="project-tombstone-heading" :aria-busy="busy">
    <h3 id="project-tombstone-heading">平台最小删除墓碑审阅</h3>
    <p>仅当前有效平台管理员可读真实墓碑。普通调用者的不可访问状态不披露是否已删除；这里不保留旧项目资料、成员或负责人名单。</p>
    <form class="entry-form" @submit.prevent="inspect">
      <label for="project-tombstone-id">已知项目引用</label>
      <input id="project-tombstone-id" v-model="projectId" :disabled="busy" autocomplete="off" />
      <button class="button secondary" :disabled="busy || !projectId">明确检查项目最小删除墓碑</button>
    </form>
    <p
      v-if="result"
      role="status"
    >已确认永久删除：{{ result.projectId }} · 删除时间 {{ result.deletedAt }} · 删除审计引用 {{ result.auditRef }}。</p>
    <p v-if="busy" role="status">正在检查受限最小墓碑。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
  <ProjectHistoryPanel v-if="result" :key="result.projectId" :project-id="result.projectId" general-audit />
</template>
