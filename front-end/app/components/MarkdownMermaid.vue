<script setup lang="ts">
import { mermaidFlowchart } from '~/utils/mermaid-flowchart'
const props = defineProps<{ source: string }>()
const diagram = computed(() => mermaidFlowchart(props.source))
</script>

<template>
  <figure v-if="diagram" class="markdown-diagram">
    <svg xmlns="http://www.w3.org/2000/svg" :width="diagram.right" :height="diagram.bottom" :viewBox="`0 0 ${diagram.right} ${diagram.bottom}`" role="img" aria-label="流程图">
      <desc>{{ diagram.arrows.map(edge => edge.label).join('；') || diagram.nodes.map(node => node.label).join('；') }}</desc>
      <g v-for="(edge, index) in diagram.arrows" :key="index">
        <polyline :points="edge.points" fill="none" stroke="currentColor" />
        <polygon :points="edge.arrow" fill="currentColor" />
      </g>
      <g v-for="node in diagram.nodes" :key="node.id">
        <rect :x="node.x" :y="node.y" :width="diagram.width" :height="diagram.height" rx="6" />
        <text :x="node.x + diagram.width / 2" :y="node.y + diagram.height / 2" dominant-baseline="middle" text-anchor="middle">{{ node.label }}</text>
      </g>
    </svg>
  </figure>
  <div v-else>
    <p>此图不符合安全流程图语法，显示 Mermaid 源码。</p>
    <pre><code>{{ source }}</code></pre>
  </div>
</template>

<style scoped>
.markdown-diagram {
  margin: .75rem 0;
  overflow: auto;
  border: 1px solid var(--color-border);
  border-radius: .5rem;
}

.markdown-diagram rect {
  fill: var(--color-soft);
  stroke: var(--color-primary);
}

.markdown-diagram text {
  fill: currentcolor;
  font-size: .8rem;
}
</style>
