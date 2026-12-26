<script setup lang="ts">
import { graphStates } from '~/utils/project-task-graph'
import type { GraphEdge, GraphNode } from '~/utils/project-task-graph'
import { graphRelations, layoutTaskGraph, nodeHeight, nodeWidth } from '~/utils/project-task-graph-layout'

const props = defineProps<{ nodes: GraphNode[], edges: GraphEdge[], selected: string | null, groups: Map<string, string> }>()
const emit = defineEmits<{ select: [id: string] }>()
const viewport = useTemplateRef<HTMLElement>('viewport')
const dialog = useTemplateRef<HTMLDialogElement>('dialog')
const fullscreen = ref(false)
const camera = reactive({ x: 0, y: 0, scale: 1 })
const size = reactive({ width: 0, height: 0 })
const moving = ref(false)
const marker = `dependency-arrow-${useId()}`
const instructions = `dependency-instructions-${useId()}`
const layout = computed(() => layoutTaskGraph(props.nodes, props.edges))
const relations = computed(() => graphRelations(props.nodes, props.edges))
const worldStyle = computed(() => ({
  width: `${layout.value.width}px`, height: `${layout.value.height}px`,
  transform: `translate(${camera.x}px, ${camera.y}px) scale(${camera.scale})`,
}))
const active = computed(() => layout.value.byId.has(props.selected ?? '') ? props.selected : layout.value.positions[0]?.node.taskId)
const zoomPercent = computed(() => Math.round(camera.scale * 100))
let cameraIntent: 'auto' | 'manual' | 'fit' = 'auto'

function readableScale() { return Math.min(1, (size.width - 24) / nodeWidth) }
function narrow() { return size.width < nodeWidth * 2 + 64 }

function clampAxis(offset: number, frame: number, content: number) {
  return Math.max(40 - content, Math.min(frame - 40, offset))
}
function pan(x: number, y: number) {
  camera.x = clampAxis(x, size.width, layout.value.width * camera.scale)
  camera.y = clampAxis(y, size.height, layout.value.height * camera.scale)
}
function zoom(scale: number, x = size.width / 2, y = size.height / 2, fromX = x, fromY = y) {
  cameraIntent = 'manual'
  const min = Math.min(0.25, fitScale())
  const next = Math.max(min, Math.min(2, scale))
  const ratio = next / camera.scale
  camera.scale = next
  pan(x - (fromX - camera.x) * ratio, y - (fromY - camera.y) * ratio)
}
function fitScale() {
  return Math.min(1, (size.width - 20) / layout.value.width, (size.height - 20) / layout.value.height)
}
function fit() {
  if (size.width < 40 || size.height < 40) return
  cameraIntent = 'fit'
  camera.scale = fitScale()
  pan((size.width - layout.value.width * camera.scale) / 2, (size.height - layout.value.height * camera.scale) / 2)
}
function center(id: string | null | undefined, scale = camera.scale) {
  const item = layout.value.byId.get(id ?? '')
  if (!item || size.width < 40 || size.height < 40) return
  camera.scale = scale
  pan(size.width / 2 - (item.x + nodeWidth / 2) * scale, size.height / 2 - (item.y + nodeHeight / 2) * scale)
}
function centerReadable(id = active.value) {
  cameraIntent = 'manual'
  center(id, 1)
}
function present() {
  if (size.width < 40 || size.height < 40 || !active.value) return
  if (narrow()) {
    center(active.value, readableScale())
  } else if (fitScale() >= 0.78) {
    camera.scale = fitScale()
    pan((size.width - layout.value.width * camera.scale) / 2, 12)
  } else {
    camera.scale = readableScale()
    const node = layout.value.byId.get(active.value)!
    pan(18 - node.x * camera.scale, 18 - node.y * camera.scale)
  }
}
function selectNode(id: string) {
  emit('select', id)
  if (!narrow()) return
  if (cameraIntent === 'fit') centerReadable(id)
  else center(id)
}
function reveal(id: string) {
  const item = layout.value.byId.get(id)
  if (!item) return
  const left = item.x * camera.scale + camera.x, top = item.y * camera.scale + camera.y
  const x = Math.min(16, size.width - 16 - nodeWidth * camera.scale)
  const y = Math.min(16, size.height - 16 - nodeHeight * camera.scale)
  if (left < 0 || top < 0 || left + nodeWidth * camera.scale > size.width || top + nodeHeight * camera.scale > size.height) {
    pan(camera.x + x - left, camera.y + y - top)
  }
}
function activate(id: string) {
  emit('select', id)
  viewport.value?.querySelector<HTMLButtonElement>(`[data-node="${id}"]`)?.focus({ preventScroll: true })
  reveal(id)
}
function keydown(event: KeyboardEvent) {
  if (event.altKey || event.ctrlKey || event.metaKey || event.shiftKey) return
  const current = (event.target as HTMLElement).closest<HTMLElement>('[data-node]')?.dataset.node
  if (event.key === '+' || event.key === '=') zoom(camera.scale * 1.25)
  else if (event.key === '-') zoom(camera.scale / 1.25)
  else if (event.key === '0') fit()
  else if (current) {
    const ordered = layout.value.positions
    const i = ordered.findIndex(item => item.node.taskId === current)
    const links = relations.value.get(current)
    let target: string | undefined
    if (event.key === 'Home') target = ordered[0]?.node.taskId
    else if (event.key === 'End') target = ordered.at(-1)?.node.taskId
    else if (event.key === 'ArrowLeft') target = links?.prerequisites[0]?.taskId ?? ordered[i - 1]?.node.taskId
    else if (event.key === 'ArrowRight') target = links?.next[0]?.taskId ?? ordered[i + 1]?.node.taskId
    else if (event.key === 'ArrowUp') target = ordered[i - 1]?.node.taskId
    else if (event.key === 'ArrowDown') target = ordered[i + 1]?.node.taskId
    else return
    if (target) activate(target)
  } else {
    if (event.key === 'ArrowLeft') pan(camera.x + 64, camera.y)
    else if (event.key === 'ArrowRight') pan(camera.x - 64, camera.y)
    else if (event.key === 'ArrowUp') pan(camera.x, camera.y + 64)
    else if (event.key === 'ArrowDown') pan(camera.x, camera.y - 64)
    else return
    cameraIntent = 'manual'
  }
  event.preventDefault()
}

