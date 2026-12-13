<script setup lang="ts">
import { managementNavigation } from '~/utils/workspace-navigation'
import type { EntryState } from '~/utils/entry'
withDefaults(defineProps<{ title: string, description: string, administrator?: boolean }>(), { administrator: true })
defineSlots<{ default(props: { entry?: EntryState, refresh: () => Promise<void> }): unknown }>()
const route = useRoute()
</script>

<template>
  <div class="area-page">
    <PageHeading eyebrow="MANAGEMENT / 管理空间" :title="title" :description="description">
      <template #actions>
        <NuxtLink to="/workspace" class="text-link">返回工作台<AppIcon name="arrow" :size="18" />
        </NuxtLink>
      </template>
    </PageHeading>
    <div class="management-grid">
      <aside>
        <SectionNavigation :items="managementNavigation" label="管理空间导航" />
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
