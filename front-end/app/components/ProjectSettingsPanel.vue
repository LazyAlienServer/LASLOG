<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import type { ProjectGovernance } from '~/utils/projects'
import { fetchProjectVisibility, fetchProjectAdmission, changeProjectVisibility, changeProjectAdmission, changeProjectArchive, fetchSettingsOperationByKey, interveneProjectSettings } from '~/utils/project-settings'
import type { ProjectVisibility, ProjectAdmission, SettingsReceipt, SettingsAction } from '~/utils/project-settings'
import type { InterventionContext } from '~/utils/project-owners'
const props = defineProps<{ checked: ProjectGovernance, disabled?: boolean, intervention?: boolean }>()
const emit = defineEmits<{ changed: [] }>()
type Action = 'VISIBILITY' | 'ADMISSION' | 'ARCHIVE' | 'RESTORE'
interface Command { checked: ProjectGovernance, action: Action, visibility: ProjectVisibility | null, admission: ProjectAdmission | null, nextVisibility: ProjectVisibility['visibility'], enabled: boolean, intervention: boolean, context: InterventionContext, reason: string, key: string }
const visibility = shallowRef<ProjectVisibility | null>(null); const admission = shallowRef<ProjectAdmission | null>(null)
const action = ref<Action>('VISIBILITY'); const nextVisibility = ref<ProjectVisibility['visibility']>('PROJECT_PRIVATE'); const enabled = ref(false)
const context = ref<InterventionContext>('OWNER_REQUEST'); const reason = ref('')
const command = shallowRef<Command | null>(null); const receipt = shallowRef<SettingsReceipt | null>(null)
const confirmed = ref(false); const busy = ref(false); const retryConfirmed = ref(false); const error = ref(''); let generation = 0
function clear() { generation++; visibility.value = null; admission.value = null; command.value = null; receipt.value = null; confirmed.value = false; retryConfirmed.value = false; busy.value = false; error.value = '' }
async function inspect() {
  if (busy.value || props.disabled || command.value) return
  const current = ++generation; visibility.value = null; admission.value = null; confirmed.value = false; busy.value = true; error.value = ''
  try {
    if (action.value === 'VISIBILITY') { const result = await fetchProjectVisibility(props.checked.projectId); if (result.managementVersion !== props.checked.managementVersion || result.ownerSetVersion !== props.checked.ownerSetVersion) throw new Error('Changed project'); if (current === generation) { visibility.value = result; nextVisibility.value = result.visibility === 'MEMBER_VISIBLE' ? 'PROJECT_PRIVATE' : 'MEMBER_VISIBLE' } }
    if (action.value === 'ADMISSION') { const result = await fetchProjectAdmission(props.checked.projectId); if (result.managementVersion !== props.checked.managementVersion || result.ownerSetVersion !== props.checked.ownerSetVersion) throw new Error('Changed project'); if (current === generation) { admission.value = result; enabled.value = !result.enabled } }
  }
  catch { if (current === generation) error.value = '当前稳定设置或治理版本不可确认，请重新检查项目。' }
  finally { if (current === generation) busy.value = false }
}
function expected(original: Command): SettingsAction { return original.action === 'VISIBILITY' ? 'PROJECT_VISIBILITY_CHANGED' : original.action === 'ADMISSION' ? 'PROJECT_VISITOR_ADMISSION_CHANGED' : original.action === 'RESTORE' ? 'PROJECT_RESTORED' : 'PROJECT_ARCHIVED' }
async function submit(retry = false) {
  if (busy.value) return
  const original = retry ? command.value : !props.disabled && confirmed.value && !command.value ? { checked: props.checked, action: action.value, visibility: visibility.value, admission: admission.value, nextVisibility: nextVisibility.value, enabled: enabled.value, intervention: !!props.intervention, context: context.value, reason: reason.value, key: crypto.randomUUID() } : null
  if (!original || (retry && !retryConfirmed.value)) return
  const current = ++generation; command.value = original; busy.value = true; confirmed.value = false; retryConfirmed.value = false; receipt.value = null; error.value = ''; emit('changed')
  try {
    const result = original.intervention ? await interveneProjectSettings(original.checked, original.action === 'VISIBILITY' ? 'visibility' : original.action === 'ADMISSION' ? 'visitor-admission' : original.action === 'ARCHIVE' ? 'archive' : 'restore', { visibility: original.nextVisibility, enabled: original.enabled }, original.context, original.reason, original.key) : original.action === 'VISIBILITY' && original.visibility ? await changeProjectVisibility(original.visibility, original.nextVisibility, true, original.key) : original.action === 'ADMISSION' && original.admission ? await changeProjectAdmission(original.admission, original.enabled, original.key) : original.action === 'ARCHIVE' || original.action === 'RESTORE' ? await changeProjectArchive(original.checked, original.action === 'RESTORE', original.key) : null
    if (!result) throw new Error('Inspect settings before mutation')
    if (current === generation) { receipt.value = result; command.value = null; visibility.value = null; admission.value = null }
  }
  catch (value) { if (current === generation) { if (value instanceof ApiFailure && value.kind === 'http' && value.status !== null && value.status < 500) { command.value = null; visibility.value = null; admission.value = null; error.value = '当前权限、生命周期或版本拒绝操作，请重新检查确认；没有自动重放。' } else error.value = '设置结果未确认，可能已提交；保留原命令只供原键读取或明确重试。' } }
  finally { if (current === generation) busy.value = false }
}
async function lookup() { if (!command.value || busy.value) return; const original = command.value; const current = ++generation; busy.value = true; error.value = ''; try { const result = await fetchSettingsOperationByKey(original.key, original.checked.projectId, expected(original), null); if (current === generation) { receipt.value = result; command.value = null; emit('changed') } } catch (value) { if (current === generation) { if (value instanceof ApiFailure && [401, 403].includes(value.status ?? 0)) command.value = null; error.value = '原设置回执尚不可读，不代表未提交；没有新命令。' } } finally { if (current === generation) busy.value = false } }
watch(action, () => { visibility.value = null; admission.value = null; confirmed.value = false })
watch([context, reason], () => { confirmed.value = false })
watch([nextVisibility, enabled], () => { confirmed.value = false })
watch(() => props.checked, clear, { flush: 'sync' })
onBeforeUnmount(clear)
</script>

