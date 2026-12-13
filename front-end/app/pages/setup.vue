<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '主机设置与恢复 · LAS LOG' })
</script>

<template>
  <div class="area-page">
    <PageHeading
      eyebrow="HOST SETUP / 主机确认流程"
      title="设置与受限恢复"
      description="首位管理员通过主机确认建立。SSO 管理身份不会自动成为 LAS LOG 管理员。"
    />
    <SessionBoundary return-to="/setup">
      <div class="content-two-columns">
        <WorkspaceCard title="浏览器步骤" icon="shield">
          <RecentPasswordPanel return-to="/setup" />
          <HostRecoveryPanel />
        </WorkspaceCard>
        <WorkspaceCard title="准备好主机环境" icon="key">
          <ol class="step-list">
            <li>
              <strong>预配审计与操作员权限</strong>
              <p>在所属主机使用受保护审计环境与已识别的交互控制台。</p>
            </li>
            <li>
              <strong>签发并绑定领取凭据</strong>
              <p>凭据只交付一次、十分钟有效，绑定本身不授予权限。</p>
            </li>
            <li>
              <strong>核对、确认、激活</strong>
              <p>主机确认后回到原浏览器明确激活；恢复模式权限受限。</p>
            </li>
          </ol>
          <NuxtLink class="text-link" to="/workspace">回到工作台</NuxtLink>
        </WorkspaceCard>
      </div>
    </SessionBoundary>
  </div>
</template>
