<script setup lang="ts">
import { normalizeConnectionAddress, normalizeServerDisplayFields, normalizeServerLinks, normalizeServerText, validServerAppointment, validServerReason } from '~/utils/servers'
import type { ManagedServerDetail, ServerDetail, ServerDisplayField, ServerLink, ServerPresentationSettings, ServerRole } from '~/utils/servers'

const props = defineProps<{
  checked: ManagedServerDetail | null
  roles: ServerRole[]
  initialAssignment: string
  platform: boolean
  busy: boolean
  visible: boolean
}>()
const emit = defineEmits<{
  edited: []
  edit: [operation: 'PROFILE' | 'RULES' | 'LINKS', name: string, summary: string, rules: string, links: ServerLink[]]
  intake: [intake: ServerDetail['intake'], reason: string]
  presentation: [settings: ServerPresentationSettings]
  role: [principal: string, expires: string, reason: string, assignment: string | null]
}>()

const operation = ref<'PROFILE' | 'PRESENTATION' | 'RULES' | 'LINKS' | 'INTAKE' | 'ASSIGN' | 'REVOKE'>('PROFILE')
const intake = ref<'OPEN' | 'PAUSED'>('PAUSED')
const name = ref('')
const summary = ref('')
const rules = ref('')
const links = ref<ServerLink[]>([])
const override = ref(false)
const address = ref('')
const fields = ref<ServerDisplayField[]>([])
function moveField(index: number, step: -1 | 1) {
  const target = index + step
  if (props.busy || target < 0 || target >= fields.value.length) return
  const row = fields.value[index]!
  fields.value[index] = fields.value[target]!
  fields.value[target] = row
}
const principal = ref('')
const expires = ref('')
const reason = ref('')
const assignment = ref('')
const confirmed = ref(false)
const risky = computed(() => operation.value === 'ASSIGN' || operation.value === 'REVOKE')
const selectedRole = computed(() =>
  props.roles.find(row => row.assignmentId === assignment.value && row.state === 'ACTIVE'),
)
const validDraft = computed(() => {
  try {
    if (operation.value === 'PROFILE') {
      normalizeServerText(name.value, 64, true, false)
      normalizeServerText(summary.value, 500, false, true)
    } else if (operation.value === 'PRESENTATION') {
      normalizeConnectionAddress(override.value ? address.value : null)
      normalizeServerDisplayFields(fields.value)
    } else if (operation.value === 'RULES') normalizeServerText(rules.value, 10000, true, true)
    else if (operation.value === 'LINKS') normalizeServerLinks(links.value)
    else if (!validServerReason(reason.value)) return false
    else if (operation.value === 'INTAKE') return intake.value === 'PAUSED' || !!props.checked?.rules
    else if (!props.platform) return false
    else if (operation.value === 'REVOKE') return !!selectedRole.value
    else return validServerAppointment(principal.value, expires.value)
    return true
  } catch {
    return false
  }
})

function save() {
  if (props.busy || props.checked?.state !== 'ACTIVE' || !confirmed.value || !validDraft.value) return
  confirmed.value = false
  if (operation.value === 'ASSIGN') emit('role', principal.value, expires.value, reason.value, null)
  else if (operation.value === 'REVOKE') {
    const row = selectedRole.value
    if (row) emit('role', row.principalId, '', reason.value, row.assignmentId)
  } else if (operation.value === 'INTAKE') emit('intake', intake.value, reason.value)
  else if (operation.value === 'PRESENTATION') emit('presentation', { connectionAddressOverride: override.value ? address.value : null, displayFields: fields.value })
  else emit('edit', operation.value, name.value, summary.value, rules.value, links.value)
}

// A conflict invalidates the version but keeps the local draft until an explicit reread.
let refreshing = false
watch(() => props.checked, detail => {
  confirmed.value = false
  if (!detail) return
  refreshing = true
  name.value = detail.name
  summary.value = detail.summary ?? ''
  rules.value = detail.rules ?? ''
  intake.value = detail.intake
  links.value = detail.links.map(row => ({ ...row }))
  override.value = detail.presentation.connectionAddressOverride !== null
  address.value = detail.presentation.connectionAddressOverride ?? ''
  fields.value = detail.presentation.displayFields.map(row => ({ ...row }))
  refreshing = false
}, { immediate: true })

