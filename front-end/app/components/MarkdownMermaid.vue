<script setup lang="ts">
import { mermaidFlowchart } from '~/utils/mermaid-flowchart'
import { mermaidSequence } from '~/utils/mermaid-sequence'
const props = defineProps<{ source: string }>()
const isSequence = computed(() => props.source.trimStart().startsWith('sequenceDiagram'))
const sequence = computed(() => isSequence.value ? mermaidSequence(props.source) : null)
const flow = computed(() => isSequence.value ? null : mermaidFlowchart(props.source))
</script>

<template>
  <figure v-if="flow || sequence" class="markdown-diagram" tabindex="0" :aria-label="sequence ? 'Mermaid 时序图' : 'Mermaid 流程图'">
    <svg v-if="flow" xmlns="http://www.w3.org/2000/svg" :width="flow.right" :height="flow.bottom" :viewBox="`0 0 ${flow.right} ${flow.bottom}`" role="img" aria-label="流程图">
      <desc>{{ flow.arrows.map(edge => edge.label).join('；') || flow.nodes.map(node => node.label).join('；') }}</desc>
      <g v-for="(edge, index) in flow.arrows" :key="index">
        <polyline :points="edge.points" fill="none" stroke="currentColor" />
        <polygon :points="edge.arrow" fill="currentColor" />
      </g>
      <g v-for="node in flow.nodes" :key="node.id">
        <rect :x="node.x" :y="node.y" :width="flow.width" :height="flow.height" rx="6" />
        <text :x="node.x + flow.width / 2" :y="node.y + flow.height / 2" dominant-baseline="middle" text-anchor="middle">{{ node.label }}</text>
      </g>
    </svg>
    <svg v-else-if="sequence" xmlns="http://www.w3.org/2000/svg" :width="sequence.right" :height="sequence.bottom" :viewBox="`0 0 ${sequence.right} ${sequence.bottom}`" role="img" aria-label="时序图">
      <desc>{{ sequence.description }}</desc>
      <g v-for="participant in sequence.participants" :key="participant.id">
        <line :x1="participant.x" :x2="participant.x" y1="64" :y2="sequence.bottom - 8" class="sequence-lifeline" />
        <rect :x="participant.x - 112" y="12" width="224" height="52" rx="6" />
        <text v-for="(line, index) in participant.lines" :key="index" :x="participant.x" :y="28 + index * 14" text-anchor="middle">{{ line }}</text>
      </g>
      <g v-for="(edge, index) in sequence.arrows" :key="index">
        <polyline :points="edge.points" fill="none" stroke="currentColor" :stroke-dasharray="edge.reply ? '5 4' : undefined" />
        <polygon :points="edge.arrow" fill="currentColor" />
        <text v-for="(line, row) in edge.lines" :key="row" :x="edge.textX" :y="edge.textY - (edge.lines.length - 1 - row) * 14" text-anchor="middle" class="sequence-label">{{ line }}</text>
      </g>
    </svg>
  </figure>
  <div v-else>
    <p>此图不符合安全 Mermaid 语法，显示源码。</p>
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

.sequence-lifeline {
  stroke: var(--color-border-control);
  stroke-dasharray: 4 4;
}

.markdown-diagram .sequence-label {
  paint-order: stroke fill;
  stroke: var(--color-surface);
  stroke-width: 3;
  stroke-linejoin: round;
}
</style>
