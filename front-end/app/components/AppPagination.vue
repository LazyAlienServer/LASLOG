<script setup lang="ts">
import { lastPage, listPageSizes, pageNumber } from '~/utils/numbered-page'
import type { ListPageSize } from '~/utils/numbered-page'

const props = defineProps<{ page: number; size: ListPageSize; total: number }>()
const emit = defineEmits<{ page: [number]; size: [ListPageSize] }>()
const pages = computed(() => lastPage(props.total, props.size))
const adjacent = computed(() => [props.page - 1, props.page, props.page + 1].filter(page => page >= 1 && page <= pages.value))
const jump = ref('')
const invalidJump = ref(false)
const jumpError = useId()
watch(() => [props.page, props.size, pages.value], () => { jump.value = ''; invalidJump.value = false })
function navigate(page: number) {
  if (page >= 1 && page <= pages.value && page !== props.page) emit('page', page)
}
function go() {
  const page = pageNumber(jump.value.trim(), pages.value)
  invalidJump.value = page === undefined
  if (page !== undefined) navigate(page)
}
function resize(event: Event) {
  const select = event.target as HTMLSelectElement
  const size = listPageSizes[select.selectedIndex]
  if (size !== undefined && size !== props.size) emit('size', size)
}
</script>

<template>
  <nav class="pagination" aria-label="列表分页">
    <p class="pagination-summary" aria-live="polite" aria-atomic="true">共 {{ total }} 条 · 第 {{ page }} / {{ pages }} 页</p>
    <div class="pagination-actions">
      <button type="button" class="button secondary" :disabled="page <= 1" @click="navigate(page - 1)">上一页</button>
      <div v-if="pages > 1" class="pagination-numbers">
        <button
          v-for="number in adjacent" :key="number" type="button" class="button secondary"
          :aria-current="page === number ? 'page' : undefined" :aria-label="`第 ${number} 页`" @click="navigate(number)"
        >{{ number }}</button>
      </div>
      <button type="button" class="button secondary" :disabled="page >= pages" @click="navigate(page + 1)">下一页</button>
      <label class="pagination-size">每页
        <select :value="size" @change="resize">
          <option v-for="value in listPageSizes" :key="value" :value="value">{{ value }} 条</option>
        </select>
      </label>
    </div>
    <form v-if="pages > 1" class="pagination-jump" @submit.prevent="go">
      <label>跳至 <input v-model="jump" type="text" inputmode="numeric" maxlength="10" autocomplete="off" :aria-invalid="invalidJump || undefined" :aria-describedby="invalidJump ? jumpError : undefined" @input="invalidJump = false" /></label>
      <button type="submit" class="button secondary">跳转</button>
      <p v-if="invalidJump" :id="jumpError" class="pagination-message" role="alert">请输入 1 至 {{ pages }} 的整数页码。</p>
    </form>
  </nav>
</template>

<style scoped>
.pagination,
.pagination-actions,
.pagination-numbers,
.pagination-jump {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: .5rem;
}

.pagination {
  padding-block: .75rem;
  column-gap: 1rem;
}

.pagination-summary {
  flex-basis: 100%;
  margin: 0;
  font-variant-numeric: tabular-nums;
}

.pagination-size,
.pagination-jump label {
  display: flex;
  align-items: center;
  gap: .5rem;
}

.pagination :is(button, input, select) {
  min-height: 44px;
}

.pagination-numbers button {
  min-width: 44px;
  font-variant-numeric: tabular-nums;
}

.pagination-numbers [aria-current="page"] {
  border-color: currentcolor;
  font-weight: 700;
}

.pagination :is(input, select) {
  padding: .375rem .5rem;
  border: 1px solid var(--color-border);
  border-radius: .5rem;
  background: var(--color-surface);
  color: inherit;
  font: inherit;
}

.pagination input {
  inline-size: 6ch;
}

.pagination-message {
  flex-basis: 100%;
  margin: 0;
}
</style>
