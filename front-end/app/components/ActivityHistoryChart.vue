<script setup lang="ts">
import {
  activityDateTime,
  activityMean,
  activityNumber,
  activityShortTime,
  activityStatuses,
} from '~/utils/activity-display'
import type { ActivityPoint } from '~/utils/minecraft-activity'

const props = defineProps<{ points: readonly ActivityPoint[]; daily: boolean }>()
const id = useId()
const tableOpen = ref(false)
const tablePage = ref(0)
const rowsPerPage = 24
const rows = computed(() => props.points.slice(tablePage.value * rowsPerPage, (tablePage.value + 1) * rowsPerPage))
watch(
  () => props.points,
  () => {
    tablePage.value = 0
  },
)

const chart = computed(() => {
  let complete = 0
  let expected = 0
  let gapCount = 0
  let highest = 0
  for (const point of props.points) {
    complete += point.completeSamples
    expected += point.expectedSamples
    if (point.status !== 'COMPLETE' || (point.count === null && point.peak === null)) gapCount++
    else highest = Math.max(highest, point.count ?? 0, point.peak ?? 0)
  }
  const step = Math.max(1, Math.ceil(highest / 3))
  const start = props.points[0]
  const end = props.points[props.points.length - 1]
  const startTime = start ? Date.parse(start.at) : 0
  const span = end && start ? Date.parse(end.at) - startTime : 0
  function seriesPath(key: 'count' | 'peak') {
    let path = ''
    let continuing = false
    for (let index = 0; index < props.points.length; index++) {
      const point = props.points[index]!
      const value = point.status === 'COMPLETE' ? point[key] : null
      if (value === null) {
        continuing = false
        continue
      }
      const x = span ? ((Date.parse(point.at) - startTime) / span) * 1000 : 500
      const y = 100 - (value / (step * 3)) * 100
      path += `${continuing ? 'L' : 'M'}${x.toFixed(2)},${y.toFixed(2)}`
      const next = props.points[index + 1]
      if (!continuing && (!next || next.status !== 'COMPLETE' || next[key] === null)) path += 'h0.01'
      continuing = true
    }
    return path
  }
  return {
    mean: seriesPath('count'),
    peak: seriesPath('peak'),
    ticks: [3, 2, 1, 0].map(value => value * step),
    complete,
    expected,
    gapCount,
  }
})
const timeLabels = computed(() => {
  const first = props.points[0]
  const last = props.points.length > 1 ? props.points[props.points.length - 1] : undefined
  const mid =
    first && last && props.points.length > 2
      ? new Date((Date.parse(first.at) + Date.parse(last.at)) / 2).toISOString()
      : undefined
  return { first: first?.at, middle: mid, last: last?.at }
})
</script>

