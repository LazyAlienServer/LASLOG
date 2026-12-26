<script setup lang="ts">
import { managementNavigation } from '~/utils/workspace-navigation'
import type { EntryState } from '~/utils/entry'
withDefaults(defineProps<{ title: string, description: string, administrator?: boolean }>(), { administrator: true })
defineSlots<{ default(props: { entry?: EntryState, refresh: () => Promise<void> }): unknown }>()
const route = useRoute()
const { canManage } = useOverview()
const groups = computed(() => managementNavigation.filter(group => canManage(group.scope)))
</script>

<template>
  <div class="area-page">
    <PageHeading eyebrow="MANAGEMENT / 管理空间" :title="title" :description="description">
      <template #actions>
        <NuxtLink to="/workspace" class="text-link">返回工作台<AppIcon name="arrow" :size="18" />
        </NuxtLink>
      </template>
    </PageHeading>
    <div :class="{ 'management-grid': groups.length }">
      <aside v-if="groups.length" aria-label="管理空间导航">
        <div v-for="group in groups" :key="group.scope + group.label" class="menu-group">
          <p class="group-title">{{ group.label }}</p>
          <SectionNavigation :items="group.items" :label="group.label" />
        </div>
        <p class="navigation-note">每项操作由服务端核验当前作用域。导航不是授权。</p>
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
.menu-group + .menu-group {
  border-top: 1px solid var(--color-border);
  margin-top: 8px;
  padding-top: 4px;
}

.group-title {
  color: var(--color-primary);
  font-size: 0.8125rem;
  font-weight: 600;
  margin: 6px 8px 2px;
}
</style>
