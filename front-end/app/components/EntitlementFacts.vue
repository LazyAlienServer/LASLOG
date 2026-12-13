<script setup lang="ts">
import type { EntitlementDetail } from '~/utils/entitlement-governance'
defineProps<{ detail: EntitlementDetail }>()
</script>

<template>
  <div class="entitlement-facts">
    <p>权益 {{ detail.entitlementId }} · {{ detail.state }} · 已检查版本 {{ detail.revision }}</p>
    <p>持有人主体引用：{{ detail.principalId }}</p>
    <p>来源：{{ detail.source === 'DIRECT_GRANT' ? '管理员直接授予' : detail.source === 'MEMBER_INVITATION' ? '成员邀请接受' : '申请批准' }}<span v-if="detail.applicationId"> · 来源申请 {{ detail.applicationId }}</span>
    </p>
    <template v-if="detail.invitation">
      <p>来源成员邀请：{{ detail.invitation.invitationId }} · 原签发者：{{ detail.invitation.issuerPrincipalId }}</p>
      <p>原签发理由：<RetainedText
          :text="detail.invitation.reason"
          :expired="detail.expiredTextFields?.includes('invitation.reason')"
        />
      </p>
      <p>接受时规则：{{ detail.invitation.rulesId }} · 版本 {{ detail.invitation.rulesVersion }}。此来源独立，旧访客权益没有转换或覆盖。</p>
    </template>
    <p>建立时资格来源：{{ detail.eligibility === 'VISITOR' ? '访客独立服务器资格' : '平台成员' }}。</p>
    <p v-if="detail.eligibility === 'VISITOR'">升级成员不转换此来源。最后一份支持到期或撤销时，本权益结束；新授权不复活旧记录。</p>
    <p>建立 {{ detail.createdAt }} · 到期 {{ detail.expiresAt ?? '无绝对期限' }}</p>
    <template v-if="detail.grant">
      <p>实际授予人：{{ detail.grant.grantorPrincipalId }} · {{ detail.grant.selfGrant ? '本人自授' : '授予其他主体' }}</p>
      <p>原始授予理由：<RetainedText :text="detail.grant.reason" :expired="detail.expiredTextFields?.includes('grant.reason')" />
      </p>
    </template>
    <template v-if="detail.ending">
      <p>原始结束动作：{{ detail.ending.action }} · {{ detail.ending.endedAt }}</p>
      <p>结束操作人：{{ detail.ending.actorPrincipalId }}</p>
      <p v-if="detail.ending.reason || detail.expiredTextFields?.includes('ending.reason')">原始结束理由：<RetainedText :text="detail.ending.reason" :expired="detail.expiredTextFields?.includes('ending.reason')" />
      </p>
      <p v-if="detail.ending.emailStatus">邮件渠道不可用（CHANNEL_UNAVAILABLE），没有发送或排队邮件。站内通知独立投递。</p>
    </template>
    <p v-else-if="detail.endedAt">结束 {{ detail.endedAt }}</p>
    <p>这是稳定存储事实；ACTIVE 仍须检查实际到期及当前资格，记录不是游戏侧准入或执行回执。</p>
  </div>
</template>

<style scoped>
.entitlement-facts {
  display: grid;
  gap: 12px;
  min-width: 0;
  overflow-wrap: anywhere;
}
</style>