type Point = { x: number, y: number }
const pointers = new Map<number, Point>()
let origin: Point | null = null
let suppressClick = false
function start(event: PointerEvent) {
  if (event.button !== 0 || pointers.size === 2 || !viewport.value) return
  const point = { x: event.clientX, y: event.clientY }
  if (!pointers.size) { origin = point; suppressClick = false }
  pointers.set(event.pointerId, point)
  // Capture to the original target so a stationary touch remains a normal node button tap.
  const target = event.target as Element
  target.setPointerCapture(event.pointerId)
  if (pointers.size === 2) { moving.value = true; suppressClick = true }
}
function move(event: PointerEvent) {
  const before = pointers.get(event.pointerId)
  if (!before || !viewport.value) return
  const now = { x: event.clientX, y: event.clientY }
  if (pointers.size === 2) {
    for (const [id, other] of pointers) {
      if (id === event.pointerId) continue
      const priorDistance = Math.hypot(before.x - other.x, before.y - other.y)
      const distance = Math.hypot(now.x - other.x, now.y - other.y)
      if (priorDistance && distance) {
        const { left, top } = viewport.value.getBoundingClientRect()
        zoom(camera.scale * distance / priorDistance,
          (now.x + other.x) / 2 - left, (now.y + other.y) / 2 - top,
          (before.x + other.x) / 2 - left, (before.y + other.y) / 2 - top)
      }
      break
    }
  } else {
    if (!moving.value && origin && Math.hypot(now.x - origin.x, now.y - origin.y) < 6) return
    moving.value = true
    suppressClick = true
    cameraIntent = 'manual'
    pan(camera.x + now.x - before.x, camera.y + now.y - before.y)
  }
  pointers.set(event.pointerId, now)
}
function end(event: PointerEvent) {
  pointers.delete(event.pointerId)
  if (!pointers.size) { moving.value = false; origin = null }
}
function blockDragClick(event: MouseEvent) {
  if (suppressClick && event.detail > 0) {
    suppressClick = false
    event.preventDefault()
    event.stopPropagation()
  }
}

