<script setup lang="ts">
definePageMeta({ middleware: ['session'] })
useHead({ title: '入站与邀请 · LAS LOG' })
</script>

<template>
  <PersonalArea title="入站与邀请" description="用已有 SSO 身份接受 LAS LOG 邀请。查看并确认，不会自动兑换。">
    <div class="content-two-columns">
      <WorkspaceCard title="确认平台关系" icon="ticket"><EntryPanel /></WorkspaceCard>
      <WorkspaceCard title="入站指南" icon="globe">
        <ol class="step-list">
          <li><strong>确认当前账号</strong><p>邀请接受后不能转移，请先检查你的 SSO 身份。</p></li>
          <li><strong>检查并接受邀请</strong><p>核对类型、期限和附带服务器规则；兑换不填写 QQ。</p></li>
          <li><strong>完善本人资料</strong><p>关系建立后再按提示补齐资料。保存不含凭据的邀请引用，可回来查看附带权益及规则变化。</p></li>
        </ol>
        <NuxtLink class="text-link" to="/setup">首次安装？进入主机设置</NuxtLink>
      </WorkspaceCard>
    </div>
  </PersonalArea>
</template>
