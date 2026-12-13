<script setup lang="ts">
import type { BanDetail } from '~/utils/bans'
defineProps<{ ban: BanDetail }>()
</script>
<template>
  <div class="ban-facts">
    <p>封禁 {{ ban.banId }} · {{ ban.state }} · 已检查版本 {{ ban.revision }}</p>
    <p>目标主体 {{ ban.principalId }} · 实际施加人 {{ ban.creatorId }}</p>
    <p>封禁理由：<RetainedText :text="ban.reason" :expired="ban.expiredTextFields?.includes('reason')" />
    </p>
    <p>建立 {{ ban.createdAt }} · 到期 {{ ban.expiresAt ?? '无限期' }}</p>
    <p v-if="ban.endedAt">结束 {{ ban.endedAt }} · 操作人 {{ ban.endingActorId ?? 'SYSTEM' }} · <RetainedText :text="ban.endingReason" :expired="ban.expiredTextFields?.includes('endingReason')" absent="自然到期" />
    </p>
    <p>邮件渠道 {{ ban.emailStatus }}，没有发送或排队邮件。封禁与白名单权益独立，记录不是游戏断开或准入执行回执。</p>
  </div>
</template>
<style scoped>
.ban-facts {
  display: grid;
  gap: 12px;
  overflow-wrap: anywhere;
}
</style>