const fullButton = useTemplateRef<HTMLButtonElement>('fullButton')
async function openFullscreen() {
  const screen = dialog.value
  if (!screen) return
  fullscreen.value = true
  screen.showModal()
  await nextTick()
  viewport.value?.focus({ preventScroll: true })
}
async function closed() {
  fullscreen.value = false
  await nextTick()
  fullButton.value?.focus({ preventScroll: true })
}
let observer: ResizeObserver | undefined
onMounted(() => {
  observer = new ResizeObserver(([entry]) => {
    if (!entry || !entry.contentRect.width || !entry.contentRect.height) return
    const previous = { ...size }
    size.width = entry.contentRect.width
    size.height = entry.contentRect.height
    if (!previous.width || !previous.height) present()
    else pan(camera.x + (size.width - previous.width) / 2, camera.y + (size.height - previous.height) / 2)
  })
  if (viewport.value) observer.observe(viewport.value)
})
onBeforeUnmount(() => observer?.disconnect())
watch(layout, () => {
  const task = active.value
  if (!task) return
  if (cameraIntent === 'auto') present()
  else if (cameraIntent === 'fit') fit()
  else reveal(task)
})
watch(() => props.selected, (id) => { if (id) reveal(id) })
</script>

<template>
  <dialog ref="dialog" class="graph-dialog" aria-label="依赖图谱全屏" @close="closed">
    <div class="dialog-bar">
      <h3>任务依赖图谱</h3>
      <button class="button secondary" @click="dialog?.close()">退出全屏</button>
    </div>
    <div :id="`${marker}-fullscreen`" class="dialog-canvas" />
  </dialog>
  <Teleport :to="`#${marker}-fullscreen`" :disabled="!fullscreen" defer>
    <div class="graph-canvas" :class="{ 'graph-canvas-full': fullscreen }">
      <div class="canvas-tools" aria-label="画布控制" role="group">
        <button class="button secondary" aria-label="缩小图谱" @click="zoom(camera.scale / 1.25)">−</button>
        <output aria-label="缩放比例">{{ zoomPercent }}%</output>
        <button class="button secondary" aria-label="放大图谱" @click="zoom(camera.scale * 1.25)">+</button>
        <button class="button secondary" aria-label="按原大小居中当前任务" @click="centerReadable()">1× 居中</button>
        <button class="button secondary" @click="fit">适应画布</button>
        <button v-if="!fullscreen" ref="fullButton" class="button secondary" @click="openFullscreen">全屏</button>
        <span class="arrow-key">前置 <span aria-hidden="true">→</span> 后续</span>
      </div>
      <div
        ref="viewport" class="graph-viewport" :class="{ moving }" role="region" aria-label="任务网络画布"
        :aria-describedby="instructions" tabindex="0" @keydown="keydown" @pointerdown="start" @pointermove="move"
        @pointerup="end" @pointercancel="end" @lostpointercapture="end" @click.capture="blockDragClick"
      >
        <div class="graph-world" :style="worldStyle">
          <svg :width="layout.width" :height="layout.height" aria-hidden="true" class="graph-edges">
            <defs><marker :id="marker" markerWidth="7" markerHeight="7" refX="6" refY="3.5" orient="auto">
              <path d="M0,0 L7,3.5 L0,7 Z" fill="currentColor" />
            </marker></defs>
            <path
              v-for="edge in layout.links" :key="`${edge.taskId}:${edge.prerequisiteId}`" :d="edge.path"
              :marker-end="`url(#${marker})`" :class="{ marked: edge.taskId === selected || edge.prerequisiteId === selected }"
            />
          </svg>
          <button
            v-for="item in layout.positions" :key="item.node.taskId" type="button" :data-node="item.node.taskId" class="graph-node"
            :style="{ left: `${item.x}px`, top: `${item.y}px`, width: `${nodeWidth}px`, height: `${nodeHeight}px` }"
            :tabindex="item.node.taskId === active ? 0 : -1" :aria-pressed="item.node.taskId === selected"
            :aria-label="`${item.node.title}，${graphStates[item.node.state]}，${groups.get(item.node.stageId ?? '') ?? '未分组'}`"
            @click="selectNode(item.node.taskId)"
          >
            <span class="node-title">{{ item.node.title }}</span>
            <span class="node-meta" :data-state="item.node.state">{{ graphStates[item.node.state] }} <span class="node-group">{{ groups.get(item.node.stageId ?? '') ?? '未分组' }}</span></span>
          </button>
        </div>
      </div>
      <p v-if="layout.cycle" role="alert" class="cycle-warning">发现不能按顺序排列的关系。箭头仍显示已读取的关联，可切换到关系列表查看。</p>
      <p :id="instructions" class="canvas-help">拖动画布或双指缩放。键盘：画布上用方向键平移；任务上用方向键切换任务；+ / − 缩放，0 适应画布。</p>
    </div>
  </Teleport>
