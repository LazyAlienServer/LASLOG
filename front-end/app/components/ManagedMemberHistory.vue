<script setup lang="ts">
import { fetchMemberConnections, fetchMemberGames, fetchMemberProjects, fetchMemberWorks } from '~/utils/managed-members'
import { protectedLocalTime } from '~/utils/protected-page'
import { gameDuration } from '~/utils/profile-activity'

defineProps<{ principalId: string; games: boolean }>()
const second = ref(false)
</script>

<template>
  <section class="entry-panel" :aria-label="games ? '游戏账号' : '项目与作品'">
    <div class="member-choice">
      <button class="button secondary" type="button" :aria-pressed="!second" @click="second = false">{{ games ? '当前绑定' : '项目关系' }}</button>
      <button class="button secondary" type="button" :aria-pressed="second" @click="second = true">{{ games ? '已确认连接记录' : '发布与署名' }}</button>
    </div>
    <template v-if="games">
      <p>绑定和默认展示不是服务器准入。连接记录只显示本人已确认且仍在保留期内的事实，不展示网络地址或连接凭据。</p>
      <ManagedMemberWindow v-if="!second" :load="cursor => fetchMemberGames(principalId, cursor)" empty="没有当前 Minecraft 绑定。">
        <template #default="{ rows }">
          <ul class="entry-form">
            <li v-for="(row, index) in rows" :key="index">
              <strong>{{ row.gameName ?? '尚无确认游戏名' }}</strong> · {{ row.mode === 'PREMIUM' ? '正版凭据' : '离线身份' }}<span v-if="row.defaultDisplay"> · 默认展示</span> · 绑定于 {{ protectedLocalTime(row.linkedAt) }}
              <div v-if="row.lastObservedAt">最近确切观测：{{ protectedLocalTime(row.lastObservedAt) }}</div>
              <div v-if="row.playtimeSeconds !== null">当前绑定已记录游玩：{{ gameDuration(row.playtimeSeconds) }}</div>
            </li>
          </ul>
        </template>
      </ManagedMemberWindow>
      <ManagedMemberWindow v-else :load="cursor => fetchMemberConnections(principalId, cursor)" empty="没有处于保留期内的已确认连接记录。">
        <template #default="{ rows }">
          <ul class="entry-form">
            <li v-for="(row, index) in rows" :key="index">
              {{ row.mode === 'PREMIUM' ? '正版凭据' : '离线身份' }} · 确认于 {{ protectedLocalTime(row.confirmedAt) }}
              <span v-if="row.endedAt"> · LAS LOG 记录结束于 {{ protectedLocalTime(row.endedAt) }}</span><span v-else> · 无已保存的结束记录（不表示仍在线）</span>
            </li>
          </ul>
        </template>
      </ManagedMemberWindow>
    </template>
    <template v-else>
      <ManagedMemberWindow v-if="!second" :load="cursor => fetchMemberProjects(principalId, cursor)" empty="没有当前可读的项目负责或参与记录。">
        <template #default="{ rows }">
          <ul class="entry-form">
            <li v-for="row in rows" :key="row.projectId">
              <NuxtLink class="text-link" :to="`/projects/${row.projectId}`" no-prefetch>{{ row.name }}</NuxtLink>
              <span v-if="row.owner"> · 负责人</span><span v-if="row.participant"> · 参与者</span><span v-if="row.lifecycle === 'ARCHIVED'"> · 已归档</span>
            </li>
          </ul>
        </template>
      </ManagedMemberWindow>
      <ManagedMemberWindow v-else :load="cursor => fetchMemberWorks(principalId, cursor)" empty="没有当前可读的已发布作品及仍保留的发布或署名记录。">
        <template #default="{ rows }">
          <ul class="entry-form">
            <li v-for="row in rows" :key="row.workId">
              <NuxtLink class="text-link" :to="`/works/${row.workId}`" no-prefetch>{{ row.title }}</NuxtLink>
              <span v-if="row.publishedBy"> · 曾发布</span><span v-if="row.author"> · 作者署名</span><span v-if="row.contributor"> · 贡献者署名</span>
            </li>
          </ul>
        </template>
      </ManagedMemberWindow>
    </template>
  </section>
</template>

<style scoped>
.member-choice {
  display: flex;
  flex-wrap: wrap;
  gap: .5rem;
}

.member-choice .button[aria-pressed="true"] {
  border-color: var(--color-primary);
  font-weight: 600;
}
</style>
