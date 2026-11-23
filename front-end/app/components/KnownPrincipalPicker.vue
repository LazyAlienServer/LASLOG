<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchEntitlementPrincipals } from '~/utils/known-principals'
import type { KnownPrincipal, KnownPrincipals } from '~/utils/known-principals'
const props = defineProps<{ serverId: string, disabled?: boolean }>()
const emit = defineEmits<{ selected: [value: KnownPrincipal], invalidated: [] }>()
const session = useSession(); const page = shallowRef<KnownPrincipals | null>(null); const busy = ref(false); const error = ref('')
let generation = 0
async function load(next = false) {
  if (busy.value || props.disabled || (next && !page.value?.nextCursor)) return
  const cursor = next ? page.value!.nextCursor : null; const scope = props.serverId; const current = ++generation; page.value = null; busy.value = true; error.value = ''; emit('invalidated')
  try { const result = await fetchEntitlementPrincipals(scope, cursor); if (current === generation) page.value = result }
  catch (failure) { if (current !== generation) return; emit('invalidated'); error.value = failure instanceof ApiFailure && failure.code === 'INVALID_REQUEST' ? '主体续页凭据无效、篡改或过期，请明确重读第一页；未自动继续。' : '此服务器grant目的的本地主体暂不可读，请检查当前权限与服务；不可用不等于没有主体。' }
  finally { if (current === generation) busy.value = false }
}
function choose(row: KnownPrincipal) { if (busy.value || props.disabled || !page.value?.items.some(item => item.principalId === row.principalId)) return; emit('selected', row) }
watch(() => props.serverId, () => { generation++; page.value = null; error.value = ''; busy.value = false }, { flush: 'sync' })
watch(() => session.state.value.status === 'authenticated' ? session.state.value.user.sub : null, () => { generation++; page.value = null; error.value = ''; busy.value = false }, { flush: 'sync' })
onBeforeUnmount(() => { generation++; page.value = null })
</script>

<template>
  <section class="entry-panel" aria-labelledby="known-principal-picker-heading" :aria-busy="busy">
    <h4 id="known-principal-picker-heading">为所选服务器选择本地主体</h4><p>仅用于此服务器直接grant的当前可读LASLOG主体，不是跨SSO搜索。显示名不是身份；选人只填引用并清除旧检查，仍须明确检查权益目标，不自动授予。</p>
    <button class="button secondary" :disabled="busy || disabled" @click="load()">读取可选本地主体</button>
    <template v-if="page"><p v-if="!page.items.length">本次可读范围没有可选主体，不提供不可读主体计数。</p><div v-for="row in page.items" :key="row.principalId" class="entry-confirm"><p>{{ row.displayName ?? '未设置显示名' }}</p><p class="mono-value">{{ row.principalId }}</p><button class="button secondary" :disabled="busy || disabled" @click="choose(row)">选择主体 {{ row.principalId }}</button></div><button v-if="page.nextCursor" class="button secondary" :disabled="busy || disabled" @click="load(true)">读取下一页本地主体</button><p v-else>已到本次目的查询末页，无全量计数。</p></template>
    <p v-if="busy" role="status">正在只读检查当前grant目的可选主体。</p><p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
