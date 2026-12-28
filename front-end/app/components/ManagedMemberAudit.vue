<script setup lang="ts">
import { fetchMemberAudit } from '~/utils/managed-members'
import { protectedLocalTime } from '~/utils/protected-page'

const props = defineProps<{ principalId: string }>()
const interval = shallowRef<{ from: string; until: string } | null>(null)
const outcomes = { SUCCEEDED: '已成功', DENIED: '已拒绝', UNAVAILABLE: '不可用' } as const
const actions: Record<string, string> = {
  ADMINISTRATOR_APPOINT: '任命平台管理员',
  ADMINISTRATOR_REVOKE: '撤销平台管理员任命',
  ADMINISTRATOR_CHANGE_ATTEMPT: '尝试变更平台管理员任命',
  PLATFORM_SUSPEND: '暂停平台访问',
  PLATFORM_ACCESS_CHANGE_ATTEMPT: '尝试变更平台访问',
  PLATFORM_RESTORE_ACCESS: '解除平台访问暂停',
  PLATFORM_DEMOTE: '结束平台成员关系',
}

function load(cursor: string | null) {
  if (cursor === null || !interval.value) {
    const until = Date.now() - 60_000
    interval.value = { from: new Date(until - 30 * 86_400_000).toISOString(), until: new Date(until).toISOString() }
  }
  return fetchMemberAudit(props.principalId, cursor, interval.value.from, interval.value.until)
}
</script>

<template>
  <section class="entry-panel" aria-label="治理记录">
    <p>按此人作为明确治理目标读取近 30 天（截至一分钟前）的保留事件。不会搜索此人作为操作人的活动，也不是各业务域的完整历史。</p>
    <ManagedMemberWindow :load="load" empty="此时间窗口内没有更多可显示的人员治理事件。" manual>
      <template #default="{ rows }">
        <ul class="entry-form">
          <li v-for="row in rows" :key="row.id">
            <strong>{{ actions[row.action] ?? row.action }}</strong> · {{ outcomes[row.outcome] }} · {{ protectedLocalTime(row.occurredAt) }}
          </li>
        </ul>
      </template>
    </ManagedMemberWindow>
    <NuxtLink class="text-link" :to="{ path: '/admin/audit', query: { targetKind: 'MEMBER', targetId: principalId } }" no-prefetch>查看或筛选此人的在线审计</NuxtLink>
  </section>
</template>
