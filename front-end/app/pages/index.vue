<script setup lang="ts">
useHead({ title: 'LAS LOG · Lazy Alien Server' })
const session = useSession()
const state = session.state
onMounted(() => { void session.check() })
</script>

<template>
  <div class="landing">
    <section aria-labelledby="brand-title" class="intro">
      <div class="headline">
        <h1 id="brand-title"><span>LAS</span> <span>LOG</span></h1>
        <h2>管理您在 LAS 的<strong>一切事务</strong></h2>
        <ul aria-label="社区功能">
          <li>交流</li><li>分享</li><li>资料</li><li>归档</li>
        </ul>
        <p>Lazy Alien Server 的社区协作平台。申请服务器白名单，参与项目，分享和归档你的作品。</p>
      </div>
      <img src="/brand/mark.svg" alt="" width="613" height="539" />
    </section>
    <footer>
      <div v-if="state.status === 'unavailable'" class="availability" role="status">
        <h2>暂时无法确认登录状态</h2>
        <button type="button" @click="session.check()">重新检查</button>
      </div>
      <div class="explore">
        <NuxtLink :to="state.status === 'authenticated' ? '/workspace' : '/login'">
          <AppIcon name="arrow" :size="22" />{{ state.status === 'authenticated' ? '进入工作台' : '探索 LAS LOG' }}
        </NuxtLink>
      </div>
      <p class="copyright">Copyright © 2026 Lazy Alien Server</p>
    </footer>
  </div>
</template>

<style scoped>
.landing {
  min-height: 100svh;
  display: flex;
  flex-direction: column;
  justify-content: center;
  margin-inline: auto;
  width: min(87%, 100rem);
  gap: 2rem;
  padding: max(4rem, 7svh) 0 clamp(1.5rem, 7svh, 5rem);
}

.intro {
  flex: 1;
  display: grid;
  grid-template-columns: minmax(0, 1.2fr) minmax(0, 1fr);
  align-items: center;
  gap: 3vw;
}

.headline {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: clamp(1rem, 2vw, 1.5rem);
}

h1 {
  color: var(--brand);
  font-weight: 800;
  letter-spacing: 0.015em;
  font-size: min(8.8vw, 10rem);
  line-height: 1;
}

.headline h2 {
  color: var(--color-primary-hover);
  font-size: clamp(1.5rem, 3.35vw, 3.875rem);
  font-weight: 500;
  letter-spacing: 0.02em;
}

ul {
  list-style: none;
  display: flex;
  gap: clamp(0.5rem, 1vw, 1rem);
  margin: 0;
  padding: 0;
  flex-wrap: wrap;
}

li {
  background: #9453b8;
  padding: 0.1em 0.8em;
  font-size: clamp(0.875rem, 1.2vw, 1.125rem);
  border-radius: 2rem;
  color: white;
  font-weight: 600;
  letter-spacing: 0.05em;
}
li:nth-child(2) { background: #8257bc; }
li:nth-child(3) { background: #735cc6; }
li:nth-child(4) { background: #5869c4; }

.headline p {
  max-width: 34em;
  font-size: clamp(1rem, 1.15vw, 1.25rem);
  color: var(--color-muted);
  line-height: 1.8;
  letter-spacing: 0.08em;
}

.intro img {
  width: min(100%, 38.3rem);
  height: auto;
  justify-self: center;
}

footer {
  text-align: center;
  color: var(--color-primary-hover);
}

.explore, .availability, .explore a {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 1rem;
}

.availability {
  margin-bottom: 0.75rem;
  color: var(--color-muted);
  flex-wrap: wrap;
  gap: 0.5rem;
}

.availability h2 {
  font-size: 0.875rem;
  font-weight: 500;
}

.availability button {
  background: none;
  border: 0;
  font-size: 0.875rem;
  min-height: 44px;
  color: var(--color-primary-hover);
  text-decoration: underline;
}

.explore::before, .explore::after {
  content: '';
  height: 1px;
  background: var(--color-border-accent);
  flex: 1;
}

.explore a {
  min-height: 3.25rem;
  padding: 0.625rem 1.75rem;
  font-size: 1.125rem;
  letter-spacing: 0.05em;
  border: 1px solid var(--brand);
  border-radius: 0.625rem;
  background: var(--color-surface);
  transition: background-color 150ms ease, color 150ms ease;
}

.explore a:hover {
  background: var(--color-action-hover);
  color: var(--color-on-action);
}

.copyright {
  font-size: 0.8125rem;
  letter-spacing: 0.06em;
  margin-top: 1.25rem;
}

@media (width <= 45rem) {
  .intro {
    grid-template-columns: minmax(0, 1fr);
    text-align: center;
  }

  .headline {
    align-items: center;
    gap: 1.375rem;
  }

  h1 {
    font-size: min(27vw, 8.5rem);
    letter-spacing: 0.035em;
  }
  h1 span { display: block; }

  ul {
    justify-content: center;
    order: 1;
  }

  .headline h2 {
    order: 2;
    font-size: min(6.5vw, 2.25rem);
  }
  strong { display: block; }
  .intro img, .headline p { display: none; }
  .explore { gap: 0.5rem; }

  .explore a {
    font-size: 1rem;
    gap: 0.5rem;
    padding-inline: 1rem;
  }
}
</style>
