<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchEntitlementPrincipals, personName } from '~/utils/known-principals'
import type { KnownPrincipal, KnownPrincipals } from '~/utils/known-principals'

const props = defineProps<{ serverId: string; disabled?: boolean }>()
const emit = defineEmits<{ selected: [value: KnownPrincipal]; invalidated: [] }>()
const session = useSession()
const page = shallowRef<KnownPrincipals | null>(null)
const busy = ref(false)
const error = ref('')
const query = ref('')
let activeQuery = ''
let generation = 0

async function load(next = false) {
  if (busy.value || props.disabled || (next && !page.value?.nextCursor)) return
  if (!next) activeQuery = query.value.trim()
  const cursor = next ? page.value!.nextCursor : null
  const scope = props.serverId
  const current = ++generation
  page.value = null
  busy.value = true
  error.value = ''
  emit('invalidated')
  try {
    const result = await fetchEntitlementPrincipals(scope, cursor, activeQuery)
    if (current === generation) page.value = result
  } catch (failure) {
    if (current !== generation) return
    emit('invalidated')
    error.value =
      failure instanceof ApiFailure && failure.code === 'INVALID_REQUEST'
        ? '主体续页凭据无效、篡改或过期，请明确重读第一页；未自动继续。'
        : '此服务器grant目的的本地主体暂不可读，请检查当前权限与服务；不可用不等于没有主体。'
  } finally {
    if (current === generation) busy.value = false
  }
}

function choose(row: KnownPrincipal) {
  if (busy.value || props.disabled || !page.value?.items.some(item => item.principalId === row.principalId)) return
  emit('selected', row)
}

function reset() {
  generation++
  page.value = null
  error.value = ''
  busy.value = false
  emit('invalidated')
}

watch(query, reset, { flush: 'sync' })
watch(() => props.serverId, reset, { flush: 'sync' })
watch(() => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null), reset, {
  flush: 'sync',
})
onBeforeUnmount(() => {
  generation++
  page.value = null
})
</script>

<template>
  <section class="entry-panel" aria-labelledby="known-principal-picker-heading" :aria-busy="busy">
    <h4 id="known-principal-picker-heading">为所选服务器选择本地主体</h4>
    <p>仅在当前服务器的直接授予范围内搜索。选择后仍须检查目标，不会自动授予。</p>
    <form class="entry-form" @submit.prevent="load()">
      <label for="entitlement-people-query">按 @handle 或昵称查找权益目标</label>
      <input
        id="entitlement-people-query"
        v-model="query"
        maxlength="64"
        :disabled="busy || disabled"
        autocomplete="off"
      />
      <button class="button secondary" :disabled="busy || disabled">搜索权益目标</button>
    </form>
    <template v-if="page">
      <p v-if="!page.items.length" role="status">本次可读范围没有匹配主体。</p>
      <div v-for="row in page.items" :key="row.principalId" class="entry-confirm">
        <p>{{ row.kind === 'MEMBER' ? '成员' : '访客' }}<template v-if="row.displayName && row.handle"> · @{{ row.handle }}</template>
        </p>
        <button
          class="button secondary"
          :disabled="busy || disabled"
          @click="choose(row)"
        >选择 {{ personName(row) }}</button>
      </div>
      <button
        v-if="page.nextCursor"
        class="button secondary"
        :disabled="busy || disabled"
        @click="load(true)"
      >读取下一页本地主体</button>
    </template>
    <p v-if="busy" role="status">正在只读检查当前grant目的可选主体。</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
