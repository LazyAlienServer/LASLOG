<script setup lang="ts">
import { fetchGatewayDetail, fetchGatewayEndpoints, fetchGateways } from '~/utils/gateways'
import type { GatewayDetail, GatewayEndpoint, GatewaySummary } from '~/utils/gateways'
import type { ExecutionReference } from '~/utils/game-execution'

definePageMeta({ middleware: ['session'] })
useHead({ title: '网关管理 · LAS LOG' })
const route = useRoute()
const consoleRoot = useTemplateRef('consoleRoot')
const gateway = computed(() => typeof route.query.gateway === 'string'
  && /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/.test(route.query.gateway) ? route.query.gateway : null)
const endpoint = computed(() => typeof route.query.endpoint === 'string'
  && /^[A-Za-z0-9_-]{1,64}$/.test(route.query.endpoint) ? route.query.endpoint : undefined)
const session = useSession()
const sections = [
  { key: 'overview', label: '概览' },
  { key: 'endpoints', label: '端点管理' },
  { key: 'connections', label: '游戏连接' },
  { key: 'security', label: '凭据与安全' },
] as const
const section = ref<typeof sections[number]['key']>('overview')
const rows = shallowRef<GatewaySummary[] | null>(null)
const checked = shallowRef<GatewaySummary | null>(null)
const current = shallowRef<GatewayDetail | null>(null)
const inventory = shallowRef<GatewayEndpoint[] | null>(null)
const busy = ref(false)
const checking = ref(false)
const error = ref('')
const detailError = ref('')
const execution = shallowRef<ExecutionReference | null>(null)
const endpointInspection = ref(true)
const server = computed(() => typeof route.query.server === 'string' && /^[a-f0-9-]{36}$/.test(route.query.server) ? route.query.server : null)
const serverOnly = ref(!!server.value)
const visibleRows = computed(() => serverOnly.value && server.value
  ? rows.value?.filter(row => row.serverIds.includes(server.value!)) : rows.value)
const present = computed(() => inventory.value?.filter(row => row.present).length ?? 0)
const bindings = computed(() => inventory.value?.filter(row => row.serverId !== null).length ?? 0)
let generation = 0
let detailGeneration = 0

function choose(row: GatewaySummary | null) {
  detailGeneration++
  checked.value = row
  current.value = null
  inventory.value = null
  detailError.value = ''
  checking.value = false
  section.value = 'overview'
  endpointInspection.value = true
  execution.value = row ? { kind: 'GATEWAY', reference: row.gatewayId } : null
}

function inspected(value: GatewayDetail) {
  checked.value = value
  current.value = value
  endpointInspection.value = true
}

function invalidated() {
  detailGeneration++
  checking.value = false
  endpointInspection.value = false
  current.value = null
  inventory.value = null
  execution.value = null
}

async function inspect() {
  if (!checked.value || checking.value) return
  const gateway = checked.value.gatewayId
  const ticket = ++detailGeneration
  checking.value = true
  current.value = null
  inventory.value = null
  detailError.value = ''
  try {
    const value = await fetchGatewayDetail(gateway)
    if (ticket !== detailGeneration) return
    inspected(value)
    if (value.state === 'ACTIVE') {
      const result = await fetchGatewayEndpoints(gateway)
      if (ticket === detailGeneration) inventory.value = result
    }
  } catch {
    if (ticket !== detailGeneration) return
    detailError.value = '无法确认网关详情或端点。请检查当前权限并重读；这不代表没有端点。'
  } finally {
    if (ticket === detailGeneration) checking.value = false
  }
}

async function load() {
  if (busy.value) return
  const ticket = ++generation
  rows.value = null
  choose(null)
  busy.value = true
  error.value = ''
  try {
    const result = await fetchGateways()
    if (ticket === generation) rows.value = result
  } catch {
    if (ticket === generation) error.value = '暂时无法确认网关列表。请检查当前权限与服务后重读。'
  } finally {
    if (ticket === generation) busy.value = false
  }
}

watch([consoleRoot, gateway, endpoint], async ([root, id]) => {
  if (!root || !id) return
  choose(null)
  const ticket = detailGeneration
  checking.value = true
  try {
    const result = await fetchGatewayDetail(id)
    if (ticket !== detailGeneration) return
    choose(result)
    inspected(result)
    section.value = 'endpoints'
  } catch {
    if (ticket === detailGeneration) detailError.value = '无法确认链接中的网关。请重新读取网关列表并选择有权查看的网关。'
  } finally {
    if (ticket === detailGeneration) checking.value = false
  }
})

watch(() => session.state.value.status === 'authenticated' ? session.state.value.user.sub : null, () => {
  generation++
  rows.value = null
  busy.value = false
  error.value = ''
  choose(null)
}, { flush: 'sync' })
onBeforeUnmount(() => { generation++; detailGeneration++ })
</script>

