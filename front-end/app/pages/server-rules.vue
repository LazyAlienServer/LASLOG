<script setup lang="ts">
import { serverQueueId } from '~/utils/server-queues'
definePageMeta({ middleware: ['session'] })
useHead({ title: '服务器规则 · LAS LOG' })
const session = useSession()
const state = session.state
const route = useRoute()
const target = computed(() => {
  const { serverId, applicationId } = route.query
  return typeof serverId === 'string' && serverQueueId(serverId) && typeof applicationId === 'string' && serverQueueId(applicationId)
    ? { serverId, applicationId } : null
})
</script>

<template>
  <div class="workspace-page">
    <PageHeading eyebrow="SERVER / 规则与历史检查" title="服务器规则" description="选择当前可参与服务器，或按已有引用读取本人的历史记录。">
      <template #actions>
        <NuxtLink class="button secondary" to="/servers">服务器列表</NuxtLink>
      </template>
    </PageHeading>
    <SessionPanel v-if="state.status !== 'authenticated'" return-to="/server-rules" />
    <WorkspaceCard v-else-if="target" title="本人原申请" icon="shield">
      <WhitelistApplicationPanel :key="target.serverId + target.applicationId" :checked-rules="null" :server-ref="target.serverId" :target-application="target.applicationId" focused />
      <NuxtLink class="button secondary" to="/server-rules">返回服务器规则</NuxtLink>
    </WorkspaceCard>
    <p v-else-if="Object.hasOwn(route.query, 'applicationId')" role="alert">白名单申请链接无效。</p>
    <section v-else class="workspace-card" aria-labelledby="rules-page-title">
      <h2 id="rules-page-title">当前规则与本人确认</h2>
      <p>每次提交由服务端重查身份、参与者范围和规则版本。</p>
      <ServerRulesPanel />
    </section>
  </div>
</template>
