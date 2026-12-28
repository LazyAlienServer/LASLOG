<script setup lang="ts">
import { workFileContent } from '~/utils/works'
import type { Tag, WorkCard } from '~/utils/work-catalogue'
const props = defineProps<{ work: WorkCard; grid: boolean; member: boolean; draft: boolean }>()
defineEmits<{ visit: [string, MouseEvent]; tag: [Tag] }>()
const cover = computed(() => props.work.coverFileId ? `${workFileContent(props.work.workId, props.work.coverFileId, true)}&variant=thumbnail` : '')
const imageFailed = ref(false)
watch(cover, () => { imageFailed.value = false })
const date = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium' })
</script>

<template>
  <article class="work-card" :class="{ grid, covered: cover && !imageFailed }" :data-work="work.workId">
    <img v-if="cover && !imageFailed" :src="cover" alt="" loading="lazy" decoding="async" width="320" height="180" @error="imageFailed = true" />
    <div class="card-body">
      <h3><NuxtLink class="text-link" :to="`/works/${work.workId}`" :prefetch="false" @click="$emit('visit', work.workId, $event)">{{ work.title }}</NuxtLink></h3>
      <div class="card-meta">
        <span>{{ work.projectName ?? (work.ownerType === 'PERSONAL' ? '个人作品' : '项目作品') }}</span>
        <time v-if="work.firstPublishedAt" :datetime="work.firstPublishedAt">发布于 {{ date.format(new Date(work.firstPublishedAt)) }}</time>
        <time v-if="!grid || work.state !== 'PUBLISHED'" :datetime="work.updatedAt">更新于 {{ date.format(new Date(work.updatedAt)) }}</time>
        <span v-if="draft" class="status-tag">未同步云端</span>
      </div>
      <p v-if="grid && work.summary" class="card-summary">{{ work.summary }}</p>
      <p v-if="work.authors.length" class="card-byline">
        作者：<template v-for="(author, index) in work.authors" :key="index"><span v-if="index">、</span><NuxtLink v-if="member && author.handle" class="text-link" :to="`/profiles/@${author.handle}`" :prefetch="false">{{ author.displayName ?? `@${author.handle}` }}</NuxtLink><span v-else>{{ author.displayName ?? `@${author.handle}` }}</span></template><template v-if="work.authorCount > 3"> 等 {{ work.authorCount }} 位作者</template>
      </p>
      <div v-if="work.tags.length" class="card-tags">
        <button v-for="tag in work.tags" :key="tag.key" type="button" class="button secondary" @click="$emit('tag', tag)">{{ tag.label }}</button>
      </div>
      <slot />
    </div>
  </article>
</template>

<style scoped>
.work-card {
  display: grid;
  min-width: 0;
  height: 100%;
  overflow: hidden;
  border: 1px solid var(--color-border);
  border-radius: .75rem;
  background: var(--color-surface);
}

.work-card:not(.grid).covered { grid-template-columns: clamp(4rem, 14vw, 11rem) minmax(0, 1fr); }

.work-card img {
  width: 100%;
  height: auto;
  aspect-ratio: 16 / 9;
  object-fit: cover;
}

.card-body {
  display: grid;
  align-content: start;
  gap: .4rem;
  min-width: 0;
  padding: .75rem;
  overflow-wrap: anywhere;
}

.card-body :is(h3, p) { margin: 0; }

.card-meta, .card-tags {
  display: flex;
  flex-wrap: wrap;
  gap: .4rem .75rem;
}

.card-meta, .card-byline { font-size: .875rem; }

.card-summary {
  display: -webkit-box;
  overflow: hidden;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 6;
}

.covered .card-summary { -webkit-line-clamp: 3; }

.card-tags button {
  min-height: 44px;
  padding: .25rem .6rem;
}
</style>
