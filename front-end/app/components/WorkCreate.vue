<script setup lang="ts">
import { fetchProjects, fetchProjectAuthority } from '~/utils/projects'
import type { ProjectSummary } from '~/utils/projects'
import { describeWorkError, fetchWork, submitWorkOperation, workProjectCapability, workText } from '~/utils/works'
import { useWorkOperation } from '~/utils/works-operation'
import type { Tag } from '~/utils/work-catalogue'

const props = defineProps<{ principal: string | null, projectId?: string }>()
const tags = ref<Tag[]>([])
const submittedOwner = shallowRef<{ type: 'PERSONAL' | 'PROJECT', id: string } | null>(null)
const owner = ref<'PERSONAL' | 'PROJECT'>(props.projectId ? 'PROJECT' : 'PERSONAL')
const project = ref(props.projectId ?? '')
const options = shallowRef<ProjectSummary[] | null>(null)
const next = ref<string | null>(null)
const loading = ref(false)
const title = ref(''), summary = ref(''), body = ref('')
const checked = ref<string | null>(null)
const confirmed = ref(false)
const created = ref<string | null>(null)
const acceptedId = ref<string | null>(null)
const draftProblem = ref('')
let epoch = 0
onBeforeUnmount(() => { epoch++ })
const { busy, blocked, message, problem, unresolved, run, lookup, dismiss } = useWorkOperation(async (receipt) => {
  acceptedId.value = receipt.workId
  await checkCreated()
})
async function checkCreated() {
  const id = acceptedId.value
  if (!id) return
  draftProblem.value = ''
  const stamp = epoch
  const work = await fetchWork(id)
  if (stamp !== epoch) return
  if (!submittedOwner.value || work.owner.id !== submittedOwner.value.id || work.owner.type !== submittedOwner.value.type) throw new Error('Mismatched work owner')
  created.value = work.workId
  problem.value = ''
}
async function load(cursor: string | null = null) {
  const stamp = ++epoch
  loading.value = true; project.value = ''; checked.value = null; options.value = null; next.value = null; draftProblem.value = ''
  try {
    const result = await fetchProjects('READABLE', cursor)
    if (stamp === epoch) { options.value = result.items; next.value = result.nextCursor }
  }
  catch (error) { if (stamp === epoch) draftProblem.value = describeWorkError(error) }
  finally { if (stamp === epoch) loading.value = false }
}
watch(owner, (value) => {
  epoch++; loading.value = false; checked.value = null; project.value = ''; confirmed.value = false; draftProblem.value = ''
  if (value === 'PROJECT') void load()
})
async function checkProject() {
  const selected = project.value
  if (props.projectId ? selected !== props.projectId : !options.value?.some(item => item.projectId === selected)) return
  const stamp = ++epoch
  loading.value = true; checked.value = null; draftProblem.value = ''
  try {
    const [eligible, authority] = await Promise.all([workProjectCapability(selected), fetchProjectAuthority(selected)])
    if (stamp === epoch) {
      if (eligible && authority.mutable) checked.value = selected
      else draftProblem.value = '此项目当前没有可用的新建作品权限，或项目只读。'
    }
  }
  catch (error) { if (stamp === epoch) draftProblem.value = describeWorkError(error) }
  finally { if (stamp === epoch) loading.value = false }
}
onMounted(() => { if (props.projectId) void checkProject() })
async function create() {
  if (!confirmed.value || blocked.value || loading.value || created.value) return
  const projectId = owner.value === 'PROJECT' ? project.value : null
  if (projectId !== null && projectId !== checked.value) return
  let content
  try { content = workText(title.value, summary.value, body.value) }
  catch (error) { draftProblem.value = (error as Error).message; return }
  draftProblem.value = ''
  const ownerType = owner.value
  const ownerId = projectId ?? props.principal
  if (!ownerId) return
  submittedOwner.value = { type: ownerType, id: ownerId }
  confirmed.value = false
  checked.value = null
  await run({ action: 'WORK_CREATED', version: '0', fileVersion: '0' }, operation => submitWorkOperation('/api/v1/works', 'POST', operation, { ownerType, projectId, ...content, ...(tags.value.length ? { tags: tags.value.map(tag => tag.label) } : {}) }))
}
</script>

<template>
  <WorkspaceCard title="新建作品草稿" icon="cube">
    <p v-if="message" role="status">{{ message }}</p>
    <p v-if="problem || draftProblem" role="alert">{{ problem || draftProblem }}</p>
    <div v-if="unresolved" class="actions"><button class="button secondary" :disabled="busy" @click="lookup">查询原操作</button><button class="button secondary" :disabled="busy" @click="dismiss">结束查证</button></div>
    <NuxtLink v-if="created" class="button primary" :to="`/works/${created}`">打开新草稿</NuxtLink>
    <div v-else-if="acceptedId" class="actions"><button class="button secondary" :disabled="busy" @click="checkCreated().catch(error => { draftProblem = describeWorkError(error) })">重新核对已创建的草稿</button></div>
    <form v-else class="work-form" @submit.prevent="create">
      <fieldset v-if="!projectId" :disabled="blocked || loading">
        <legend>作品归属（创建后不可变更）</legend>
        <label><input v-model="owner" type="radio" value="PERSONAL"/> 个人作品</label>
        <label><input v-model="owner" type="radio" value="PROJECT"/> 项目作品</label>
        <template v-if="owner === 'PROJECT'">
          <label>当前可读项目 <select v-model="project" @change="checked = null; confirmed = false"><option value="" disabled>选择项目</option><option v-for="item in options" :key="item.projectId" :value="item.projectId">{{ item.name }}</option></select></label>
          <p v-if="options?.length === 0">当前没有可选项目。</p>
          <div class="actions"><button type="button" class="button secondary" :disabled="!project" @click="checkProject">检查新建权限</button><button type="button" class="button secondary" @click="load()">刷新项目</button><button v-if="next" type="button" class="button secondary" @click="load(next)">下一页项目</button></div>
          <p v-if="checked" role="status">当前有候选新建权限，提交时再次由服务端检查。</p>
        </template>
      </fieldset>
      <div v-else-if="!checked" class="actions"><button class="button secondary" type="button" :disabled="loading || blocked" @click="checkProject">重新检查此项目权限</button></div>
      <p>创建后，你会自动列为首位作者。代为发布时可在署名管理中退出署名，不改变作品归属。</p>
      <label>标题（必填） <input v-model="title" required :disabled="blocked"/></label>
      <label>简介 <textarea v-model="summary" rows="3" :disabled="blocked" /></label>
      <WorkTagInput v-model="tags" :project="project || undefined" :disabled="blocked" />
      <LazyContentEditor v-model="body" label="正文" :disabled="blocked" />
      <label><input v-model="confirmed" type="checkbox" :disabled="blocked || loading"/> 确认按所选归属创建草稿</label>
      <div class="actions"><button class="button primary" :disabled="blocked || loading || !confirmed || (owner === 'PROJECT' && !checked)">{{ busy ? '处理中…' : '创建草稿' }}</button></div>
      <p v-if="loading" role="status">正在检查项目…</p>
    </form>
  </WorkspaceCard>
</template>

<style scoped>
.work-form, .work-form fieldset {
  display: grid;
  gap: .75rem;
  min-width: 0;
}

.work-form :is(input:not([type="radio"], [type="checkbox"]), select, textarea) {
  display: block;
  width: 100%;
  min-height: 2.75rem;
}
</style>
