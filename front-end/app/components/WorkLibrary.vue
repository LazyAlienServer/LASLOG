<script setup lang="ts">
import { fetchWorks, describeWorkError } from '~/utils/works'
import type { Work, WorkRelationship } from '~/utils/works'

const props = defineProps<{ member: boolean, principal: string | null, linked: string | null, invalidLink: boolean }>()
const localMarks = useContentDraftMarks(() => props.principal, 'work')
const relationship = ref<WorkRelationship>('READABLE')
const archived = ref(false)
const rows = shallowRef<Omit<Work, 'body'>[] | null>(null)
const next = ref<string | null>(null)
const busy = ref(false)
const problem = ref('')
const showingCreate = ref(false)
const labels = { DRAFT: '草稿', PUBLISHED: '已发布', ARCHIVED: '已归档' }
let read = 0
onBeforeUnmount(() => { read++ })
async function load(cursor: string | null = null) {
  const ticket = ++read
  busy.value = true; problem.value = ''; rows.value = null; next.value = null
  try {
    const result = await fetchWorks(relationship.value, archived.value, cursor)
    if (ticket === read) { rows.value = result.items; next.value = result.nextCursor }
  }
  catch (error) { if (ticket === read) problem.value = describeWorkError(error) }
  finally { if (ticket === read) busy.value = false }
}
onMounted(() => { if (!props.linked && !props.invalidLink) void load() })
watch(() => [props.linked, props.invalidLink], () => {
  read++; rows.value = null; next.value = null; showingCreate.value = false
  if (!props.linked && !props.invalidLink) void load()
})
</script>

<template>
  <div class="stack-cards work-library">
    <template v-if="linked || invalidLink">
      <NuxtLink class="text-link" to="/works">返回作品列表</NuxtLink>
      <p v-if="invalidLink" role="alert">此作品链接无效。</p>
      <WorkReader v-else-if="linked" :id="linked" :key="linked" :principal="principal" />
    </template>
    <template v-else>
      <WorkspaceCard title="作品列表" icon="cube">
        <template #action>
          <button v-if="member" class="button secondary" type="button" :aria-expanded="showingCreate" @click="showingCreate = !showingCreate">{{ showingCreate ? '关闭新建表单' : '新建草稿' }}</button>
        </template>
        <form class="actions" @submit.prevent="load()">
          <label>查看范围 <select v-model="relationship" :disabled="busy" @change="load()"><option value="READABLE">当前可读</option><option value="MINE">我创建的</option><option value="MANAGEABLE">我可管理的</option></select></label>
          <label><input v-model="archived" type="checkbox" :disabled="busy" @change="load()"/> 仅归档作品</label>
          <button class="button secondary" :disabled="busy">重新读取</button>
        </form>
        <p v-if="busy" role="status">正在读取作品…</p>
        <p v-else-if="problem" role="alert">{{ problem }}</p>
        <p v-else-if="rows?.length === 0">当前范围没有可显示的作品。</p>
        <ul v-else-if="rows" class="work-list">
          <li v-for="item in rows" :key="item.workId">
            <NuxtLink class="text-link" :to="{ path: '/works', query: { work: item.workId } }">{{ item.title }}</NuxtLink>
            <div class="inline-tags"><span class="status-tag">{{ labels[item.state] }}</span><span class="status-tag">{{ item.owner.type === 'PERSONAL' ? '个人' : '项目' }}</span><span v-if="localMarks.has(item.workId)" class="status-tag">未同步云端</span></div>
            <p v-if="item.summary" class="work-plain">{{ item.summary }}</p>
          </li>
        </ul>
        <div v-if="next" class="actions"><button type="button" class="button secondary" @click="load(next)">下一页</button></div>
      </WorkspaceCard>
      <WorkCreate v-if="member && showingCreate" :principal="principal" />
      <WorkCreditInbox v-if="principal" :principal="principal" />
    </template>
  </div>
</template>

<style scoped>
.work-list {
  display: grid;
  gap: 1rem;
  padding-inline-start: 1.4rem;
  overflow-wrap: anywhere;
}
.work-list .inline-tags { margin-block-start: .35rem; }

.work-plain {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.work-library select {
  min-height: 2.75rem;
  max-width: 100%;
}
</style>