<template>
  <div>
    <p v-if="!points.length" class="state-message" role="status">所选范围内没有可显示的采样记录。</p>
    <template v-else>
      <figure class="history-figure">
        <figcaption class="history-coverage">
          <strong v-if="chart.expected">采样覆盖：{{ activityNumber(chart.complete) }} / {{ activityNumber(chart.expected) }} 次完整采样</strong>
          <strong v-else>采样覆盖：没有预期采样记录</strong>
          <span> · {{ daily ? '逐日' : '按时间段' }}，上海时间</span>
          <p v-if="chart.gapCount">{{ activityNumber(chart.gapCount) }} 个时段无完整观测，断线不表示 0 人。</p>
          <p>折线只连接完整时段；部分观测的读数与覆盖情况见明细。</p>
        </figcaption>
        <template v-if="chart.mean || chart.peak">
          <ul class="history-legend">
            <li v-if="chart.mean && chart.mean === chart.peak">
              <span aria-hidden="true" class="legend-line" />采样平均人数与峰值重合</li>
            <template v-else>
              <li v-if="chart.mean">
                <span aria-hidden="true" class="legend-line" />采样平均人数</li>
              <li v-if="chart.peak">
                <span aria-hidden="true" class="legend-line peak" />采样峰值</li>
            </template>
          </ul>
          <div class="history-plot">
            <span class="axis-unit" aria-hidden="true">人</span>
            <div class="axis-numbers" aria-hidden="true">
              <span v-for="tick in chart.ticks" :key="tick">{{ activityNumber(tick) }}</span>
            </div>
            <svg
              :aria-labelledby="`${id}-chart-title ${id}-chart-desc`"
              role="img"
              viewBox="0 -2 1000 104"
              preserveAspectRatio="none"
            >
              <title :id="`${id}-chart-title`">历史在线人数折线图</title>
              <desc :id="`${id}-chart-desc`">{{ chart.mean && chart.mean === chart.peak ? '采样平均人数与峰值重合。' : '实线是采样平均人数，虚线是采样峰值。' }}缺少完整观测时断开。下方可按时段查看采样明细。</desc>
              <path
                class="plot-grid"
                d="M0 0H1000M0 33.333H1000M0 66.667H1000M0 100H1000"
                vector-effect="non-scaling-stroke"
              />
              <path
                v-if="chart.peak && chart.peak !== chart.mean"
                class="plot-series peak"
                :d="chart.peak"
                vector-effect="non-scaling-stroke"
              />
              <path v-if="chart.mean" class="plot-series" :d="chart.mean" vector-effect="non-scaling-stroke" />
            </svg>
            <div aria-hidden="true" class="axis-times" :class="{ 'single-time': !timeLabels.last }">
              <time
                v-if="timeLabels.first"
                :datetime="timeLabels.first"
              >{{ activityShortTime(timeLabels.first, !daily) }}</time>
              <time
                v-if="timeLabels.middle"
                class="axis-middle"
                :datetime="timeLabels.middle"
              >{{ activityShortTime(timeLabels.middle, !daily) }}</time>
              <time
                v-if="timeLabels.last"
                :datetime="timeLabels.last"
              >{{ activityShortTime(timeLabels.last, !daily) }}</time>
            </div>
          </div>
        </template>
        <p v-else class="state-message" role="status">所选范围内没有可绘制的完整观测。可查看采样明细了解各时段状态。</p>
      </figure>
      <details class="history-details" @toggle="tableOpen = ($event.currentTarget as HTMLDetailsElement).open">
        <summary>查看各时段与采样覆盖</summary>
        <template v-if="tableOpen">
          <div class="table-scroll" role="region" aria-label="在线历史采样明细表" tabindex="0">
            <table>
              <caption>在线历史采样明细（上海时间）</caption>
              <thead>
                <tr>
                  <th scope="col">时段起点</th>
                  <th scope="col">观测状态</th>
                  <th scope="col">平均／已观测人数</th>
                  <th scope="col">采样峰值</th>
                  <th scope="col">完整／预期采样</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="point in rows" :key="point.at">
                  <th scope="row">
                    <time :datetime="point.at">{{ activityDateTime(point.at) }}</time>
                  </th>
                  <td>{{ activityStatuses[point.status] }}</td>
                  <td>{{ point.count === null ? '未知' : point.completeSamples ? activityMean(point.count) : `${activityNumber(point.count)}（已观测）` }}</td>
                  <td>{{ point.peak !== null ? activityNumber(point.peak) : '未知' }}</td>
                  <td>{{ point.expectedSamples ? `${activityNumber(point.completeSamples)} / ${activityNumber(point.expectedSamples)}` : '无预期采样' }}</td>
                </tr>
              </tbody>
            </table>
          </div>
          <div v-if="points.length > rowsPerPage" class="actions">
            <button
              class="button secondary"
              type="button"
              :disabled="tablePage === 0"
              @click="tablePage--"
            >上一页采样</button>
            <button
              class="button secondary"
              type="button"
              :disabled="(tablePage + 1) * rowsPerPage >= points.length"
              @click="tablePage++"
            >下一页采样</button>
            <p
              class="activity-note"
              role="status"
            >明细第 {{ tablePage + 1 }} / {{ Math.ceil(points.length / rowsPerPage) }} 页</p>
          </div>
        </template>
      </details>
    </template>
  </div>
</template>

<style scoped>
.history-figure {
  margin: 0;
}

.history-coverage {
  margin-bottom: 14px;
  color: var(--color-muted);
  font-size: 0.875em;
}

.history-coverage strong {
  color: var(--color-foreground);
}

.history-legend {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 18px;
  padding: 0;
  margin: 0 0 8px;
  list-style: none;
  font-size: 0.875em;
}

.history-legend li {
  display: flex;
  align-items: center;
  gap: 6px;
}

.legend-line {
  width: 18px;
  border-top: 2px solid var(--color-foreground);
}

.legend-line.peak {
  border-top: 2px dashed var(--color-muted);
}

.history-plot {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr);
  column-gap: 8px;
  align-items: center;
  color: var(--color-muted);
  font-size: 0.8125em;
  font-variant-numeric: tabular-nums;
}

.axis-unit {
  grid-column: 1 / -1;
  margin-bottom: 4px;
  text-align: start;
}

.axis-numbers {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  align-self: stretch;
  text-align: end;
  line-height: 1;
}

.history-plot svg {
  width: 100%;
  height: clamp(150px, 28vw, 260px);
  overflow: visible;
}

.plot-grid {
  stroke: var(--color-border);
}

.plot-series {
  fill: none;
  stroke: var(--color-foreground);
  stroke-width: 2.5;
  stroke-linecap: round;
  stroke-linejoin: round;
}

.plot-series.peak {
  stroke: var(--color-muted);
  stroke-dasharray: 4 4;
  stroke-width: 2;
}

.axis-times {
  display: grid;
  grid-column: 2;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 6px;
  margin-top: 5px;
}

.axis-times.single-time {
  grid-template-columns: minmax(0, 1fr);
  text-align: center;
}

.axis-middle {
  grid-column: 2;
  text-align: center;
}

.axis-times time {
  min-width: 0;
  overflow-wrap: anywhere;
}

.axis-times:not(.single-time) time:last-child {
  grid-column: 3;
  text-align: end;
}

.history-details {
  margin-top: 12px;
  border-top: 1px solid var(--color-border);
}

.history-details summary {
  min-height: 44px;
  padding-block: 10px;
  color: var(--color-primary);
  cursor: pointer;
}

.history-details .table-scroll:focus-visible {
  outline: 3px solid var(--color-focus);
  outline-offset: 2px;
}

.history-details table th,
.history-details table td {
  padding-inline: 6px;
}

.history-details table caption {
  text-align: start;
}

.history-details .actions {
  align-items: center;
}

@media (width <= 540px) {
  .axis-middle {
    display: none;
  }
}
</style>