<template>
  <section class="entry-panel" aria-labelledby="project-settings-heading" :aria-busy="busy">
    <h3 id="project-settings-heading">负责人可见性、访客准入与归档</h3><p>只有两种可见性，无匿名公开。扩大到全体活跃平台成员必须明确影响确认；普通负责人变更不额外要求理由或密码。访客同时需要本项目准入及平台明确grant，两者不能互相代替。</p>
    <div v-if="intervention" class="entry-confirm"><h4>平台明确设置干预（不是负责人普通编辑）</h4><label for="project-settings-context">干预背景</label><select id="project-settings-context" v-model="context" :disabled="busy || disabled || !!command"><option value="VIOLATION">违规</option><option value="SECURITY_EVENT">安全事件</option><option value="OWNER_UNAVAILABLE">负责人不可用</option><option value="DISPUTE">争议</option><option value="OWNER_REQUEST">负责人请求</option></select><label for="project-settings-reason">明确干预理由（必填单行，最多512码点）</label><input id="project-settings-reason" v-model="reason" :disabled="busy || disabled || !!command" autocomplete="off" /><p>独立平台干预接口保留影响确认、版本、通知与审计，不冒用负责人接口，不增加普通设置密码门槛。</p></div>
    <label for="project-settings-action">负责人设置操作</label><select id="project-settings-action" v-model="action" :disabled="busy || disabled || !!command"><option value="VISIBILITY">改变可见性</option><option value="ADMISSION">改变访客准入</option><option v-if="checked.lifecycle === 'ACTIVE'" value="ARCHIVE">归档为只读</option><option v-if="checked.lifecycle === 'ARCHIVED'" value="RESTORE">恢复原项目</option></select>
    <button v-if="action === 'VISIBILITY' || action === 'ADMISSION'" class="button secondary" :disabled="busy || disabled || !!command" @click="inspect">检查所选项目稳定设置</button>
    <form v-if="!command && ((action === 'VISIBILITY' && visibility) || (action === 'ADMISSION' && admission) || action === 'ARCHIVE' || action === 'RESTORE')" class="entry-confirm" @submit.prevent="submit()"><template v-if="visibility && action === 'VISIBILITY'"><p>原可见性 {{ visibility.visibility }} · 版本 {{ visibility.managementVersion }}</p><label for="project-next-visibility">新的项目可见性</label><select id="project-next-visibility" v-model="nextVisibility" :disabled="busy || disabled"><option value="MEMBER_VISIBLE">MEMBER_VISIBLE（全体活跃平台成员）</option><option value="PROJECT_PRIVATE">PROJECT_PRIVATE（当前项目成员／获准访客）</option></select></template><template v-if="admission && action === 'ADMISSION'"><p>原访客准入 {{ admission.enabled ? '开' : '关' }}。关闭立即拒后续访客读取，但不删除已有grant或延长截止；打开不自动grant。</p><label class="checkbox-label"><input v-model="enabled" type="checkbox" :disabled="busy || disabled" />开启所选项目访客内容准入</label></template><p v-if="action === 'ARCHIVE'">归档只读、保原可见性，不启动30天删除倒计时。</p><p v-if="action === 'RESTORE'">恢复不新增成员或授权，独立暂停与删除执行状态仍由服务端检查。</p><label class="checkbox-label"><input v-model="confirmed" type="checkbox" :disabled="busy || disabled" />确认对已检查版本执行所选设置，理解扩大受众／访客双门槛或归档影响。</label><button class="button secondary" :disabled="busy || disabled || !confirmed">明确提交负责人项目设置</button></form>
    <div v-if="command" class="entry-confirm"><p>保留原设置命令 {{ command.action }}，只在内存。</p><button class="button secondary" :disabled="busy" @click="lookup">按原操作键只读检查项目设置</button><label class="checkbox-label"><input v-model="retryConfirmed" type="checkbox" :disabled="busy" />确认只重试同一原设置、影响、版本与操作键。</label><button class="button secondary" :disabled="busy || !retryConfirmed" @click="submit(true)">明确重试原项目设置</button><button class="button secondary" :disabled="busy" @click="clear">放弃内存设置命令（不撤回已提交结果）</button></div>
    <p v-if="receipt" role="status">原设置回执 {{ receipt.action }} · {{ receipt.operationId }}。请重查当前治理；通知意图不等投递。</p><p v-if="busy" role="status">正在明确检查或提交项目设置。</p><p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
