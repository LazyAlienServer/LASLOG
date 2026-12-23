<script setup lang="ts">
import { announcementId } from '~/utils/announcements'

definePageMeta({ middleware: ['session'], dock: 'auto' })
useHead({ title: '正式公告 · LAS LOG' })
const route = useRoute()
const selected = computed(() => announcementId(route.query.id) ? route.query.id.toLowerCase() : null)
</script>

<template>
  <div class="area-page">
    <PageHeading eyebrow="ANNOUNCEMENTS / 正式公告" title="正式公告" description="按作用域阅读当前公告。阅读确认只对应当前修订，不代表同意，也不会授予其他资格。" />
    <SessionBoundary>
      <EntryAccess v-slot="{ entry }" initialized>
        <AnnouncementBrowse v-if="entry.principalId" :principal-id="entry.principalId" :selected="selected" />
        <p v-if="route.query.id !== undefined && !selected" class="state-message" role="alert">公告链接无效。请选择列表中的公告。</p>
      </EntryAccess>
    </SessionBoundary>
  </div>
</template>
