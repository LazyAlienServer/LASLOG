<script setup lang="ts">
import type { AdminInvitation } from '~/utils/admin-history'
import { invitationKinds, invitationStates } from '~/utils/admin-history'
import { protectedLocalTime } from '~/utils/protected-page'

defineProps<{ invitation: AdminInvitation }>()
</script>

<template>
  <dl class="invitation-facts">
    <div><dt>邀请引用</dt><dd class="mono-value">{{ invitation.invitationId }}</dd></div>
    <div><dt>身份与状态</dt><dd>{{ invitationKinds[invitation.kind] }} · {{ invitationStates[invitation.state] }}</dd></div>
    <div><dt>签发人</dt><dd><NuxtLink v-if="invitation.issuerPrincipalId" class="text-link" :to="{ path: '/admin/members', query: { principalId: invitation.issuerPrincipalId } }">{{ invitation.issuerHandle ? `@${invitation.issuerHandle}` : invitation.issuerPrincipalId }}</NuxtLink><template v-else>不可显示</template></dd></div>
    <div v-if="invitation.targetPrincipalId"><dt>指定接收人</dt><dd><NuxtLink class="text-link" :to="{ path: '/admin/members', query: { principalId: invitation.targetPrincipalId } }">{{ invitation.targetPrincipalId }}</NuxtLink></dd></div>
    <div><dt>签发时间</dt><dd><time :datetime="invitation.createdAt">{{ protectedLocalTime(invitation.createdAt) }}</time></dd></div>
    <div><dt>兑换截止</dt><dd><time :datetime="invitation.expiresAt">{{ protectedLocalTime(invitation.expiresAt) }}</time></dd></div>
    <div><dt>使用情况</dt><dd>{{ invitation.redeemedCount }} / {{ invitation.maxRedemptions }}</dd></div>
    <div><dt>附带权益</dt><dd>{{ invitation.hasAttachments ? '有，按兑换人查看激活状态' : '无' }}</dd></div>
    <div v-if="invitation.revokedAt"><dt>撤销时间</dt><dd>{{ protectedLocalTime(invitation.revokedAt) }}<NuxtLink v-if="invitation.revokedByPrincipalId" class="text-link" :to="{ path: '/admin/members', query: { principalId: invitation.revokedByPrincipalId } }"> · 操作人</NuxtLink></dd></div>
  </dl>
</template>

<style scoped>
.invitation-facts {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 12rem), 1fr));
  gap: .6rem 1rem;
}

.invitation-facts dd {
  margin: 0;
  overflow-wrap: anywhere;
}
</style>
