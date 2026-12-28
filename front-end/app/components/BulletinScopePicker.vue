<script setup lang="ts">
import { fetchProjects } from '~/utils/projects'
import { fetchAvailableServers } from '~/utils/server-rules'
import { fetchManagedServers } from '~/utils/servers'

const props = defineProps<{ kind: 'SERVER' | 'PROJECT', required?: boolean, disabled?: boolean, management?: boolean }>()
const model = defineModel<string>({ required: true })
const choices = shallowRef<{ id: string, name: string }[]>([])
const next = ref<string | null>(null)
const busy = ref(false)
const status = ref('')
let generation = 0

async function discover(more = false) {
  const current = ++generation
  busy.value = true; status.value = ''
  try {
    if (props.kind === 'PROJECT') {
      const page = await fetchProjects(props.management ? 'MANAGEABLE' : 'READABLE', more ? next.value : null)
      if (current !== generation) return
      choices.value = [...(more ? choices.value : []), ...page.items.map(p => ({ id: p.projectId, name: p.name }))]
      next.value = page.nextCursor
    }
    else if (props.management) {
      const page = await fetchManagedServers()
      if (current !== generation) return
      choices.value = page.items.map(server => ({ id: server.serverId, name: server.name }))
    }
    else {
      const [available, managed] = await Promise.allSettled([fetchAvailableServers(), fetchManagedServers()])
      if (current !== generation) return
      if (available.status === 'rejected' && managed.status === 'rejected') throw available.reason
      const entries = new Map<string, string>()
      if (available.status === 'fulfilled') for (const s of available.value.items) entries.set(s.serverId, s.name)
      if (managed.status === 'fulfilled') for (const s of managed.value.items) entries.set(s.serverId, s.name)
      choices.value = [...entries].map(([id, name]) => ({ id, name }))
    }
    if (!choices.value.length) status.value = '暂无可选范围，也可输入已知标识。'
  }
  catch { if (current === generation) status.value = '暂无法读取可选范围，也可输入已知标识。' }
  finally { if (current === generation) busy.value = false }
}
watch([() => props.kind, () => props.management], () => { generation++; choices.value = []; next.value = null; busy.value = false; status.value = '' })
onBeforeUnmount(() => { generation++ })
</script>

<template>
  <div class="scope-picker">
    <label>{{ kind === 'SERVER' ? '服务器标识' : '项目标识' }}{{ required ? '' : '（可留空）' }}
      <input v-model.trim="model" maxlength="36" :required="required" :disabled="disabled" autocomplete="off" spellcheck="false" />
    </label>
    <label v-if="choices.length">按名称选择
      <select :value="choices.some(option => option.id === model) ? model : ''" :disabled="disabled" @change="model = ($event.target as HTMLSelectElement).value">
        <option value="">请选择</option>
        <option v-for="option in choices" :key="option.id" :value="option.id">{{ option.name }}</option>
      </select>
    </label>
    <button v-if="!choices.length || next" type="button" class="button secondary" :disabled="disabled || busy" @click="discover(!!next)">{{ next ? '更多项目' : '查找可选范围' }}</button>
    <p v-if="busy || status" role="status">{{ busy ? '正在读取可选范围…' : status }}</p>
  </div>
</template>

<style scoped>
.scope-picker {
  display: grid;
  gap: .5rem;
  min-inline-size: 0;
}

.scope-picker label {
  display: grid;
  gap: .25rem;
}

.scope-picker :is(input, select, button) {
  min-block-size: 44px;
  max-inline-size: 100%;
}
.scope-picker button { justify-self: start; }
</style>
