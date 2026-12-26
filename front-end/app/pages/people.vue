<script setup lang="ts">
definePageMeta({ middleware: ['session'], listQuery: true })
useHead({ title: '人员目录 · LAS LOG' })
const router = useRouter()
const session = useSession()
let subject = session.state.value.status === 'authenticated' ? session.state.value.user.sub : null
watch(session.state, (current) => {
  if (current.status === 'checking') return
  const next = current.status === 'authenticated' ? current.user.sub : null
  const route = router.currentRoute.value
  if (subject && subject !== next && route.path === '/people' && route.fullPath !== '/people') void router.replace('/people')
  subject = next
})
</script>

<template>
  <div class="area-page">
    <PageHeading eyebrow="PEOPLE / 社区" title="人员目录" description="按 @handle 或昵称查询社区成员与访客。">
      <template #actions><NuxtLink to="/workspace" class="text-link">返回工作台<AppIcon name="arrow" :size="18" /></NuxtLink></template>
    </PageHeading>
    <SessionBoundary return-to="/people">
      <EntryAccess v-slot="{ entry }">
        <OwnerSearchResults section="PEOPLE">
          <WorkspaceCard title="社区人员" icon="users">
            <p v-if="entry.relationship !== 'MEMBER'" role="status">平台访客不能查看社区人员目录。</p>
            <p v-else-if="entry.initialization.state !== 'READY'" role="status">请先<NuxtLink class="text-link" to="/me/profile">完成资料初始化</NuxtLink>，再查看人员目录。</p>
            <CommunityPeopleList v-else :key="entry.principalId ?? ''" />
          </WorkspaceCard>
        </OwnerSearchResults>
      </EntryAccess>
    </SessionBoundary>
  </div>
</template>
