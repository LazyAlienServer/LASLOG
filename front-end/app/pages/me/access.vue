<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '我的访问资格 · LAS LOG' })
</script>

<template>
  <PersonalArea title="我的访问资格与连接记录" description="查看独立访客授权与权限来源，服务器权益请在对应服务器中检查。">
    <EntryAccess v-slot="{ entry }">
      <div class="stack-cards">
        <WorkspaceCard title="访客授权" icon="key">
          <VisitorAssignmentPanel :administrator="false" />
        </WorkspaceCard>
        <WorkspaceCard title="权限来源说明" icon="shield">
          <AuthorizationPanel v-if="entry.principalId" :administrator="false" :own-principal-id="entry.principalId" />
        </WorkspaceCard>
        <WorkspaceCard title="Minecraft 连接记录" icon="activity">
          <MinecraftConnectionPanel :key="entry.principalId ?? undefined" view-only />
        </WorkspaceCard>
      </div>
    </EntryAccess>
  </PersonalArea>
</template>
