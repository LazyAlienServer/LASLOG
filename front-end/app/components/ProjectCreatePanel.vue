<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchProjectCreation } from '~/utils/projects'
import type { ProjectCreation } from '~/utils/projects'
import { createProject, fetchProjectProfileOperation, projectProfileText } from '~/utils/project-profile'
import type { ProjectProfileReceipt } from '~/utils/project-profile'
const emit = defineEmits<{ created: [] }>()
const eligibility = shallowRef<ProjectCreation | null>(null); const name = ref(''); const summary = ref('')
const confirmed = ref(false); const retryConfirmed = ref(false); const busy = ref(false); const error = ref('')
const command = shallowRef<{ name: string, summary: string | null, key: string } | null>(null); const receipt = shallowRef<ProjectProfileReceipt | null>(null)
let generation = 0
const valid = computed(() => { try { projectProfileText(name.value, summary.value); return true } catch { return false } })
async function inspect() {
  if (busy.value) return
  const current = ++generation; eligibility.value = null; confirmed.value = false; busy.value = true; error.value = ''
  try { const result = await fetchProjectCreation(); if (current === generation) eligibility.value = result }
  catch (value) { if (current === generation) { if (value instanceof ApiFailure && [401, 403].includes(value.status ?? 0)) command.value = null; error.value = '当前项目创建资格尚未确认，不代表没有资格；没有创建项目。' } }
  finally { if (current === generation) busy.value = false }
}
async function submit(retry = false) {
  if (busy.value) return
  let original = command.value
  if (retry) { if (!original || !retryConfirmed.value) return }
  else { if (!eligibility.value?.member || eligibility.value.creationSuspended || !confirmed.value || !valid.value || command.value) return; original = { ...projectProfileText(name.value, summary.value), key: crypto.randomUUID() } }
  if (!original) return
  const current = ++generation; command.value = original; receipt.value = null; eligibility.value = null; confirmed.value = false; retryConfirmed.value = false; busy.value = true; error.value = ''
  try { const result = await createProject(original.name, original.summary, original.key); if (current === generation) { receipt.value = result; command.value = null; name.value = ''; summary.value = ''; emit('created') } }
  catch (value) { if (current === generation) { if (value instanceof ApiFailure && value.kind === 'http' && value.status !== null && value.status < 500) { command.value = null; error.value = '创建被当前资格、限制或文本规则拒绝，请重新检查并明确确认；没有自动重放。' } else error.value = '项目创建结果未确认，可能已创建。请按原操作键只读检查，或明确重试相同原命令，不新建操作键。' } }
  finally { if (current === generation) busy.value = false }
}
async function lookup() {
  if (busy.value || !command.value) return
  const current = ++generation; busy.value = true; error.value = ''
  try { const result = await fetchProjectProfileOperation(command.value.key, 'PROJECT_CREATED'); if (current === generation) { receipt.value = result; command.value = null; name.value = ''; summary.value = ''; emit('created') } }
  catch (value) { if (current === generation) { if (value instanceof ApiFailure && [401, 403].includes(value.status ?? 0)) command.value = null; error.value = '尚未取得原创建回执，不代表没有创建；没有新命令。' } }
  finally { if (current === generation) busy.value = false }
}
function discard() { if (busy.value) return; generation++; command.value = null; eligibility.value = null; confirmed.value = false; retryConfirmed.value = false; name.value = ''; summary.value = ''; error.value = '' }
watch([name, summary], () => { confirmed.value = false })
onBeforeUnmount(() => { generation++; command.value = null; name.value = ''; summary.value = '' })
</script>

<template>
  <section class="entry-panel" aria-labelledby="project-create-heading" :aria-busy="busy">
    <h3 id="project-create-heading">创建项目</h3><p>当前活跃平台成员且未受项目创建限制才可创建。创建后为首位负责人及项目成员，不额外分配管理员；默认成员可见、访客准入关闭。没有新密码门槛。</p>
    <button class="button secondary" :disabled="busy" @click="inspect">检查本人项目创建资格</button><p v-if="eligibility">当前平台成员 {{ eligibility.member ? '是' : '否' }} · 创建暂停 {{ eligibility.creationSuspended ? '是' : '否' }}。资格只用于显示，提交时服务端重新检查。</p>
    <form v-if="!command" class="entry-confirm" @submit.prevent="submit()"><label for="project-create-name">项目名称（必填，1–64个Unicode码点）</label><input id="project-create-name" v-model="name" :disabled="busy" autocomplete="off" /><p>{{ [...name].length }} / 64 码点；单行纯文本，保留中文、标点与表情。</p><label for="project-create-summary">项目简介（可选纯文本，最多500个Unicode码点）</label><textarea id="project-create-summary" v-model="summary" rows="4" :disabled="busy" /><p>{{ [...summary].length }} / 500 码点；允许换行，空白简介清为未设置。</p><p v-if="!valid" role="note">名称和简介须符合Unicode码点长度及纯文本规则；不会截断补充平面字符或按HTML解释。</p><label class="checkbox-label"><input v-model="confirmed" type="checkbox" :disabled="busy || !valid || !eligibility?.member || eligibility.creationSuspended" />确认创建独立项目并成为首位负责人和成员，不创建冗余管理员或服务器关系。</label><button class="button primary" :disabled="busy || !valid || !confirmed || !eligibility?.member || eligibility.creationSuspended">明确创建项目</button></form>
    <div v-if="command" class="entry-confirm"><p>原创建名称：{{ command.name }}。原文本与操作键仅在内存保留；重试不会新建命令。</p><button class="button secondary" :disabled="busy" @click="lookup">按原操作键只读检查创建结果</button><label class="checkbox-label"><input v-model="retryConfirmed" type="checkbox" :disabled="busy" />确认只重试同一原名称、简介和操作键，不重复创建项目。</label><button class="button secondary" :disabled="busy || !retryConfirmed" @click="submit(true)">明确重试原项目创建</button><button class="button secondary" :disabled="busy" @click="discard">放弃内存创建命令（不撤回已创建结果）</button></div>
    <div v-if="receipt" role="status"><p>原创建回执 PROJECT_CREATED · {{ receipt.operationId }} · 项目 {{ receipt.projectId }}，不是当前资料或通知已投递。</p><NuxtLink :to="`/projects/${receipt.projectId}`" class="text-link">查看已创建项目当前资料</NuxtLink></div><p v-if="busy" role="status">正在明确检查或创建项目。</p><p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
