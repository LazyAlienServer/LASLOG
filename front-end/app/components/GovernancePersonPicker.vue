<script setup lang="ts">
import { fetchGovernancePeople } from '~/utils/people'
import type { GovernancePerson } from '~/utils/people'
import { personName } from '~/utils/known-principals'

const props = defineProps<{ label: string; selectedId?: string; disabled?: boolean; readyOnly?: boolean }>()
const emit = defineEmits<{ selected: [value: GovernancePerson] }>()
const input = useId()
const query = ref('')
const found = shallowRef<{ items: GovernancePerson[]; nextCursor: string | null } | null>(null)
const chosen = shallowRef<GovernancePerson | null>(null)
const busy = ref(false)
const error = ref('')
let generation = 0

async function search(next = false) {
  if (busy.value || props.disabled || (next && !found.value?.nextCursor)) return
  const cursor = next ? found.value?.nextCursor ?? null : null
  const checked = ++generation
  found.value = null
  busy.value = true
  error.value = ''
  try {
    const result = await fetchGovernancePeople(query.value.trim(), '', props.readyOnly ? 'NORMAL' : '', '', cursor)
    if (generation === checked) found.value = result
  } catch {
    if (generation === checked) error.value = '无法读取本地人员，请检查权限后重新搜索。'
  } finally {
    if (generation === checked) busy.value = false
  }
}

watch(query, () => { generation++; found.value = null; busy.value = false; error.value = '' })
onBeforeUnmount(() => { generation++ })
</script>

<template>
  <details class="entry-confirm">
    <summary>{{ label }}<template v-if="selectedId">：{{ chosen?.principalId === selectedId ? personName(chosen) : selectedId }}</template></summary>
    <div class="entry-form">
      <label :for="input">按 @handle 或昵称查找本地人员</label>
      <input :id="input" v-model="query" maxlength="64" autocomplete="off" :disabled="disabled" @keydown.enter.prevent="search()" />
      <button type="button" class="button secondary" :disabled="busy || disabled" @click="search()">查询本地人员</button>
    </div>
    <p v-if="busy" role="status">正在查询人员…</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="found && !found.items.length">无匹配的本地人员。</p>
    <ul v-if="found?.items.length">
      <li v-for="person in found.items" :key="person.principalId">
        <button type="button" class="button secondary" :disabled="disabled" @click="chosen = person; emit('selected', person)">
          选择 {{ personName(person) }}<template v-if="person.displayName && person.handle"> · @{{ person.handle }}</template>
        </button>
      </li>
    </ul>
    <button v-if="found?.nextCursor" type="button" class="button secondary" :disabled="busy || disabled" @click="search(true)">下一页人员</button>
  </details>
</template>
