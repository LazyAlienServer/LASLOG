<script setup lang="ts">
import type { ProtectedFileRow } from '~/utils/storage-admin'

defineProps<{ files: ProtectedFileRow[] }>()
const previewing = ref<string | null>(null)
const failed = ref(false)
</script>

<template>
  <ul class="protected-files">
    <li v-for="file in files" :key="file.id">
      <div class="file-line">
        <div>
          <a class="text-link" :href="file.href" download>{{ file.name }}</a>
          <span class="file-meta">{{ BigInt(file.size).toLocaleString('zh-CN') }} 字节<span v-if="file.usage"> · {{ file.usage }}</span></span>
        </div>
        <button v-if="file.preview" type="button" class="button secondary" :aria-expanded="previewing === file.id" :aria-label="`${previewing === file.id ? '关闭预览' : '预览'} ${file.name}`" @click="previewing = previewing === file.id ? null : file.id; failed = false">
          {{ previewing === file.id ? '关闭预览' : '预览' }}
        </button>
      </div>
      <template v-if="file.preview && previewing === file.id">
        <p v-if="failed" role="alert">当前图片不可预览。请确认文件仍可访问。</p>
        <img v-else :src="file.preview" :alt="file.name" decoding="async" @error="failed = true" />
      </template>
    </li>
  </ul>
</template>

<style scoped>
.protected-files {
  padding: 0;
  list-style: none;
}

.protected-files li + li { border-block-start: 1px solid var(--color-border); }

.file-line {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: .75rem;
  padding: .45rem 0;
  overflow-wrap: anywhere;
}

.file-line .button {
  min-height: 44px;
  flex: none;
}

.file-line .text-link {
  display: inline-flex;
  min-height: 44px;
  align-items: center;
}

.file-meta {
  display: block;
  color: var(--color-muted);
}

.protected-files img {
  display: block;
  max-width: 100%;
  max-height: 65vh;
  margin-block: .5rem;
}
</style>
