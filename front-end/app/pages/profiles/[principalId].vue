<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: 'LAS LOG 资料 · LAS LOG' })
const route = useRoute()
const target = computed(() => typeof route.params.principalId === 'string' ? route.params.principalId : '')
const router = useRouter()
const { previousDirectory } = usePeopleDirectoryReturn()
const directory = computed(() => route.path.startsWith('/profiles/@') ? previousDirectory() : undefined)
function returnToDirectory(event: MouseEvent, navigate: (event: MouseEvent) => unknown) {
  if (directory.value && event.button === 0 && !event.altKey && !event.ctrlKey && !event.metaKey && !event.shiftKey) {
    event.preventDefault()
    router.back()
  } else {
    void navigate(event)
  }
}
</script>

<template>
  <PersonalArea title="LAS LOG 资料" description="社区资料仅供已完成资料初始化的正式成员访问；链接不授予任何权限。">
    <EntryAccess v-slot="{ entry }">
      <WorkspaceCard title="展示资料" icon="user">
        <p v-if="entry.relationship !== 'MEMBER'" role="status">平台访客不能直接查看社区资料或他人头像。<NuxtLink class="text-link" to="/me/profile">查看本人资料</NuxtLink></p>
        <p v-else-if="entry.initialization.state !== 'READY'" role="status">请先<NuxtLink class="text-link" to="/me/profile">完成资料初始化</NuxtLink>，再查看社区资料。</p>
        <ProfilePresentationPanel v-else :key="`${entry.principalId}:${target}`" :target="target" />
      </WorkspaceCard>
    </EntryAccess>
    <NuxtLink v-slot="{ href, navigate }" :to="directory ?? '/people'" custom>
      <a class="text-link" :href="href ?? undefined" @click="returnToDirectory($event, navigate)">返回人员目录</a>
    </NuxtLink>
  </PersonalArea>
</template>
