<script setup lang="ts" generic="T">
import { useWindowVirtualizer } from '@tanstack/vue-virtual'

const props = defineProps<{ items: T[]; grid: boolean; more: boolean; busy: boolean; label: string }>()
const emit = defineEmits<{ more: [] }>()
const root = useTemplateRef<HTMLElement>('root')
const columns = ref(1)
const margin = ref(0)
const count = computed(() => Math.ceil(props.items.length / columns.value))
let resize: ResizeObserver | undefined
const virtualizer = useWindowVirtualizer(computed(() => ({
  count: count.value,
  estimateSize: () => props.grid ? 275 : 82,
  scrollMargin: margin.value,
  overscan: 3,
  gap: 12,
})))
const rows = computed(() => virtualizer.value.getVirtualItems())

function measure() {
  if (!root.value) return
  columns.value = props.grid ? Math.max(1, Math.min(4, Math.floor((root.value.clientWidth + 12) / 242))) : 1
  margin.value = Math.round(root.value.getBoundingClientRect().top + window.scrollY)
}

onMounted(() => {
  measure()
  resize = new ResizeObserver(measure)
  if (root.value) resize.observe(root.value)
})
onBeforeUnmount(() => resize?.disconnect())
watch(() => props.grid, () => { measure(); virtualizer.value.measure() }, { flush: 'post' })
watch(columns, () => virtualizer.value.measure())
watch([() => rows.value.at(-1)?.index, count, () => props.more, () => props.busy], ([last, size, more, busy]) => {
  if (last !== undefined && last >= size - 2 && more && !busy) emit('more')
}, { flush: 'post' })
function rowRef(node: unknown) {
  if (node instanceof HTMLElement) virtualizer.value.measureElement(node)
}
</script>

<template>
  <div>
    <div ref="root" class="virtual-root" role="list" :aria-label="label" :style="{ height: `${virtualizer.getTotalSize()}px` }">
      <div
        v-for="row in rows" :key="row.index" :ref="rowRef" role="presentation" :data-index="row.index" class="virtual-row"
        :style="{ transform: `translateY(${row.start - margin}px)`, gridTemplateColumns: `repeat(${columns}, minmax(0, 1fr))` }"
      >
        <div v-for="(item, index) in items.slice(row.index * columns, (row.index + 1) * columns)" :key="row.index * columns + index" role="listitem" :aria-posinset="row.index * columns + index + 1" :aria-setsize="more ? -1 : items.length">
          <slot :item="item" />
        </div>
      </div>
    </div>
    <button v-if="more" type="button" class="button secondary" :disabled="busy" @click="emit('more')">读取更多</button>
  </div>
</template>

<style scoped>
.virtual-root { position: relative; }

.virtual-row {
  position: absolute;
  inset: 0 0 auto;
  display: grid;
  gap: .75rem;
}
</style>
