<script setup lang="ts">
import { announcementId } from '~/utils/announcements'

definePageMeta({ middleware: ['session'], dock: 'auto', keepSessionView: true })
const viewKey = useKeptSessionViewKey()
useHead({ title: '正式公告 · LAS LOG' })
const route = useRoute()
const selected = computed(() => announcementId(route.query.id) ? route.query.id.toLowerCase() : null)
</script>

<template>
  <div class="area-page">
    <PageHeading eyebrow="ANNOUNCEMENTS / 正式公告" title="正式公告" description="查看当前可读的平台、服务器和项目公告。阅读确认只对应当前修订。" />
    <SessionBoundary>
      <EntryAccess v-slot="{ entry }" :key="viewKey" initialized>
        <OwnerSearchResults section="ANNOUNCEMENTS">
          <AnnouncementBrowse v-if="entry.principalId" :key="entry.principalId" :principal-id="entry.principalId" :selected="selected" :member="entry.relationship === 'MEMBER'" :platform-allowed="entry.relationship === 'MEMBER' && entry.administrator" />
          <p v-if="route.query.id !== undefined && !selected" class="state-message" role="alert">公告链接无效。请选择列表中的公告。</p>
        </OwnerSearchResults>
      </EntryAccess>
    </SessionBoundary>
  </div>
</template>
