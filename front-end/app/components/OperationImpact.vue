<script setup lang="ts">
import type { ImpactItem } from '~/utils/operation-impact'

const props = defineProps<{
  items?: readonly ImpactItem[]
  pending?: boolean
  status?: string
  disabled?: boolean
  inspectable?: boolean
}>()
const emit = defineEmits<{ inspect: [] }>()
const title = useId()
const groups = computed(() => ([
  { kind: 'CHANGE', label: '将改变' },
  { kind: 'PRESERVED', label: '保留' },
  { kind: 'UNKNOWN', label: '尚不能确认' },
] as const).map(group => ({ ...group, rows: props.items?.filter(item => item.kind === group.kind) ?? [] })))
</script>

<template>
  <section class="operation-impact entry-confirm" :aria-labelledby="title" :aria-busy="pending">
    <h4 :id="title">本次操作影响</h4>
    <button
      v-if="inspectable"
      type="button"
      class="button secondary"
      :disabled="disabled || pending"
      @click="emit('inspect')"
    >检查操作影响</button>
    <p v-if="pending" role="status">正在检查当前影响。</p>
    <p v-if="status" role="status">{{ status }}</p>
    <dl v-if="items">
      <div v-for="group in groups" :key="group.kind">
        <dt>{{ group.label }}</dt>
        <dd v-if="group.rows.length">
          <ul>
            <li v-for="row in group.rows" :key="row.key">{{ row.label }}<template v-if="row.count !== null">：{{ row.count }} 项</template></li>
          </ul>
        </dd>
        <dd v-else>{{ group.kind === 'CHANGE' ? '本次检查未发现此类变化。' : '没有列出此类事实。' }}</dd>
      </div>
    </dl>
    <p v-if="items" class="caption">这是当前检查结果，不是操作回执、执行许可或物理断开证据。</p>
  </section>
</template>

<style scoped>
.operation-impact { overflow-wrap: anywhere; }

.operation-impact dl {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 13rem), 1fr));
  gap: .75rem 1rem;
}

.operation-impact dt { font-weight: 600; }

.operation-impact dd { margin: .25rem 0 0; }

.operation-impact ul {
  margin: 0;
  padding-inline-start: 1.2rem;
}
</style>
