<script setup lang="ts">
import { isManagementOverviewPath, managementNavigation } from '~/utils/workspace-navigation'
import { isRecord } from '~/utils/api'
import type { EntryState } from '~/utils/entry'
import type { ManagementScope } from '~/utils/management-overview'

const props = withDefaults(defineProps<{
  title: string
  description: string
  administrator?: boolean
  overviewScope?: ManagementScope | null
}>(), { administrator: true, overviewScope: null })
defineSlots<{ default(props: { entry?: EntryState, refresh: () => Promise<void> }): unknown }>()
const route = useRoute()
const { canManage } = useOverview()
const groups = computed(() => managementNavigation.map(group => ({
  ...group,
  items: group.items.filter(item => isManagementOverviewPath(route.path)
    ? props.overviewScope === 'PLATFORM' || (props.overviewScope === 'SERVER' && item.scope === 'SERVER')
    : canManage(item.scope)),
})).filter(group => group.items.length))
const groupId = useId()
const currentGroup = computed(() => groups.value.find(group => group.items.some(item => route.path === item.path || route.path.startsWith(`${item.path}/`))))
const openForRoute = ref<string | undefined>()
const preferenceKey = 'laslog:manage:groups'
const preferences = shallowRef<Record<string, boolean>>({})
watch([() => route.path, currentGroup], () => { openForRoute.value = currentGroup.value?.id }, { immediate: true })

onMounted(() => {
  try {
    const value: unknown = JSON.parse(localStorage.getItem(preferenceKey) ?? 'null')
    if (!isRecord(value)) return
    preferences.value = Object.fromEntries(managementNavigation.flatMap(({ id }) =>
      typeof value[id] === 'boolean' ? [[id, value[id]]] : [],
    ))
  } catch {
    // A blocked or invalid browser preference never decides navigation access.
  }
})

function toggle(id: string) {
  const wasOpen = openForRoute.value === id || preferences.value[id] === true
  if (openForRoute.value === id) openForRoute.value = undefined
  preferences.value = { ...preferences.value, [id]: !wasOpen }
  try { localStorage.setItem(preferenceKey, JSON.stringify(preferences.value)) } catch { /* Keep the in-page preference. */ }
}
</script>

<template>
  <div class="area-page">
    <nav v-if="currentGroup" class="management-breadcrumbs" aria-label="管理位置">
      <ol>
        <li><NuxtLink to="/manage">管理概览</NuxtLink></li>
        <li>{{ currentGroup.label }}</li>
        <li aria-current="page">{{ title }}</li>
      </ol>
    </nav>
    <PageHeading eyebrow="MANAGEMENT / 管理空间" :title="title" :description="description">
      <template v-if="!groups.length" #actions>
        <NuxtLink to="/workspace" class="text-link">返回工作台<AppIcon name="arrow" :size="18" /></NuxtLink>
      </template>
    </PageHeading>
    <div :class="{ 'management-grid': groups.length }">
      <aside v-if="groups.length" aria-label="管理空间导航">
        <SectionNavigation :items="[{ path: '/manage', label: '管理概览', icon: 'home' }]" label="管理概览" />
        <div v-for="group in groups" :key="group.id" class="menu-group">
          <button
            class="group-toggle" type="button"
            :aria-expanded="openForRoute === group.id || preferences[group.id] === true"
            :aria-controls="`${groupId}-${group.id}`" @click="toggle(group.id)"
          >{{ group.label }}</button>
          <div v-show="openForRoute === group.id || preferences[group.id] === true" :id="`${groupId}-${group.id}`">
            <SectionNavigation :items="group.items" :label="group.label" />
          </div>
        </div>
        <p class="navigation-note">每项操作由服务端核验当前作用域。导航不是授权。</p>
        <NuxtLink to="/workspace" class="text-link back-workspace">返回工作台</NuxtLink>
      </aside>
      <div class="management-content">
        <SessionBoundary :return-to="route.path">
          <EntryAccess v-if="administrator" administrator>
            <template #default="scope">
              <slot v-bind="scope" />
            </template>
          </EntryAccess>
          <slot v-else :refresh="async () => {}" />
        </SessionBoundary>
      </div>
    </div>
  </div>
</template>

<style scoped>
.management-breadcrumbs ol {
  display: flex;
  flex-wrap: wrap;
  gap: .45em .75em;
  padding: 0;
  margin-block: 0 1rem;
  list-style: none;
}

.management-breadcrumbs li + li::before {
  margin-inline-end: .75em;
  color: var(--color-muted);
  content: '/';
}

.menu-group { margin-block-start: .35rem; }

.menu-group + .menu-group {
  border-top: 1px solid var(--color-border);
  padding-block-start: 4px;
}

.group-toggle {
  min-height: 44px;
  width: 100%;
  padding: 6px 12px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: var(--color-primary-hover);
  font-size: 0.8125rem;
  font-weight: 600;
  text-align: start;
  cursor: pointer;
}

.group-toggle::after {
  float: inline-end;
  content: '+';
}

.group-toggle[aria-expanded='true']::after { content: '−'; }
.group-toggle:hover, .group-toggle[aria-expanded='true'] { background: var(--color-soft); }

.back-workspace {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
}
</style>
