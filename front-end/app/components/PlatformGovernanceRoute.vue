<script setup lang="ts">
import { governanceId } from '~/utils/platform-governance'
import type { GovernanceKind, GovernanceReturn } from '~/utils/platform-governance'

const props = defineProps<{ kind: GovernanceKind }>()
const route = useRoute()
const router = useRouter()
const id = computed(() => governanceId(route.params.id) ? route.params.id : undefined)
const resume = useState<GovernanceReturn | null>('platform-governance-return', () => null)
function returnedSummary(login: string) {
  const saved = resume.value
  if (saved?.target === route.path && saved.login === login) return saved.selected
}
function back(event: MouseEvent, login: string) {
  if (event.button || event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) return
  if (resume.value?.target === route.path && resume.value?.login === login
      && router.options.history.state.back === `/manage/${props.kind}`) {
    event.preventDefault()
    router.back()
  }
}
</script>

<template>
  <ManagementArea :title="kind === 'projects' ? '项目治理详情' : '作品治理详情'" description="只审阅经当前平台权限核验的精确对象。" :administrator="false">
    <PlatformGovernanceBoundary v-slot="{ login, principal, recheck }">
      <NuxtLink class="text-link" :to="`/manage/${kind}`" @click="back($event, login)">返回治理列表</NuxtLink>
      <PlatformGovernanceDetail v-if="id" :id="id" :key="`${login}:${id}`" :kind="kind" :principal="principal" :login="login" :list-summary="returnedSummary(login)" @invalidated="recheck" />
      <p v-else role="alert">治理链接无效。</p>
    </PlatformGovernanceBoundary>
  </ManagementArea>
</template>
