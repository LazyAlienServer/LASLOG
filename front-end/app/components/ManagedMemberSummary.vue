<script setup lang="ts">
import type { GovernancePerson } from '~/utils/people'
import { personName } from '~/utils/known-principals'

defineProps<{ person: GovernancePerson; compact?: boolean }>()
</script>

<template>
  <div class="member-summary">
    <img v-if="!compact && person.hasAvatar" :src="`/api/v1/admin/people/${person.principalId}/thumbnail`" alt="" width="64" height="64" referrerpolicy="no-referrer" />
    <div>
      <h3>{{ personName(person) }}</h3>
      <p v-if="person.displayName && person.handle">@{{ person.handle }}</p>
      <dl>
        <div><dt>平台身份</dt><dd>{{ person.relationship === 'MEMBER' ? '正式成员' : '访客' }}<template v-if="person.administrator"> · 平台管理员</template></dd></div>
        <div><dt>平台访问</dt><dd>{{ person.suspended ? '已暂停' : '未暂停' }}</dd></div>
        <div><dt>资料状态</dt><dd>{{ person.initializationState === 'READY' ? '已初始化' : '待初始化' }}</dd></div>
        <div v-if="!compact"><dt>LAS LOG 主体引用</dt><dd class="mono-value">{{ person.principalId }}</dd></div>
      </dl>
    </div>
  </div>
</template>

<style scoped>
.member-summary {
  display: flex;
  align-items: flex-start;
  gap: 1rem;
  overflow-wrap: anywhere;
}

h3 { margin: 0; }

img {
  flex: none;
  border-radius: 1rem;
}

dl {
  display: flex;
  flex-wrap: wrap;
  gap: .5rem 1rem;
  margin: .5rem 0;
}

dt {
  color: var(--color-muted);
  font-size: .875rem;
}

dd { margin: 0; }
</style>