watch(() => props.roles, roles => {
  if (props.platform && props.initialAssignment && roles.some(row => row.assignmentId === props.initialAssignment && row.state === 'ACTIVE')) {
    operation.value = 'REVOKE'
    assignment.value = props.initialAssignment
  }
})

watch(
  [operation, name, summary, rules, links, principal, expires, reason, assignment, intake, override, address, fields],
  () => {
    confirmed.value = false
    if (!refreshing) emit('edited')
  },
  { deep: true, flush: 'sync' },
)
</script>

<template>
  <form v-if="visible" class="entry-confirm" @submit.prevent="save">
    <p v-if="!checked">服务器版本尚未确认，不能提交。请明确重新读取。</p>
    <label for="server-operation">服务器配置操作</label>
    <select id="server-operation" v-model="operation" :disabled="busy">
      <option value="PROFILE">修改名称与简介</option>
      <option value="RULES">发布新规则版本</option>
      <option value="LINKS">替换资源链接</option>
      <option value="INTAKE">切换申请入口</option>
      <option value="PRESENTATION">设置连接地址与展示字段</option>
      <option v-if="platform" value="ASSIGN">任命固定服务器管理员</option>
      <option v-if="platform" value="REVOKE">撤销固定服务器管理员</option>
    </select>
    <template v-if="operation === 'PROFILE'">
      <label for="server-name">服务器名称（1–64字符）</label>
      <input id="server-name" v-model="name" :disabled="busy" autocomplete="off" />
      <label for="server-summary">服务器简介（可选，500字符）</label>
      <textarea id="server-summary" v-model="summary" :disabled="busy" rows="3" />
    </template>
    <template v-else-if="operation === 'PRESENTATION'">
      <label class="checkbox-label">
        <input v-model="override" type="checkbox" :disabled="busy" />为此服指定独立的公开连接地址
      </label>
      <p id="server-address-help">未指定则继承平台默认地址。只填玩家在 Minecraft 中使用的主机名或 IP，可带端口；不要填网址或内部网关端点。</p>
      <template v-if="override">
        <label for="server-address">玩家连接地址</label>
        <input id="server-address" v-model="address" :disabled="busy" aria-describedby="server-address-help" required autocomplete="off" spellcheck="false" />
      </template>
      <p>最多 6 个纯文本展示字段，按此处顺序展示。名称最多 64 字符且不能重复，内容最多 256 字符。</p>
      <fieldset v-for="(field, index) in fields" :key="index" class="server-link-editor">
        <legend>展示字段 {{ index + 1 }}</legend>
        <label :for="`server-field-label-${index}`">字段名称</label>
        <input :id="`server-field-label-${index}`" v-model="field.label" :disabled="busy" required autocomplete="off" />
        <label :for="`server-field-value-${index}`">字段内容</label>
        <input :id="`server-field-value-${index}`" v-model="field.value" :disabled="busy" required autocomplete="off" />
        <div class="actions">
          <button type="button" class="button secondary" :disabled="busy || index === 0" :aria-label="`上移展示字段 ${index + 1}`" @click="moveField(index, -1)">上移</button>
          <button type="button" class="button secondary" :disabled="busy || index === fields.length - 1" :aria-label="`下移展示字段 ${index + 1}`" @click="moveField(index, 1)">下移</button>
          <button type="button" class="button secondary" :disabled="busy" @click="fields.splice(index, 1)">移除展示字段 {{ index + 1 }}</button>
        </div>
      </fieldset>
      <button type="button" class="button secondary" :disabled="busy || fields.length >= 6" @click="fields.push({ label: '', value: '' })">添加展示字段</button>
    </template>
    <template v-else-if="operation === 'RULES'">
      <label for="server-rules">新规则正文（纯文本，10000字符）</label>
      <textarea id="server-rules" v-model="rules" :disabled="busy" rows="8" />
      <p>每次正文变更发布不可变新版本。这里不替玩家接受规则。</p>
    </template>
    <template v-else-if="operation === 'LINKS'">
      <p>最多20条名称64字符／HTTPS地址2048字符。空列表将清除现有链接；不会抓取或嵌入远程内容。</p>
      <fieldset v-for="(link, index) in links" :key="index" class="server-link-editor">
        <legend>资源链接 {{ index + 1 }}</legend>
        <label :for="`server-link-label-${index}`">链接名称</label>
        <input :id="`server-link-label-${index}`" v-model="link.label" :disabled="busy" autocomplete="off" />
        <label :for="`server-link-url-${index}`">HTTPS链接地址</label>
        <input :id="`server-link-url-${index}`" v-model="link.url" :disabled="busy" type="url" autocomplete="off" />
        <button
          class="button secondary"
          type="button"
          :disabled="busy"
          @click="links.splice(index, 1)"
        >移除链接 {{ index + 1 }}</button>
      </fieldset>
      <button
        class="button secondary"
        type="button"
        :disabled="busy || links.length >= 20"
        @click="links.push({ label: '', url: '' })"
      >添加资源链接</button>
    </template>
    <template v-else-if="operation === 'INTAKE'">
      <label for="server-intake">新的申请入口</label>
      <select id="server-intake" v-model="intake" :disabled="busy">
        <option value="PAUSED">PAUSED · 暂停新申请</option>
        <option value="OPEN">OPEN · 开放新申请</option>
      </select>
      <p>开放前必须已有当前规则。暂停不关闭待处理申请，也不代表归档。</p>
      <label for="server-intake-reason">申请入口切换原因</label>
      <input id="server-intake-reason" v-model="reason" :disabled="busy" autocomplete="off" />
    </template>
    <template v-else>
      <p>仅普通平台管理员可任免。目标必须是已知且当前合资格的成员；此角色不可委派。提交时检查当前登录会话最近15分钟密码证据。</p>
      <template v-if="operation === 'ASSIGN'">
        <label for="server-role-principal">目标 LAS LOG 主体引用</label>
        <input id="server-role-principal" v-model="principal" :disabled="busy" autocomplete="off" />
        <label for="server-role-expiry">绝对到期时间（可选，UTC Z）</label>
        <input
          id="server-role-expiry"
          v-model="expires"
          :disabled="busy"
          autocomplete="off"
          aria-describedby="server-expiry-help"
        />
        <p id="server-expiry-help">例如 2027-01-01T00:00:00Z。留空为无绝对期限；暂停、撤销、成员降级仍会限制权限。</p>
      </template>
      <template v-else>
        <label for="server-role-assignment">撤销的当前管理员记录</label>
        <select id="server-role-assignment" v-model="assignment" :disabled="busy">
          <option value="">请选择</option>
          <option
            v-for="role in roles.filter(row => row.state === 'ACTIVE')"
            :key="role.assignmentId"
            :value="role.assignmentId"
          >{{ role.principalId }} · {{ role.assignmentId }}</option>
        </select>
      </template>
      <label for="server-role-reason">管理员任免原因（最多512字符）</label>
      <input id="server-role-reason" v-model="reason" :disabled="busy" autocomplete="off" />
    </template>
    <p v-if="!validDraft">{{ operation === 'PRESENTATION' ? '请检查连接地址、字段长度与重复名称，然后重新确认。' : '请检查当前动作的字段、长度、安全链接、已知目标与有效期。' }}</p>
    <label class="checkbox-label">
      <input v-model="confirmed" type="checkbox" :disabled="busy || !checked || !validDraft" />确认将所选操作提交到已检查的服务器与版本。</label>
    <button
      class="button primary"
      :disabled="busy || !checked || checked.state !== 'ACTIVE' || !confirmed || !validDraft"
    >{{ risky ? '明确提交服务器管理员变更' : '明确保存服务器配置' }}</button>
  </form>
  <ServerGatewayBindings v-if="visible && checked && platform" :key="checked.serverId" :server-id="checked.serverId" />
</template>

<style scoped>
.server-link-editor {
  display: grid;
  gap: 12px;
  min-width: 0;
  margin: 0;
  padding: 16px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
}
</style>
