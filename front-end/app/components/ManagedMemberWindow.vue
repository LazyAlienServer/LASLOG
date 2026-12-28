<script setup lang="ts" generic="T">
import type { HistoryPage } from '~/utils/admin-history'

const props = defineProps<{ load: (cursor: string | null) => Promise<HistoryPage<T>>; empty: string; manual?: boolean; preview?: boolean }>()
defineSlots<{ default(props: { rows: T[] }): unknown }>()
const result = shallowRef<HistoryPage<T> | null>(null)
const busy = ref(false)
const failure = ref(false)
let generation = 0

async function read(next = false) {
  if (busy.value) return
  const current = ++generation
  const cursor = next ? result.value?.nextCursor ?? null : null
  busy.value = true
  failure.value = false
  result.value = null
  try {
    const page = await props.load(cursor)
    if (current === generation) result.value = page
  } catch {
    if (current === generation) failure.value = true
  } finally {
    if (current === generation) busy.value = false
  }
}

onMounted(() => { if (!props.manual) void read() })
onBeforeUnmount(() => { generation++ })
</script>

<template>
  <div class="entry-panel" :aria-busy="busy">
    <p v-if="busy" role="status">正在核验并读取记录…</p>
    <template v-else-if="result">
      <slot v-if="result.items.length" :rows="result.items" />
      <p v-else-if="result.nextCursor" role="status">本次扫描未返回可显示记录；还有后续窗口。</p>
      <p v-else role="status">{{ empty }}</p>
      <p v-if="preview && result.nextCursor" class="caption">还有后续记录，请在对应管理页面继续查看。</p>
      <button v-else-if="result.nextCursor" class="button secondary" type="button" @click="read(true)">读取下一页</button>
      <button v-if="!preview" class="button secondary" type="button" @click="read()">重新读取</button>
    </template>
    <template v-else>
      <p v-if="failure" role="alert">当前权限或记录无法确认。无法读取不代表没有记录。</p>
      <button class="button secondary" type="button" @click="read()">{{ failure ? '重新读取' : '明确查询记录' }}</button>
    </template>
  </div>
</template>