</template>

<style scoped>
.graph-canvas {
  display: grid;
  gap: 8px;
  min-width: 0;
}

.canvas-tools {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.canvas-tools :is(button, output), .dialog-bar button { min-height: 44px; }

.canvas-tools button {
  min-width: 44px;
  padding-inline: 12px;
}

.canvas-tools output {
  display: grid;
  place-items: center;
  min-width: 46px;
  font-variant-numeric: tabular-nums;
}

.arrow-key {
  margin-inline-start: auto;
  color: var(--color-muted);
  font-size: 0.875rem;
}

.graph-viewport {
  position: relative;
  height: clamp(300px, 54dvh, 560px);
  overflow: clip;
  cursor: grab;
  touch-action: none;
  user-select: none;
  border: 1px solid var(--color-border);
  border-radius: 14px;
  background: radial-gradient(circle, var(--color-border) 1px, transparent 1px) var(--color-background) 0 0 / 18px 18px;
}

.graph-viewport:focus-visible {
  outline: 3px solid var(--color-focus);
  outline-offset: 2px;
}

.graph-viewport.moving, .graph-viewport.moving button { cursor: grabbing; }

.graph-world {
  position: absolute;
  inset: 0 auto auto 0;
  transform-origin: 0 0;
}

.graph-edges {
  position: absolute;
  color: var(--color-muted);
  pointer-events: none;
}

.graph-edges > path {
  fill: none;
  stroke: currentcolor;
  stroke-width: 1.6;
}

.graph-edges .marked {
  stroke: var(--color-primary);
  stroke-width: 3;
}

.graph-node {
  position: absolute;
  display: grid;
  grid-template-rows: 1fr auto;
  gap: 4px;
  text-align: start;
  line-height: 1.35;
  padding: 9px 12px;
  color: var(--color-foreground);
  background: var(--color-surface);
  border: 1px solid var(--color-muted);
  border-radius: 12px;
  touch-action: none;
}

.graph-node:is(:hover, [aria-pressed="true"]) {
  background: var(--color-soft);
  border-color: var(--color-primary);
}

.graph-node[aria-pressed="true"] { box-shadow: inset 0 0 0 2px var(--color-primary); }

.node-title {
  display: -webkit-box;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
  overflow: hidden;
  overflow-wrap: anywhere;
  font-weight: 650;
}

.node-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  color: var(--color-muted);
  font-size: 0.8125rem;
  white-space: nowrap;
}

.node-meta[data-state="COMPLETED"] { color: var(--color-success); }
.node-meta[data-state="BLOCKED"] { color: var(--color-warning); }

.node-group {
  color: var(--color-muted);
  overflow: hidden;
  text-overflow: ellipsis;
}

.canvas-help {
  color: var(--color-muted);
  font-size: 0.875rem;
}

.cycle-warning { color: var(--color-warning); }

.graph-dialog {
  width: 100%;
  max-width: none;
  height: 100%;
  max-height: none;
  margin: 0;
  padding: max(8px, env(safe-area-inset-top)) max(12px, env(safe-area-inset-right)) max(12px, env(safe-area-inset-bottom)) max(12px, env(safe-area-inset-left));
  background: var(--color-surface);
  color: var(--color-foreground);
  border: 0;
}

.graph-dialog[open] {
  display: grid;
  grid-template-rows: auto 1fr;
  gap: 12px;
}

.dialog-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.dialog-canvas { min-height: 0; }

.graph-canvas-full {
  height: 100%;
  grid-template-rows: auto minmax(180px, 1fr) auto;
}

.graph-canvas-full .graph-viewport { height: auto; }

@media (width <= 600px) { .arrow-key { margin-inline-start: 0; } }
</style>
