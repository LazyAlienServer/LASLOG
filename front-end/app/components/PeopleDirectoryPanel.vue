<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { personName } from '~/utils/known-principals'
import { fetchGovernancePeople, fetchPeople } from '~/utils/people'
import type { DirectoryPerson, GovernancePeopleState, GovernancePerson, PeopleRelationship } from '~/utils/people'
import { gameDuration, profileActivityTime } from '~/utils/profile-activity'

const props = defineProps<{ governance?: boolean; initialReference?: string }>()
const query = ref('')
const relationship = ref<PeopleRelationship | ''>('')
const state = ref<GovernancePeopleState | ''>('')
const reference = ref(props.initialReference ?? '')
const busy = ref(false)
const error = ref('')
const page = shallowRef<{ items: (DirectoryPerson | GovernancePerson)[]; nextCursor: string | null } | null>(null)
const session = useSession()
let generation = 0

function reset() {
  generation++
  page.value = null
  busy.value = false
  error.value = ''
}

async function search(next = false) {
  if (busy.value || (next && !page.value?.nextCursor)) return
  const cursor = next ? page.value!.nextCursor : null
  reset()
  const current = generation
  busy.value = true
  try {
    const result = props.governance
      ? await fetchGovernancePeople(query.value.trim(), relationship.value, state.value, reference.value.trim(), cursor)
      : await fetchPeople(query.value.trim(), relationship.value, cursor)
    if (current === generation) page.value = result
  } catch (failure) {
    if (current !== generation) return
    const status = failure instanceof ApiFailure ? failure.status : null
    error.value =
      status === 401 || status === 403 || status === 404
        ? '当前账号没有查看此目录的权限。'
        : status === 400 || status === 422
          ? '搜索条件或续页凭据无效，请检查条件后重新搜索。'
          : '人员目录暂不可用，请稍后重试。'
  } finally {
    if (current === generation) busy.value = false
  }
}

watch([query, relationship, state, reference], reset, { flush: 'sync' })
watch(() => (session.state.value.status === 'authenticated' ? session.state.value.user.sub : null), reset, {
  flush: 'sync',
})
onMounted(() => {
  if (props.governance && props.initialReference) void search()
})
onBeforeUnmount(reset)
</script>

<template>
  <section class="entry-panel" :aria-busy="busy">
    <form class="entry-form" @submit.prevent="search()">
      <label for="people-query">按 @handle 或昵称搜索</label>
      <input id="people-query" v-model="query" maxlength="64" type="search" autocomplete="off" />
      <label for="people-relationship">平台关系</label>
      <select id="people-relationship" v-model="relationship">
        <option value="">成员和访客</option>
        <option value="MEMBER">成员</option>
        <option value="VISITOR">访客</option>
      </select>
      <template v-if="governance">
        <label for="people-state">访问状态</label>
        <select id="people-state" v-model="state">
          <option value="">全部可读状态</option>
          <option value="NORMAL">正常</option>
          <option value="SUSPENDED">已暂停</option>
          <option value="PENDING_INITIALIZATION">待初始化</option>
        </select>
        <label for="people-principal">按主体引用精确核对（可选）</label>
        <input id="people-principal" v-model="reference" maxlength="36" autocomplete="off" />
      </template>
      <button class="button secondary" :disabled="busy">搜索人员</button>
    </form>
    <p v-if="busy" role="status">正在读取本页人员…</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <template v-if="page">
      <p v-if="!page.items.length" role="status">当前范围内无匹配人员。</p>
      <article v-for="person in page.items" :key="person.principalId" class="entry-confirm">
        <img
          v-if="!governance && person.hasAvatar"
          :src="`/api/v1/profiles/${person.principalId}/thumbnail`"
          alt=""
          width="64"
          height="64"
          loading="lazy"
        />
        <h3>
          <NuxtLink
            v-if="!governance"
            class="text-link"
            :to="`/profiles/${person.principalId}`"
          >{{ personName(person) }}</NuxtLink>
          <NuxtLink
            v-else-if="!initialReference"
            class="text-link"
            :to="{ path: '/admin/members', query: { principalId: person.principalId } }"
          >{{ personName(person) }}</NuxtLink>
          <template v-else>{{ personName(person) }}</template>
        </h3>
        <p>
          <template v-if="person.handle && person.displayName">@{{ person.handle }} · </template>{{ person.relationship === 'MEMBER' ? '成员' : '访客' }}<template v-if="person.administrator"> · 平台管理员</template>
        </p>
        <dl v-if="!governance && person.activity" class="people-activity">
          <div v-if="person.activity.defaultGameName"><dt>Minecraft</dt><dd>{{ person.activity.defaultGameName }}</dd></div>
          <div v-if="person.activity.playtimeSeconds !== undefined"><dt>累计游玩</dt><dd>{{ gameDuration(person.activity.playtimeSeconds) }}</dd></div>
          <div v-if="person.activity.lastActive"><dt>最近活跃</dt><dd>{{ profileActivityTime(person.activity.lastActive) }}</dd></div>
        </dl>
        <template v-if="'suspended' in person">
          <p>{{ person.suspended ? '访问已暂停' : '访问未暂停' }} · {{ person.initializationState === 'READY' ? '已初始化' : '待初始化' }}</p>
          <p class="mono-value">{{ person.principalId }}</p>
        </template>
      </article>
      <button v-if="page.nextCursor" class="button secondary" :disabled="busy" @click="search(true)">读取下一页人员</button>
    </template>
  </section>
</template>

<style scoped>
.people-activity {
  display: flex;
  flex-wrap: wrap;
  gap: .4rem 1.2rem;
}

.people-activity dd {
  margin: 0;
  font-weight: 600;
}
</style>
