<script setup lang="ts">
import type { ProjectCompletionDraft } from '~/composables/useProjectCompletionDraft'
import { projectDocumentImageBytes } from '~/utils/project-media'
import type { ReferenceAuthoring } from '~/utils/reference-authoring'

const props = defineProps<{ draft: ProjectCompletionDraft, disabled: boolean, imageByteLimit: number, summaryLimit: number, referenceAuthoring: ReferenceAuthoring }>()
const heading = useId()
const { source, images, staged, referenced, pending, busy, checkedOriginal, retryConfirmed, error, feedback, prepared, upload, lookup, retry, forgetUpload } = props.draft
const unsynced = computed(() => referenced.value.some(image => !staged.value.has(image.id)))
</script>

<template>
  <section class="completion-editor" :aria-labelledby="heading" :aria-busy="busy">
    <h4 :id="heading">完成摘要（可选）</h4>
    <p>有权查看项目的读者可以阅读已提交的摘要。草稿保存在此浏览器；打开、恢复、编辑和预览都不会改变项目状态。</p>
    <ContentEditor
      v-model="source" label="完成摘要 Markdown" :local-images="images" :reference-authoring="referenceAuthoring"
      :image-budget="{ perImageBytes: imageByteLimit, remainingBytes: projectDocumentImageBytes }"
      :disabled="disabled || busy || pending" @images="images = $event"
    />
    <p>摘要最多 {{ summaryLimit.toLocaleString() }} 码点。图片原件保存在本地草稿中；要随完成记录提交，请逐张明确暂存。重新打开草稿不会恢复服务器上的暂存。</p>
    <ul v-if="referenced.length" class="completion-images">
      <li v-for="image in referenced" :key="image.id">
        <span>{{ image.name }} · {{ image.blob.size.toLocaleString() }} 字节</span>
        <span v-if="staged.has(image.id)">已暂存 · 尚未提交</span>
        <span v-else-if="image.blob.size > imageByteLimit">超过单张 {{ imageByteLimit.toLocaleString() }} 字节上限</span>
        <button v-else type="button" class="button secondary" :disabled="disabled || busy || pending" :aria-label="`暂存图片：${image.name}`" @click="upload(image)">暂存图片</button>
      </li>
    </ul>
    <p v-if="unsynced">未暂存的图片不能随记录提交。可暂存图片，或从正文移除对应图片标记。</p>
    <p v-else-if="!prepared && !pending && !busy" role="alert">请缩短摘要，删除无法匹配的本地引用或不受支持的字符。</p>
    <p v-if="busy" role="status">正在暂存图片或核对原上传回执…</p>
    <p v-else-if="feedback" role="status">{{ feedback }}</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <div v-if="pending && !busy" class="entry-confirm">
      <p>暂存结果不明。用原上传键检查回执，不会自动再次上传。</p>
      <div class="actions">
        <button type="button" class="button secondary" :disabled="disabled" @click="lookup">检查原上传回执</button>
        <button type="button" class="button secondary" :disabled="disabled" @click="forgetUpload">放弃本次核对</button>
      </div>
      <template v-if="checkedOriginal">
        <label class="checkbox-label"><input v-model="retryConfirmed" type="checkbox" :disabled="disabled" />确认用相同文件和原上传键重试</label>
        <button type="button" class="button secondary" :disabled="disabled || !retryConfirmed" @click="retry">重试原上传</button>
      </template>
    </div>
  </section>
</template>

<style scoped>
.completion-editor {
  display: grid;
  gap: .5rem;
  min-width: 0;
}
.completion-editor :is(h4, p) { margin: 0; }
.completion-editor :deep(.editor) { margin: 0; }

.completion-images {
  list-style: none;
  margin: 0;
  padding: 0;
}

.completion-images li {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: .4rem;
  padding: .35rem 0;
  border-block-start: 1px solid var(--color-border);
  overflow-wrap: anywhere;
}
.completion-editor .button, .completion-editor .checkbox-label { min-height: 44px; }
</style>
