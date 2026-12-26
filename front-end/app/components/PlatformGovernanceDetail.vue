<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchProjectAuthority } from '~/utils/projects'
import { fetchProjectProfile } from '~/utils/project-profile'
import { fetchWorkAuthority } from '~/utils/works'
import type { GovernanceKind, GovernanceRow } from '~/utils/platform-governance'

const props = defineProps<{ kind: GovernanceKind; id: string; principal: string; login: string; listSummary?: GovernanceRow }>()
const emit = defineEmits<{ invalidated: [] }>()
const status = ref<'checking' | 'denied' | 'unavailable' | 'ready'>('checking')
const tab = ref<'profile' | 'progress' | 'governance'>('profile')
const { state: profile, refresh: refreshProfile } = useListQuery(signal =>
  props.kind === 'projects' && status.value === 'ready' && tab.value === 'profile'
    ? fetchProjectProfile(props.id, signal) : undefined,
  () => props.login)
watch(profile, (value) => {
  if (value.status === 'error' && value.error instanceof ApiFailure && [401, 403].includes(value.error.status ?? 0)) emit('invalidated')
})
let generation = 0
async function inspect() {
  const ticket = ++generation
  status.value = 'checking'
  try {
    const authority = await (props.kind === 'projects' ? fetchProjectAuthority(props.id) : fetchWorkAuthority(props.id))
    if (generation !== ticket) return
    if (!authority.platformReview) { emit('invalidated'); return }
    status.value = authority.readable ? 'ready' : 'denied'
  } catch (error) {
    if (generation !== ticket) return
    if (error instanceof ApiFailure && [401, 403].includes(error.status ?? 0)) emit('invalidated')
    else status.value = error instanceof ApiFailure && error.status === 404 ? 'denied' : 'unavailable'
  }
}
onMounted(inspect)
onBeforeUnmount(() => { generation++ })
</script>

<template>
  <template v-if="status === 'ready'">
    <WorkspaceCard v-if="listSummary" :title="listSummary.title" icon="file">
      <p>列表摘要；以下详情以当前记录为准。</p>
      <PlatformGovernanceSummary :row="listSummary" />
    </WorkspaceCard>
    <template v-if="kind === 'projects'">
      <nav class="actions" aria-label="项目详情范围">
        <button type="button" class="button secondary" :aria-pressed="tab === 'profile'" @click="tab = 'profile'">资料与关联作品</button>
        <button type="button" class="button secondary" :aria-pressed="tab === 'progress'" @click="tab = 'progress'">项目进度</button>
        <button type="button" class="button secondary" :aria-pressed="tab === 'governance'" @click="tab = 'governance'">治理、成员与审计</button>
      </nav>
      <template v-if="tab === 'profile'">
        <ListState
          :loading="profile.status === 'loading'" :mode="profile.status === 'loading' ? profile.mode : undefined"
          :error="profile.status === 'error' ? '目前不能确认项目资料。' : ''" :empty="false" empty-message="" @retry="refreshProfile" />
        <template v-if="profile.status === 'ready'">
          <WorkspaceCard :title="profile.data.name" icon="cube">
            <ProjectBadges :state="profile.data" />
            <p>{{ profile.data.summary ?? '项目未填写简介。' }}</p>
          </WorkspaceCard>
          <WorkspaceCard title="关联作品" icon="file">
            <PlatformGovernanceList kind="works" :project="id" :login="login" @invalidated="emit('invalidated')" />
          </WorkspaceCard>
        </template>
      </template>
      <PlatformProjectProgress v-else-if="tab === 'progress'" :project-id="id" :login="login" @invalidated="emit('invalidated')" />
      <ProjectGovernancePanel v-else :project-id="id" platform-console @invalidated="emit('invalidated')" />
    </template>
    <WorkReader v-else :id="id" :principal="principal" platform-console @invalidated="emit('invalidated')" />
  </template>
  <p v-else-if="status === 'checking'" role="status">正在核验所选记录…</p>
  <p v-else-if="status === 'denied'" role="alert">此记录当前无法审阅。不可读取不代表已经删除。</p>
  <div v-else role="alert">
    <p>暂时无法核验记录。未显示旧数据。</p>
    <button type="button" class="button secondary" @click="inspect">重新检查</button>
  </div>
</template>
