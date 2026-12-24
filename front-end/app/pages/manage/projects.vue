<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '项目管理 · LAS LOG' })
</script>

<template>
  <ManagementArea title="项目管理" description="选择当前可管理的精确项目，再明确检查治理、本人权限及获准读取的成员关系。" :administrator="false">
    <EntryAccess v-slot="scope">
      <WorkspaceCard title="项目治理" icon="cube">
        <p>项目范围自治，服务器或SSO管理员身份不授予项目权限。每个治理动作先检查再明确提交，角色、共识、可见性、归档、暂停与永久删除各自独立；未来内容不伪装为已开放。</p>
        <ProjectSelectionPanel management :principal="scope.entry.principalId" />
      </WorkspaceCard>
      <WorkspaceCard v-if="scope.entry.administrator" title="平台新建项目限制与删除审阅" icon="shield">
        <ProjectPlatformSettingsPanel />
        <ProjectTombstonePanel />
      </WorkspaceCard>
    </EntryAccess>
  </ManagementArea>
</template>
