<script setup lang="ts">
import { adminReference } from '~/utils/admin-history'

definePageMeta({ middleware: ['session'] })
useHead({ title: '邀请管理 · LAS LOG' })
const route = useRoute()
const invitation = computed(() => adminReference(route.query.invitation) ? route.query.invitation : null)
const historyRevision = ref(0)
</script>

<template>
  <ManagementArea title="邀请管理" description="按身份签发邀请，检查历史兑换和附带权益的独立激活结果。">
    <div class="stack-cards">
      <WorkspaceCard v-if="!invitation" title="平台入站邀请" icon="ticket">
        <RecentPasswordPanel return-to="/admin/invitations" />
        <InvitationAdministration />
      </WorkspaceCard>
      <WorkspaceCard v-show="!invitation" title="邀请历史" icon="ticket">
        <InvitationHistoryPanel :active="!invitation" :revision="historyRevision" />
      </WorkspaceCard>
      <WorkspaceCard v-if="invitation" title="邀请详情" icon="ticket">
        <InvitationHistoryDetail :key="invitation" :invitation-id="invitation" @revoked="historyRevision++" />
      </WorkspaceCard>
    </div>
  </ManagementArea>
</template>
