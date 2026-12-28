<script setup lang="ts">
import { workspaceNavigation } from '~/utils/workspace-navigation'

const route = useRoute()
const { canManage } = useOverview()
const active = computed(() => workspaceNavigation.findIndex(({ path }) => {
  if (path === '/me/profile') return route.path.startsWith('/me/') || route.path === '/onboarding'
  return route.path === path || route.path.startsWith(path + '/')
}))
const scrollingDown = ref(false)
const holding = ref('')
const mode = computed(() => {
  if (route.path === '/manage' || route.path.startsWith('/admin/') || route.path.startsWith('/manage/')) return 'hidden'
  return route.meta.dock ?? 'fixed'
})
let scrollAnchor = 0
function scroll() {
  const top = Math.max(0, window.scrollY)
  if (top <= 48) scrollingDown.value = false
  else if (Math.abs(top - scrollAnchor) < 24) return
  else scrollingDown.value = top > scrollAnchor
  scrollAnchor = top
}
let timer: ReturnType<typeof setTimeout> | undefined
function clearHold() {
  clearTimeout(timer)
  holding.value = ''
}
function startHold(event: PointerEvent, path: string) {
  clearHold()
  if (event.pointerType !== 'touch') return
  timer = setTimeout(() => { holding.value = path }, 450)
}
function preventTouchMenu(event: MouseEvent) {
  if ((event as PointerEvent).pointerType === 'touch' || holding.value) event.preventDefault()
}
function release() {
  clearTimeout(timer)
  // A touch click arrives after pointerup. Keep the label until it is consumed.
  if (holding.value) timer = setTimeout(clearHold, 900)
}
function follow(event: MouseEvent) {
  if (!holding.value) return
  event.preventDefault()
  event.stopPropagation()
  clearHold()
}
watch(() => route.fullPath, () => {
  clearHold()
  scrollingDown.value = false
  scrollAnchor = 0
})
onMounted(() => {
  watch(mode, (value, _, cleanup) => {
    if (value !== 'auto') return
    window.addEventListener('scroll', scroll, { passive: true })
    cleanup(() => window.removeEventListener('scroll', scroll))
  }, { immediate: true })
})
onBeforeUnmount(clearHold)
</script>

<template>
  <nav
    v-if="mode !== 'hidden'"
    aria-label="主要导航"
    class="workspace-dock"
    :class="{ tucked: scrollingDown && mode === 'auto' }"
    @click.capture="follow"
    @pointerup="release"
    @pointercancel="clearHold"
    @keydown.esc="clearHold"
  >
    <div class="dock-group" :style="{ '--index': Math.max(0, active) }">
      <span aria-hidden="true" class="selection" :class="{ off: active < 0 }" />
      <NuxtLink
        v-for="(item, index) in workspaceNavigation"
        :key="item.path"
        :to="item.path"
        :aria-label="item.label"
        :aria-current="active === index ? 'page' : undefined"
        :class="{ current: active === index, held: holding === item.path }"
        @pointerdown="startHold($event, item.path)"
        @contextmenu="preventTouchMenu"
      >
        <AppIcon :name="item.icon" />
        <span class="dock-label" aria-hidden="true">{{ item.label }}</span>
      </NuxtLink>
    </div>
    <NuxtLink
      v-if="canManage('SERVER')"
      class="admin-shortcut"
      :class="{ held: holding === 'admin' }"
      to="/manage"
      aria-label="管理"
      @pointerdown="startHold($event, 'admin')"
      @contextmenu="preventTouchMenu"
    >
      <AppIcon name="shield" />
      <span class="dock-label" aria-hidden="true">管理</span>
    </NuxtLink>
  </nav>
</template>

<style scoped>
.workspace-dock {
  --target: clamp(44px, 13vw, 52px);

  position: fixed;
  left: 50%;
  bottom: max(12px, env(safe-area-inset-bottom));
  transform: translateX(-50%);
  z-index: 50;
  display: flex;
  align-items: center;
  gap: 10px;
  transition: transform 180ms ease;
}

.workspace-dock.tucked:not(:focus-within),
:global(body:has(main :focus-visible) .workspace-dock:not(:focus-within)) {
  transform: translate(-50%, calc(100% + 24px + env(safe-area-inset-bottom)));
}

:global(body:has(dialog[open]) .workspace-dock),
:global(body:has(.editor:focus-within) .workspace-dock) { display: none; }

.dock-group, .admin-shortcut {
  position: relative;
  display: flex;
  padding: 4px;
  border: 1px solid var(--color-border);
  border-radius: 24px;
  background: color-mix(in srgb, var(--color-surface) 94%, transparent);
  backdrop-filter: blur(12px);
  box-shadow: var(--shadow-raised);
}

.workspace-dock a {
  position: relative;
  display: grid;
  place-items: center;
  min-width: var(--target);
  min-height: 44px;
  color: var(--color-muted);
  border-radius: 20px;
  user-select: none;
  -webkit-touch-callout: none;
}

.workspace-dock .admin-shortcut {
  min-width: 54px;
  min-height: 54px;
  color: var(--color-primary);
}

.selection {
  position: absolute;
  inset: 4px auto 4px 4px;
  width: var(--target);
  border-radius: 18px;
  background: var(--color-soft);
  transform: translateX(calc(100% * var(--index)));
  transition: transform 180ms ease, opacity 120ms ease;
}

.selection.off { opacity: 0; }
.workspace-dock a.current, .workspace-dock a:hover { color: var(--color-primary-hover); }

.dock-label {
  position: absolute;
  bottom: calc(100% + 12px);
  color: var(--color-surface);
  background: var(--color-foreground);
  padding: 4px 10px;
  border-radius: 9px;
  font-size: 0.8125rem;
  white-space: nowrap;
  opacity: 0;
  pointer-events: none;
  transition: opacity 120ms ease;
}

a:focus-visible .dock-label, a.held .dock-label { opacity: 1; }

@media (hover: hover) {
  a:hover .dock-label { opacity: 1; }
}

@media (pointer: coarse) {
  :global(body:has(input:focus, textarea:focus, [contenteditable]:focus) .workspace-dock) { display: none; }
}
</style>
