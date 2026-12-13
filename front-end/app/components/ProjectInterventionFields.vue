<script setup lang="ts">
import type { InterventionContext } from '~/utils/project-owners'
defineProps<{ idPrefix: string, disabled?: boolean }>()
const context = defineModel<InterventionContext>('context', { required: true })
const reason = defineModel<string>('reason', { required: true })
</script>

<template>
  <div class="entry-confirm">
    <h4>平台明确干预（独立于普通负责人治理）</h4>
    <label :for="`${idPrefix}-context`">具体干预背景</label>
    <select :id="`${idPrefix}-context`" v-model="context" :disabled="disabled">
      <option value="VIOLATION">违规</option>
      <option value="SECURITY_EVENT">安全事件</option>
      <option value="OWNER_UNAVAILABLE">负责人不可用</option>
      <option value="DISPUTE">争议</option>
      <option value="OWNER_REQUEST">负责人请求</option>
    </select>
    <label :for="`${idPrefix}-reason`">明确干预理由（必填单行，最多512码点）</label>
    <input :id="`${idPrefix}-reason`" v-model="reason" :disabled="disabled" autocomplete="off" />
    <p>使用独立平台干预接口，当前权限、精确版本、理由、负责人通知与审计都重新检查；不冒充负责人，也不自动解除只读或删除状态。</p>
  </div>
</template>