<template>
  <ManagementArea title="网关管理" description="登记 Velocity，自动发现连接端点，再绑定业务服务器。">
    <div ref="consoleRoot" class="stack-cards">
      <p v-if="gateway && !checked && checking" role="status">正在读取链接中的网关…</p>
      <p v-if="gateway && !checked && detailError" role="status">{{ detailError }}</p>
      <WorkspaceCard title="接入网关" icon="key">
        <RecentPasswordPanel return-to="/admin/gateways" />
        <GatewayRegistrationPanel />
      </WorkspaceCard>
      <WorkspaceCard title="已登记网关" icon="network">
        <template #action>
          <button class="button secondary" :disabled="busy" @click="load">读取网关列表</button>
        </template>
        <label v-if="server" class="checkbox-label">
          <input v-model="serverOnly" type="checkbox" @change="choose(null)" />只查看已登记范围包含所选服务器的网关</label>
        <p v-if="rows === null">明确读取已登记网关。服务器范围由端点业务绑定建立。</p>
        <p v-else-if="!visibleRows?.length" class="state-message">{{ serverOnly ? '已读范围内没有匹配的网关。' : '当前没有已登记的网关。' }}</p>
        <div v-else class="table-scroll">
          <table>
            <thead>
              <tr>
                <th scope="col">网关</th>
                <th scope="col">状态</th>
                <th scope="col">服务器范围</th>
                <th scope="col">操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="row in visibleRows" :key="row.gatewayId">
                <td>
                  <strong>{{ row.name }}</strong>
                  <small class="mono-value">{{ row.gatewayId }}</small>
                </td>
                <td>
                  <span class="status-tag">{{ row.state }}</span>
                </td>
                <td>{{ row.serverIds.length }} 项</td>
                <td>
                  <button class="button secondary" @click="choose(row)">检查 {{ row.name }}</button>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <p v-if="error" role="alert">{{ error }}</p>
      </WorkspaceCard>
      <WorkspaceCard v-if="checked" :title="`${checked.name} · 网关详情`" icon="network">
        <div class="resource-tabs" role="group" aria-label="网关详情分区">
          <button
            v-for="tab in sections"
            :key="tab.key"
            type="button"
            :class="{ 'is-active': section === tab.key }"
            :aria-pressed="section === tab.key"
            @click="section = tab.key"
          >
            {{ tab.label }}
          </button>
        </div>
        <section v-if="section === 'overview'" class="entry-panel">
          <h3>网关概览</h3>
          <p>{{ checked.name }} · {{ checked.state === 'ACTIVE' ? '已登记' : '已终态撤销' }} · 已读版本 {{ checked.revision }}</p>
          <p class="mono-value">已读服务器范围：{{ checked.serverIds.join('、') || '没有服务器范围' }}</p>
          <button class="button secondary" type="button" :disabled="checking" @click="inspect">读取当前网关详情与端点</button>
          <p v-if="checking" role="status">正在读取网关详情与端点…</p>
          <p v-if="detailError" role="status">{{ detailError }}</p>
          <p v-if="current">凭据代次 {{ current.credentialGeneration }} · 不显示历史凭据</p>
          <details open>
            <summary>网关接入指南</summary>
            <ol class="gateway-steps">
              <li><strong>登记网关</strong>：登记记录已存在{{ checked.state === 'REVOKED' ? '（已终态撤销）' : '' }}。</li>
              <li><strong>保存一次性服务凭据</strong>：由运维人员手动确认；网页无法确认是否已安全保存，已签发的秘密不能重新读取。</li>
              <li><strong>配置 Velocity 插件</strong>：由运维人员在代理上配置并启动；网页无法确认。
                <a href="https://github.com/LazyAlienServer/LASVCPlugin/blob/v1.1.0-rc.2/docs/zh-CN/operations/configuration.md" target="_blank" rel="noopener noreferrer">查看插件配置说明（新标签页）</a>
              </li>
              <li><strong>检查端点上报</strong>：{{ inventory === null ? '尚未读取当前端点。' : `读取到 ${inventory.length} 个保留端点，${present} 个上报仍存在。` }} 上报不证明可连接。</li>
              <li><strong>绑定业务服务器</strong>：{{ inventory === null ? '尚未核对绑定。' : `${bindings} 个端点有业务绑定。` }}
                <button class="button secondary" type="button" @click="section = 'endpoints'">前往端点管理</button>
              </li>
            </ol>
          </details>
        </section>
        <template v-if="section === 'endpoints'">
          <GatewayEndpointPanel
            v-if="checked.state === 'ACTIVE' && endpointInspection"
            :key="checked.gatewayId"
            :gateway-id="checked.gatewayId"
            :preferred-endpoint="checked.gatewayId === gateway ? endpoint : undefined"
            @inventory="inventory = $event"
            @execution="execution = $event"
          />
          <p v-else-if="!endpointInspection">凭据操作后的端点状态需重新确认。请先读取当前网关详情。</p>
          <p v-else>网关已终态撤销，不再管理端点绑定。</p>
        </template>
        <MinecraftConnectionPanel v-if="section === 'connections'" :key="`connections:${checked.gatewayId}`" :gateway-id="checked.gatewayId" />
        <GatewayCredentialPanel
          v-show="section === 'security'"
          :key="checked.gatewayId"
          :gateway-id="checked.gatewayId"
          :shown="section === 'security'"
          @inspected="inspected"
          @invalidated="invalidated"
          @execution="execution = $event"
        />
        <GameExecutionState
          v-if="execution"
          :checked="execution"
          :section="section"
        />
      </WorkspaceCard>
      <WorkspaceCard v-else title="凭据管理" icon="key">
        <p>请先选择网关并读取当前详情。新凭据仅在首次交付时显示，历史秘密不可恢复。</p>
      </WorkspaceCard>
    </div>
  </ManagementArea>
</template>

<style scoped>
.gateway-steps {
  display: grid;
  gap: 12px;
  padding-inline-start: 24px;
}

.gateway-steps a {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  text-decoration: underline;
}

details > summary {
  cursor: pointer;
  min-height: 44px;
}
</style>
