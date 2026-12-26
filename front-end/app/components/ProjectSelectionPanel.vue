<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchProjects } from '~/utils/projects'
import type { ProjectPage, ProjectRelationship } from '~/utils/projects'
import { projectStatuses, projectTypes } from '~/utils/project-state'
import type { ProjectFilters } from '~/utils/project-state'

const props = withDefaults(defineProps<{ management?: boolean, offerManaged?: boolean, principal: string | null }>(), {
  management: false,
  offerManaged: false,
})
const localMarks = useContentDraftMarks(() => props.principal, 'project')
const relationship = ref<ProjectRelationship>(props.management ? 'MANAGEABLE' : 'READABLE')
const projectType = ref<NonNullable<ProjectFilters['projectType']> | ''>('')
const businessStatus = ref<NonNullable<ProjectFilters['businessStatus']> | ''>('')
const page = shallowRef<ProjectPage | null>(null)
const selected = ref<string | null>(null)
const busy = ref(false)
const error = ref('')
let generation = 0

function clear() {
  generation++
  page.value = null
  selected.value = null
  busy.value = false
  error.value = ''
}

async function load(next = false) {
  if (busy.value || (next && !page.value?.nextCursor)) return
  const cursor = next ? page.value!.nextCursor : null
  const current = ++generation
  page.value = null
  selected.value = null
  busy.value = true
  error.value = ''
  try {
    const result = await fetchProjects(relationship.value, cursor, {
      projectType: projectType.value || undefined, businessStatus: businessStatus.value || undefined,
    })
    if (current === generation) page.value = result
  } catch (value) {
    if (current === generation)
      error.value =
        value instanceof ApiFailure && value.code === 'INVALID_REQUEST'
          ? '续页凭据已失效、篡改或不属于当前筛选，请明确重读第一页。'
          : '当前项目列表暂不可确认。没有把权限或服务失败当成空列表，请明确重读。'
  } finally {
    if (current === generation) busy.value = false
  }
}

watch([relationship, projectType, businessStatus], clear, { flush: 'sync' })
onBeforeUnmount(clear)
</script>

<template>
  <section class="entry-panel" aria-labelledby="project-selection-heading" :aria-busy="busy">
    <h3 id="project-selection-heading">{{ management ? '选择当前可管理项目' : '当前可读项目范围' }}</h3>
    <p>按当前可读受众显示名称和纯文本简介；资料可读不授予成员管理或治理权限。项目引用才是精确作用域身份。</p>
    <template v-if="!management">
      <label for="project-relationship">项目关系筛选</label>
      <select id="project-relationship" v-model="relationship" :disabled="busy">
        <option value="READABLE">当前可读</option>
        <option value="MINE">我的关系</option>
        <option v-if="offerManaged" value="MANAGEABLE">我可管理</option>
      </select>
    </template>
    <div class="entry-confirm">
      <label for="project-type-filter">项目类型筛选</label>
      <select id="project-type-filter" v-model="projectType" :disabled="busy">
        <option value="">所有类型</option>
        <option value="UNCLASSIFIED">未分类</option>
        <option v-for="(label, type) in projectTypes" :key="type" :value="type">{{ label }}</option>
      </select>
      <label for="project-business-status-filter">项目业务状态筛选</label>
      <select id="project-business-status-filter" v-model="businessStatus" :disabled="busy">
        <option value="">所有业务状态</option>
        <option value="UNCLASSIFIED">未分类</option>
        <option v-for="(label, status) in projectStatuses" :key="status" :value="status">{{ label }}</option>
      </select>
    </div>
    <div class="actions">
      <button class="button secondary" :disabled="busy" @click="load()">读取项目第一页</button>
    </div>
    <div v-if="page" class="entry-confirm">
      <p v-if="!page.items.length">当前授权查询没有项目，不提供不可读项目计数。</p>
      <div v-for="project in page.items" :key="project.projectId" class="entry-confirm">
        <h4>{{ project.name }}</h4>
        <span v-if="localMarks.has(project.projectId)" class="status-tag">未同步云端</span>
        <p class="project-summary">{{ project.summary ?? '未设置简介' }}</p>
        <p class="mono-value">项目 {{ project.projectId }}</p>
        <p>类型：{{ project.projectType ? projectTypes[project.projectType] : '未分类' }} · 业务状态：{{ project.businessStatus ? projectStatuses[project.businessStatus] : '未分类' }}</p>
        <p>{{ project.lifecycle }} · {{ project.visibility }} · 创建时间 {{ project.createdAt }}</p>
        <NuxtLink :to="`/projects/${project.projectId}`" class="text-link">查看项目资料</NuxtLink>
        <NuxtLink v-if="!management && relationship === 'MANAGEABLE'" :to="{ path: '/manage/projects', query: { project: project.projectId } }" class="text-link">检查项目治理</NuxtLink>
        <button
          v-if="management"
          class="button secondary"
          :disabled="busy"
          @click="selected = project.projectId"
        >选择项目 {{ project.projectId }}</button>
        <button
          v-if="!management && relationship === 'MINE'"
          class="button secondary"
          :disabled="busy"
          @click="selected = project.projectId"
        >检查本人退出项目 {{ project.projectId }}</button>
      </div>
      <button v-if="page.nextCursor" class="button secondary" :disabled="busy" @click="load(true)">读取下一页项目</button>
      <p v-else>已到本次授权查询末页，无全量计数。</p>
    </div>
    <ProjectGovernancePanel v-if="selected && management" :key="selected" :project-id="selected" />
    <ProjectMembershipExitPanel
      v-if="selected && !management && relationship === 'MINE'"
      :key="selected"
      :project-id="selected"
    />
    <p v-if="busy" role="status">正在读取当前项目范围，请等待。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>

<style scoped>
.project-summary {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
</style>
