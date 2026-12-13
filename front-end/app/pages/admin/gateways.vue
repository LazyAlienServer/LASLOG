<script setup lang="ts">
import { fetchGateways } from '~/utils/gateways'
import type { GatewaySummary } from '~/utils/gateways'
import type { ExecutionReference } from '~/utils/game-execution'

definePageMeta({ middleware: ['session'] })
useHead({ title: '网关管理 · LAS LOG' })
const rows = shallowRef<GatewaySummary[] | null>(null)
const checked = shallowRef<GatewaySummary | null>(null)
const busy = ref(false)
const error = ref('')
const execution = shallowRef<ExecutionReference | null>(null)
const endpointInspection = ref(true)
watch(
  () => checked.value?.gatewayId,
  () => {
    endpointInspection.value = true
    execution.value = checked.value ? { kind: 'GATEWAY', reference: checked.value.gatewayId } : null
  },
)
let live = true

async function load() {
  if (busy.value) return
  rows.value = null
  checked.value = null
  busy.value = true
  error.value = ''
  try {
    const result = await fetchGateways()
    if (live) rows.value = result
  } catch {
    if (live) error.value = '暂时无法确认网关列表。请检查当前权限与服务后重读。'
  } finally {
    busy.value = false
  }
}

onBeforeUnmount(() => {
  live = false
})
</script>

<template>
  <ManagementArea title="网关管理" description="登记 Velocity，自动发现连接端点，再绑定业务服务器。">
    <div class="stack-cards">
      <WorkspaceCard title="接入网关" icon="key">
        <RecentPasswordPanel return-to="/admin/gateways" />
        <GatewayRegistrationPanel />
      </WorkspaceCard>
      <WorkspaceCard title="已登记网关" icon="network">
        <template #action>
          <button class="button secondary" :disabled="busy" @click="load">读取网关列表</button>
        </template>
        <p v-if="rows === null">明确读取已登记网关。服务器范围由端点业务绑定建立。</p>
        <p v-else-if="rows.length === 0" class="state-message">当前没有已登记的网关。</p>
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
              <tr v-for="row in rows" :key="row.gatewayId">
                <td>
                  <strong>{{ row.name }}</strong>
                  <small class="mono-value">{{ row.gatewayId }}</small>
                </td>
                <td>
                  <span class="status-tag">{{ row.state }}</span>
                </td>
                <td>{{ row.serverIds.length }} 项</td>
                <td>
                  <button class="button secondary" @click="checked = row">检查 {{ row.name }}</button>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <p v-if="error" role="alert">{{ error }}</p>
      </WorkspaceCard>
      <WorkspaceCard v-if="checked" title="端点绑定与执行状态" icon="activity">
        <p>{{ checked.name }} · 已读版本 {{ checked.revision }}（凭据操作须另读当前详情）</p>
        <p class="mono-value">{{ checked.serverIds.join('、') || '没有服务器范围' }}</p>
        <GatewayCredentialPanel
          :key="checked.gatewayId"
          :gateway-id="checked.gatewayId"
          @inspected="checked = $event; endpointInspection = true"
          @invalidated="endpointInspection = false"
          @execution="execution = $event"
        />
        <GatewayEndpointPanel
          v-if="checked.state === 'ACTIVE' && endpointInspection"
          :key="checked.gatewayId"
          :gateway-id="checked.gatewayId"
          @execution="execution = $event"
        />
        <p v-else-if="!endpointInspection">凭据操作后的端点状态需重新确认。请先读取当前网关详情。</p>
        <GameExecutionState
          v-if="execution"
          :key="`${execution.reference}:${execution.initialState ?? 'unknown'}`"
          :checked="execution"
        />
      </WorkspaceCard>
      <WorkspaceCard v-else title="凭据管理" icon="key">
        <p>请先选择网关并读取当前详情。新凭据仅在首次交付时显示，历史秘密不可恢复。</p>
      </WorkspaceCard>
    </div>
  </ManagementArea>
</template>
