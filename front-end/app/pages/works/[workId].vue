<script setup lang="ts">
import { isWorkId } from '~/utils/works'

definePageMeta({ middleware: ['session'], dock: 'auto', catalogueNavigation: true })
useHead({ title: '作品详情 · LAS LOG' })
const route = useRoute()
const router = useRouter()
const returning = useWorkCatalogueReturn()
const work = computed(() => isWorkId(route.params.workId) ? route.params.workId : null)
const destination = computed(() => work.value ? returning.destination(work.value) : undefined)
function back(event: MouseEvent) {
  if (destination.value && event.button === 0 && !event.ctrlKey && !event.shiftKey && !event.altKey && !event.metaKey) {
    event.preventDefault()
    router.back()
  }
}
</script>

<template>
  <div class="area-page">
    <PageHeading eyebrow="WORKS / 作品空间" title="作品详情" description="阅读当前获准查看的作品及附件。">
      <template #actions><NuxtLink class="text-link" :to="destination ?? '/works'" @click="back">返回作品列表</NuxtLink></template>
    </PageHeading>
    <SessionBoundary>
      <EntryAccess v-slot="{ entry }" initialized>
        <WorkReader v-if="work" :id="work" :key="work" :principal="entry.principalId" />
        <p v-else role="alert">此作品链接无效。</p>
      </EntryAccess>
    </SessionBoundary>
  </div>
</template>
