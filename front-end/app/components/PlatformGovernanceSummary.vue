<script setup lang="ts">
import { protectedLocalTime } from '~/utils/protected-page'
import type { GovernanceRow } from '~/utils/platform-governance'

defineProps<{ row: GovernanceRow; compact?: boolean }>()
const classifications: Record<string, string> = { LONG_TERM: '长期型', ENGINEERING: '工程型', PERSONAL: '个人作品', PROJECT: '项目作品' }
const states: Record<string, string> = { ACTIVE: '正常', ARCHIVED: '已归档', PUBLISHED: '已发布', DRAFT: '草稿' }
</script>

<template>
  <dl class="governance-summary">
    <div><dt>类型</dt><dd>{{ row.kind ? classifications[row.kind] : '未分类' }}<template v-if="row.project"> · {{ row.project }}</template></dd></div>
    <div><dt>{{ row.count !== null ? '负责人' : '作者' }}</dt><dd>{{ row.byline ?? '未显示' }}</dd></div>
    <div v-if="row.count !== null"><dt>当前成员</dt><dd>{{ row.count }}</dd></div>
    <div><dt>状态</dt><dd>{{ states[row.state] }}<template v-if="row.suspended"> · 已暂停</template><template v-if="row.deleting"> · 删除待处理</template></dd></div>
    <div><dt>受众</dt><dd>{{ row.communityVisible ? '当前社区可见' : row.visibility === 'MEMBER_VISIBLE' ? '当前非社区可见' : '私密' }}</dd></div>
    <div v-if="!compact"><dt>{{ row.count !== null ? '创建于' : '更新于' }}</dt><dd><time :datetime="row.at">{{ protectedLocalTime(row.at) }}</time></dd></div>
  </dl>
</template>

<style scoped>
.governance-summary {
  display: flex;
  flex-wrap: wrap;
  gap: .45rem 1.15rem;
  margin: 0;
}

.governance-summary dt { font-size: .875rem; }
.governance-summary dd { margin: 0; }
</style>
