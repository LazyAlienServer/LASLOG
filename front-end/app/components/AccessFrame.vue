<script setup lang="ts">
withDefaults(defineProps<{ scene?: 'tower' | 'community' }>(), { scene: 'tower' })
</script>

<template>
  <div class="access-screen">
    <div class="access-card">
      <div class="scene" aria-hidden="true">
        <img :src="'/brand/' + scene + '.webp'" alt="" width="706" :height="scene === 'tower' ? 916 : 976" />
        <svg v-if="scene === 'tower'" viewBox="0 0 111 86" fill="none" stroke="white" stroke-width="4.5" stroke-linecap="round">
          <path d="M16 3v58M3 56a12 12 0 0 0 24 0h59M40 44V27a13 13 0 0 1 26 0v15M40 65v17M105 15H88a13 13 0 0 0 0 26h4a15 15 0 0 1 0 30H56" />
        </svg>
      </div>
      <div class="access-body">
        <slot />
        <nav aria-label="其他入口">
          <NuxtLink to="/">返回首页</NuxtLink>
          <slot name="navigation" />
        </nav>
      </div>
    </div>
  </div>
</template>

<style scoped>
.access-screen {
  min-height: 100svh;
  display: grid;
  place-items: center;
  padding: 4rem clamp(0.75rem, 4vw, 4rem) 1rem;
}

.access-card {
  display: grid;
  width: min(100%, 53.75rem);
  min-width: 0;
  min-height: 28.625rem;
  grid-template-columns: 41% minmax(0, 1fr);
  background: var(--color-surface);
  border-radius: 1.875rem;
  overflow: hidden;
  box-shadow: var(--shadow-raised);
}

.scene {
  position: relative;
  min-height: 100%;
  background: #676687;
}

.scene img {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.scene svg {
  position: absolute;
  top: 1.5rem;
  left: 1.75rem;
  width: 4rem;
  filter: drop-shadow(0 1px 2px #0004);
}

.access-body {
  min-width: 0;
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 1rem;
  padding: 2rem clamp(1.5rem, 3.6vw, 4rem) 1.5rem;
  overflow-wrap: anywhere;
}

.access-body :deep(h1) {
  text-align: center;
  font-size: 1.625rem;
  letter-spacing: 0.2em;
  font-weight: 500;
  color: var(--color-primary);
}

.access-body :deep(.session-panel) {
  padding: 0;
  border: none;
  box-shadow: none;
  background: none;
}

.access-body :deep(.session-panel h2) {
  font-size: 1.0625rem;
  margin: 0 0 0.5rem;
}

.access-body :deep(.access-submit), .access-body :deep(.button.primary) {
  background: linear-gradient(105deg, var(--color-action), var(--color-action-hover));
  color: var(--color-on-action);
  border-radius: 0.5rem;
  flex-grow: 1;
}

.access-body :deep(.access-submit:hover:not(:disabled)), .access-body :deep(.button.primary:hover:not(:disabled)) {
  background: var(--color-action-hover);
}

.access-body :deep(.session-panel .section-label) { display: none; }
.access-body :deep(.session-panel .status-tag) { margin-bottom: 0.75rem; }
.access-body :deep(.session-panel .persist-login-option) { margin-top: 1rem; }
.access-body :deep(.session-panel .actions) { margin-top: 1rem; }

.access-body nav {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem 1rem;
  justify-content: space-between;
  font-size: 0.8125rem;
  color: var(--color-primary-hover);
}

nav :deep(a) {
  display: inline-flex;
  min-height: 2.75rem;
  align-items: center;
}
nav :deep(a:hover) { text-decoration: underline; }

@media (width <= 45rem) {
  .access-card {
    grid-template-columns: minmax(0, 1fr);
    border-radius: 1.25rem;
  }

  .scene {
    min-height: clamp(7rem, 20svh, 12rem);
    height: 100%;
  }

  .access-body { padding: 1.5rem 1.25rem 0.75rem; }
  .scene img { object-position: center 38%; }
}
</style>
