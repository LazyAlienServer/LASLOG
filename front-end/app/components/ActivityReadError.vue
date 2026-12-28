<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { activityAccessDenied } from '~/utils/minecraft-activity'

const props = defineProps<{ error: unknown, subject: string }>()
defineEmits<{ retry: [] }>()
const profileRequired = computed(() => props.error instanceof ApiFailure && props.error.code === 'PROFILE_INITIALIZATION_REQUIRED')
const message = computed(() => {
  const { error, subject } = props
  if (profileRequired.value) return `请先完成本人资料初始化，再查看${subject}。`
  if (error instanceof ApiFailure) {
    if (error.status === 403) return `当前账号无权查看${subject}，或平台尚未开放活动统计。`
    if (error.status === 404) return `此统计范围已不可查看，或平台尚未开放活动统计。`
    if (error.status === 401) return `登录状态尚未确认，暂时无法读取${subject}。`
  }
  return `${subject}暂时无法读取。未把读取失败当作没有数据。`
})
</script>

<template>
  <div>
    <p class="notice warning" role="alert">{{ message }}</p>
    <NuxtLink v-if="profileRequired" class="button primary" to="/me/profile">前往本人资料初始化</NuxtLink>
    <button v-else-if="!activityAccessDenied(error)" class="button secondary" type="button" @click="$emit('retry')">重新读取{{ subject }}</button>
  </div>
</template>
