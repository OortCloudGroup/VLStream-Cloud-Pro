<template>
  <div ref="cardRef" class="srg-card" :class="{ 'is-fullscreen': isFullscreen, 'has-above-video': Boolean($slots['above-video']) }" :style="{ '--srg-ratio': String(videoRatio) }">
    <!-- Top Stage Header + Drawing Toolbar -->
    <header class="srg-toolbar">
      <div class="srg-toolbar-left">
        <strong class="srg-stage-title">{{ stageHeading }}</strong>
        <slot name="header-metrics" />

        <div class="srg-tool-group">
          <button
            v-if="isLineAllowed"
            type="button"
            class="srg-tool-btn"
            :class="{ 'is-active': activeTool === 'line' }"
            :disabled="disabled"
            @click="selectTool('line')"
          >
            画警戒线
          </button>
          <button
            v-if="isRectAllowed"
            type="button"
            class="srg-tool-btn"
            :class="{ 'is-active': activeTool === 'rect' }"
            :disabled="disabled"
            @click="selectTool('rect')"
          >
            画矩形
          </button>
          <button
            v-if="isPolygonAllowed"
            type="button"
            class="srg-tool-btn"
            :class="{ 'is-active': activeTool === 'polygon' }"
            :disabled="disabled"
            @click="selectTool('polygon')"
          >
            画多边形
          </button>
          <button
            v-if="polyDrawingOpen && draftPoly.length >= 3"
            type="button"
            class="srg-tool-btn is-confirm"
            :disabled="disabled"
            @click="finishPolygon"
          >
            完成多边形 ({{ draftPoly.length }})
          </button>
          <button
            v-if="polyDrawingOpen && draftPoly.length"
            type="button"
            class="srg-tool-btn"
            :disabled="disabled"
            @click="undoPolygonVertex"
          >
            撤销顶点
          </button>
          <button
            v-if="polyDrawingOpen"
            type="button"
            class="srg-tool-btn"
            :disabled="disabled"
            @click="cancelPolygon"
          >
            取消绘制
          </button>
          <button
            v-if="!polyDrawingOpen"
            type="button"
            class="srg-tool-btn is-accent"
            :disabled="disabled"
            :title="isQuickLineMode ? '一键在画面中央生成标准警戒线' : '一键生成铺满整个画面的检测框（四周微留边距便于拖拽微调）'"
            @click="quickDrawFull"
          >
            <MoveHorizontal v-if="isQuickLineMode" :size="13" />
            <Scan v-else :size="13" />
            <span>{{ isQuickLineMode ? '一键画线' : '一键画框' }}</span>
          </button>
          <button
            v-if="isLineAllowed && displayPoints.length === 2 && !polyDrawingOpen"
            type="button"
            class="srg-tool-btn"
            :disabled="disabled"
            @click="reverseLine"
          >
            反转方向
          </button>
          <button
            type="button"
            class="srg-tool-btn"
            :disabled="disabled || (!points.length && !draftPoly.length)"
            @click="clearAll"
          >
            清除绘制
          </button>
        </div>
      </div>

      <div class="srg-toolbar-right">
        <button type="button" class="srg-tool-btn is-ghost" @click="toggleFullscreen">
          <Minimize2 v-if="isFullscreen" :size="13" />
          <Maximize2 v-else :size="13" />
          <span>{{ isFullscreen ? '退出全屏' : '全屏显示' }}</span>
        </button>
        <button
          v-if="liveVideoEnabled && device?.online && !device?.dataOnly"
          type="button"
          class="srg-tool-btn is-ghost"
          @click="refreshVideo"
        >
          <RefreshCw :size="13" />
          <span>刷新画面</span>
        </button>
        <button
          v-if="device?.online && !device?.dataOnly"
          type="button"
          class="srg-tool-btn is-ghost"
          @click="toggleLiveVideo"
        >
          <Grid3X3 v-if="liveVideoEnabled" :size="13" />
          <Video v-else :size="13" />
          <span>{{ liveVideoEnabled ? '校准板' : '实时画面' }}</span>
        </button>
      </div>
    </header>

    <div v-if="$slots['above-video']" class="srg-above-video">
      <slot name="above-video" />
    </div>

    <!-- Hero Video + SVG Geometry Canvas -->
    <div class="srg-stage-well">
      <div class="srg-stage" :class="{ 'is-grid-bg': !liveVideoEnabled || !device?.online }">
        <div
          v-if="liveVideoEnabled && device?.online && !device?.dataOnly"
          class="srg-player-layer"
          :class="{ 'is-interactive': playerInteractive }"
        >
          <VlsDevicePlayer
            ref="playerRef"
            :key="playerKey"
            :device="device"
            :compact-status="false"
            :hide-controls="true"
            @status-change="onPlayerStatus"
            @video-size="onVideoSize"
          />
        </div>
        <div v-else class="srg-grid-fallback">
          <div v-if="!device?.dataOnly || (!points.length && !polyDrawingOpen)" class="srg-grid-hint">
            <el-icon><VideoCamera /></el-icon>
            <span>{{ !device?.online ? '设备当前离线，已切换至归一化校准画板' : '校准画板模式 · 可直接拖拽或选点绘制' }}</span>
          </div>
        </div>

        <svg
          ref="svgRef"
          class="srg-overlay"
          :class="{ 'is-drawing': !disabled && !playerInteractive, 'is-pass-through': playerInteractive }"
          :viewBox="`0 0 1000 ${svgHeight}`"
          preserveAspectRatio="none"
          role="img"
          :aria-label="isLineOnly ? '警戒线绘制区' : '检测区域绘制区'"
          @pointerdown="onSurfaceDown"
          @pointermove="onSurfaceMove"
          @pointerup="onSurfaceUp"
          @pointercancel="cancelDrag"
          @lostpointercapture="cancelDrag"
        >
          <defs>
            <marker :id="arrowId" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse">
              <path d="M0 0L10 5L0 10Z" fill="#f59e0b" />
            </marker>
          </defs>

          <!-- Translucent counting band for passenger_flow 2-point lines -->
          <polygon
            v-if="isFlowLineBand && lineBandCoords"
            :points="lineBandCoords"
            fill="rgba(36, 104, 242, 0.14)"
            stroke="#60a5fa"
            stroke-width="1.5"
            stroke-dasharray="7 5"
            vector-effect="non-scaling-stroke"
          />

          <!-- Filled polygon preview -->
          <polygon
            v-if="!isLineShape && displayPoints.length >= 3 && !polyDrawingOpen"
            :points="svgCoords(displayPoints)"
            :fill="geometryError ? 'rgba(239, 68, 68, 0.16)' : 'rgba(36, 104, 242, 0.18)'"
            :stroke="geometryError ? '#ef4444' : '#2468f2'"
            vector-effect="non-scaling-stroke"
            stroke-width="2.5"
          />

          <!-- Open polyline while drawing or 2-pt line -->
          <polyline
            v-else-if="displayPoints.length >= 2"
            :points="svgCoords(displayPoints)"
            fill="none"
            :stroke="geometryError ? '#ef4444' : '#2468f2'"
            vector-effect="non-scaling-stroke"
            stroke-width="3"
          />

          <!-- Dashed preview segment while clicking polygon vertices -->
          <line
            v-if="polyDrawingOpen && cursorPoint && draftPoly.length"
            :x1="sx(draftPoly[draftPoly.length - 1].x)"
            :y1="sy(draftPoly[draftPoly.length - 1].y)"
            :x2="sx(cursorPoint.x)"
            :y2="sy(cursorPoint.y)"
            stroke="#60a5fa"
            stroke-width="2"
            stroke-dasharray="8 6"
            vector-effect="non-scaling-stroke"
          />

          <!-- Highlighted outer entry / inner exit edges for directional passenger_flow polygon -->
          <g v-if="isDirectionalPolygon && displayPoints.length >= 3 && !polyDrawingOpen">
            <line
              v-for="edge in directionalEdges"
              :key="edge.index"
              :x1="sx(edge.a.x)"
              :y1="sy(edge.a.y)"
              :x2="sx(edge.b.x)"
              :y2="sy(edge.b.y)"
              :stroke="edge.role === 'entry' ? '#10b981' : edge.role === 'exit' ? '#f59e0b' : 'transparent'"
              stroke-width="6"
              vector-effect="non-scaling-stroke"
              stroke-linecap="round"
            />
            <g v-for="edge in directionalEdges" :key="'lbl-' + edge.index" :transform="`translate(${sx(edge.mx)}, ${sy(edge.my)})`">
              <rect
                x="-28"
                y="-11"
                width="56"
                height="22"
                rx="11"
                :fill="edge.role === 'entry' ? '#059669' : edge.role === 'exit' ? '#d97706' : 'rgba(15,23,42,0.72)'"
              />
              <text text-anchor="middle" dominant-baseline="central" class="srg-edge-tag">
                {{ edge.role === 'entry' ? `外侧` : edge.role === 'exit' ? `内侧` : `E${edge.index}` }}
              </text>
            </g>
          </g>

          <!-- Direction arrow for 2-pt line -->
          <g v-if="lineSides">
            <line
              :x1="sx((direction === 'out' ? lineSides.pos : lineSides.neg).x)"
              :y1="sy((direction === 'out' ? lineSides.pos : lineSides.neg).y)"
              :x2="sx((direction === 'out' ? lineSides.neg : lineSides.pos).x)"
              :y2="sy((direction === 'out' ? lineSides.neg : lineSides.pos).y)"
              stroke="#f59e0b"
              stroke-width="4"
              vector-effect="non-scaling-stroke"
              :marker-end="`url(#${arrowId})`"
              :marker-start="direction === 'both' ? `url(#${arrowId})` : undefined"
            />
            <text :x="sx(lineSides.pos.x)" :y="sy(lineSides.pos.y) - 14" class="srg-side-lbl">＋</text>
            <text :x="sx(lineSides.neg.x)" :y="sy(lineSides.neg.y) - 14" class="srg-side-lbl">−</text>
          </g>

          <!-- Vertex handles -->
          <g
            v-for="(pt, idx) in displayPoints"
            :key="idx"
            :transform="`translate(${sx(pt.x)}, ${sy(pt.y)})`"
            class="srg-handle"
            :class="{ 'is-disabled': disabled }"
            @pointerdown.stop="onHandleDown($event, idx)"
          >
            <circle r="18" fill="transparent" />
            <circle
              :r="polyDrawingOpen && idx === 0 && draftPoly.length >= 3 ? 13 : 10"
              fill="#ffffff"
              :stroke="polyDrawingOpen && idx === 0 && draftPoly.length >= 3 ? '#10b981' : '#2468f2'"
              stroke-width="3"
            />
            <text text-anchor="middle" dominant-baseline="central" class="srg-pt-lbl">
              {{ isLineShape ? (idx === 0 ? 'A' : 'B') : idx + 1 }}
            </text>
          </g>
        </svg>
      </div>
    </div>

    <!-- Slim Bottom Status Strip -->
    <div v-if="device?.dataOnly && isFlow && points.length && !polyDrawingOpen" class="srg-coordinates">
      <span v-if="ruleId" class="srg-rule-id" :title="ruleId">{{ $tp('规则编号') }} · {{ ruleId }}</span>
      <span>{{ $tp('归一化坐标') }}</span>
      <div v-for="(point, index) in points" :key="index">
        <b>{{ index + 1 }}</b>
        <label v-for="axis in ['x', 'y']" :key="axis">
          {{ axis.toUpperCase() }}
          <el-input-number :model-value="point[axis]" :disabled="disabled" :min="0" :max="1"
            :step="0.001" :controls="false" size="small" :aria-label="axis + (index + 1)"
            @change="changeCoordinate(index, axis, $event)" />
        </label>
      </div>
    </div>
    <footer class="srg-footer">
      <div class="srg-footer-left" :class="{ 'is-error': Boolean(geometryError) }" :role="geometryError ? 'alert' : 'status'">
        <span class="srg-status-dot" :class="statusDotClass" aria-hidden="true" />
        <span class="srg-footer-text">{{ geometryError || statusSummary }}</span>
      </div>
      <div class="srg-footer-right">
        <slot name="footer-right" />
      </div>
    </footer>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { VideoCamera } from '@element-plus/icons-vue'
import { Grid3X3, Maximize2, Minimize2, MoveHorizontal, RefreshCw, Scan, Video } from 'lucide-vue-next'
import VlsDevicePlayer from '@/components/VlsDevicePlayer.vue'
import { MODEL_FREE_VIDEO_TYPES, STATIC_OBJECT_TYPES, buildQuickFullGeometry, validateSmartGeometry } from '@/utils/smartRuleProtocol.mjs'

const props = defineProps({
  modelValue: { type: Object, default: () => ({ points: [] }) },
  eventType: { type: String, required: true },
  ruleId: { type: String, default: '' },
  direction: { type: String, default: 'both' },
  countingMode: { type: String, default: '' },
  flowShape: { type: String, default: '' },
  entryEdge: { type: Number, default: 0 },
  exitEdge: { type: Number, default: 1 },
  device: { type: Object, default: null },
  disabled: { type: Boolean, default: false }
})

const emit = defineEmits(['update:modelValue'])

const cardRef = ref(null)
const playerRef = ref(null)
const svgRef = ref(null)
const liveVideoEnabled = ref(Boolean(props.device?.online && !props.device?.dataOnly))
const playerKey = ref(0)
const playerState = ref('connecting')
const playerMessage = ref('')
const videoSize = ref({ width: 1920, height: 1080 })
const hasVideoSize = ref(false)
const isFullscreen = ref(false)

const activeTool = ref('rect')
const dragOrigin = ref(null)
const dragTarget = ref(null)
const dragHandleIndex = ref(-1)
const draftPoly = ref([])
const polyDrawingOpen = ref(false)
const cursorPoint = ref(null)
const drawError = ref('')
let activePointerId = null
const arrowId = `srg-arrow-${Math.random().toString(36).slice(2, 8)}`

const videoRatio = computed(() => {
  const { width, height } = videoSize.value
  if (width > 0 && height > 0) {
    return Math.max(0.5, Math.min(3.5, width / height))
  }
  return 16 / 9
})
const svgHeight = computed(() => Number((1000 / videoRatio.value).toFixed(2)))

const points = computed(() => (Array.isArray(props.modelValue?.points) ? props.modelValue.points : []))
const isFlow = computed(() => props.eventType === 'passenger_flow')
const isModelFreeRectOnly = computed(() => MODEL_FREE_VIDEO_TYPES.includes(props.eventType) || STATIC_OBJECT_TYPES.includes(props.eventType))
const isLineOnly = computed(() => props.eventType === 'line_crossing' || (isFlow.value && !props.countingMode))
const isLineAllowed = computed(() => isLineOnly.value || (isFlow.value && props.countingMode === 'directional' && props.flowShape !== 'polygon'))
const isRectAllowed = computed(() => !isLineOnly.value && !(isFlow.value && props.countingMode === 'directional' && props.flowShape === 'line'))
const isPolygonAllowed = computed(() => isRectAllowed.value && !isModelFreeRectOnly.value)
const isQuickLineMode = computed(() => isLineOnly.value || (isFlow.value && props.countingMode === 'directional' && props.flowShape !== 'polygon'))
const isDirectionalPolygon = computed(() => isFlow.value && props.countingMode === 'directional' && (props.flowShape === 'polygon' || displayPoints.value.length >= 3))

const stageHeading = computed(() => (
  isLineOnly.value || (isFlow.value && props.countingMode === 'directional' && props.flowShape === 'line')
    ? '警戒线与通行方向'
    : '检测区域'
))

const playerInteractive = computed(() => (
  liveVideoEnabled.value
  && Boolean(props.device?.online)
  && (playerState.value === 'failed' || playerState.value === 'awaiting-playback')
  && !polyDrawingOpen.value
  && !dragOrigin.value
))

const isLineShape = computed(() => {
  if (polyDrawingOpen.value) return false
  if (dragOrigin.value && dragTarget.value && dragHandleIndex.value === -1) {
    return activeTool.value === 'line'
  }
  return displayPoints.value.length === 2
})

const isFlowLineBand = computed(() => isFlow.value && Boolean(props.countingMode) && isLineShape.value && !polyDrawingOpen.value)

const displayPoints = computed(() => {
  if (polyDrawingOpen.value) return draftPoly.value
  if (dragOrigin.value && dragTarget.value && dragHandleIndex.value === -1) {
    return buildShape(dragOrigin.value, dragTarget.value, activeTool.value)
  }
  return points.value
})

const geometryError = computed(() => {
  if (drawError.value) return drawError.value
  if (polyDrawingOpen.value || !points.value.length) return ''
  try {
    validateSmartGeometry({ points: points.value }, props.eventType, props.countingMode || null, props.flowShape || null)
    return ''
  } catch (err) {
    return err.message
  }
})

const lineSides = computed(() => {
  if (displayPoints.value.length !== 2 || polyDrawingOpen.value) return null
  const [a, b] = displayPoints.value
  const len = Math.hypot(b.x - a.x, b.y - a.y)
  if (len < 0.05) return null
  const mx = (a.x + b.x) / 2
  const my = (a.y + b.y) / 2
  const nx = -(b.y - a.y) / len * 0.08
  const ny = (b.x - a.x) / len * 0.08
  return { pos: { x: mx + nx, y: my + ny }, neg: { x: mx - nx, y: my - ny } }
})

const lineBandCoords = computed(() => {
  if (displayPoints.value.length !== 2) return ''
  const [a, b] = displayPoints.value
  const len = Math.hypot(b.x - a.x, b.y - a.y)
  if (len < 0.05) return ''
  const dx = -(b.y - a.y) / len * 0.025
  const dy = (b.x - a.x) / len * 0.025
  return svgCoords([
    { x: a.x + dx, y: a.y + dy },
    { x: b.x + dx, y: b.y + dy },
    { x: b.x - dx, y: b.y - dy },
    { x: a.x - dx, y: a.y - dy }
  ])
})

const directionalEdges = computed(() => {
  const pts = displayPoints.value
  if (pts.length < 3) return []
  return pts.map((a, index) => {
    const b = pts[(index + 1) % pts.length]
    let role = ''
    if (index === props.entryEdge) role = 'entry'
    else if (index === props.exitEdge) role = 'exit'
    return { index, a, b, mx: (a.x + b.x) / 2, my: (a.y + b.y) / 2, role }
  })
})

const statusDotClass = computed(() => {
  if (geometryError.value) return 'is-red'
  if (liveVideoEnabled.value && props.device?.online) {
    if (playerState.value === 'playing') return 'is-green'
    if (playerState.value === 'failed') return 'is-amber'
    return 'is-blue'
  }
  return 'is-gray'
})

const statusSummary = computed(() => {
  let sourceLabel = '校准画板'
  if (liveVideoEnabled.value && props.device?.online) {
    if (playerState.value === 'playing') {
      sourceLabel = hasVideoSize.value ? `实时画面 ${videoSize.value.width}×${videoSize.value.height}` : '实时画面'
    } else if (playerState.value === 'failed') {
      sourceLabel = playerMessage.value ? `实时画面异常（${playerMessage.value}）` : '实时画面未连接，可点重连或切至校准板'
    } else {
      sourceLabel = playerMessage.value || '正在连接实时画面…'
    }
  }
  if (polyDrawingOpen.value) return `${sourceLabel} · 绘制中 ${draftPoly.value.length}/8 点`
  if (!points.value.length) return `${sourceLabel} · 尚未绘制`
  const n = points.value.length
  const shapeText = n === 2 ? '警戒线有效' : isModelFreeRectOnly.value ? '水平矩形有效' : isFlow.value ? '简单多边形有效' : '凸多边形有效'
  return `${sourceLabel} · ${n} 个顶点 · ${shapeText}`
})

watch(() => [props.eventType, props.countingMode, props.flowShape], () => {
  cancelDrag()
  draftPoly.value = []
  polyDrawingOpen.value = false
  drawError.value = ''
  if (isLineOnly.value || (isFlow.value && props.countingMode === 'directional' && props.flowShape === 'line')) {
    activeTool.value = 'line'
  } else {
    activeTool.value = 'rect'
  }
}, { immediate: true })

function onPlayerStatus(next) {
  if (next?.state) {
    playerState.value = next.state
    playerMessage.value = next.message || ''
  }
}

function onVideoSize(size) {
  if (size?.width > 0 && size?.height > 0) {
    videoSize.value = { width: size.width, height: size.height }
    hasVideoSize.value = true
  }
}

function refreshVideo() {
  playerState.value = 'connecting'
  playerMessage.value = '正在重连实时画面…'
  if (playerRef.value?.reconnect) {
    playerRef.value.reconnect()
  } else {
    playerKey.value++
  }
}

function toggleLiveVideo() {
  liveVideoEnabled.value = !liveVideoEnabled.value
  if (liveVideoEnabled.value) {
    playerState.value = 'connecting'
    playerMessage.value = '正在连接实时画面…'
  }
}

function onFullscreenChange() {
  isFullscreen.value = document.fullscreenElement === cardRef.value
}

async function toggleFullscreen() {
  try {
    if (document.fullscreenElement === cardRef.value) {
      await document.exitFullscreen()
    } else {
      await cardRef.value?.requestFullscreen?.()
    }
  } catch { /* ignore unsupported fullscreen environments */ }
}

onMounted(() => document.addEventListener('fullscreenchange', onFullscreenChange))
onBeforeUnmount(() => document.removeEventListener('fullscreenchange', onFullscreenChange))

function sx(x) { return x * 1000 }
function sy(y) { return y * svgHeight.value }

function svgCoords(pts) {
  return pts.map(p => `${sx(p.x)},${sy(p.y)}`).join(' ')
}

function roundNorm(val) {
  return Math.round(Math.max(0, Math.min(1, val)) * 1000) / 1000
}

function toPoint(event) {
  const rect = svgRef.value?.getBoundingClientRect()
  if (!rect || !rect.width || !rect.height) return null
  return {
    x: roundNorm((event.clientX - rect.left) / rect.width),
    y: roundNorm((event.clientY - rect.top) / rect.height)
  }
}

function buildShape(a, b, tool) {
  if (tool === 'line') return [a, b]
  const x1 = Math.min(a.x, b.x)
  const y1 = Math.min(a.y, b.y)
  const x2 = Math.max(a.x, b.x)
  const y2 = Math.max(a.y, b.y)
  return [{ x: x1, y: y1 }, { x: x2, y: y1 }, { x: x2, y: y2 }, { x: x1, y: y2 }]
}

function selectTool(tool) {
  cancelDrag()
  drawError.value = ''
  activeTool.value = tool
  if (tool === 'polygon') {
    draftPoly.value = []
    polyDrawingOpen.value = true
  } else {
    draftPoly.value = []
    polyDrawingOpen.value = false
  }
}

function changeCoordinate(index, axis, value) {
  if (disabledState() || !Number.isFinite(value)) return
  emitPoints(points.value.map((point, i) => i === index ? { ...point, [axis]: value } : point))
}

function emitPoints(nextPoints) {
  emit('update:modelValue', { points: nextPoints })
}

function undoPolygonVertex() {
  if (draftPoly.value.length) {
    draftPoly.value = draftPoly.value.slice(0, -1)
    drawError.value = ''
  }
}

function cancelPolygon() {
  polyDrawingOpen.value = false
  draftPoly.value = []
  cursorPoint.value = null
  drawError.value = ''
  activeTool.value = 'rect'
}

function reverseLine() {
  if (disabledState() || points.value.length !== 2) return
  emitPoints([points.value[1], points.value[0]])
}

function disabledState() {
  return props.disabled
}

function finishPolygon() {
  if (draftPoly.value.length < 3) {
    drawError.value = '多边形至少需要 3 个顶点'
    return
  }
  const finalized = draftPoly.value.map(p => ({ x: p.x, y: p.y }))
  polyDrawingOpen.value = false
  draftPoly.value = []
  cursorPoint.value = null
  activeTool.value = 'rect'
  drawError.value = ''
  emitPoints(finalized)
}

function clearAll() {
  if (props.disabled) return
  cancelDrag()
  draftPoly.value = []
  polyDrawingOpen.value = false
  drawError.value = ''
  emitPoints([])
}

function quickDrawFull() {
  if (props.disabled) return
  cancelDrag()
  draftPoly.value = []
  polyDrawingOpen.value = false
  cursorPoint.value = null
  drawError.value = ''
  activeTool.value = isQuickLineMode.value ? 'line' : 'rect'
  const next = buildQuickFullGeometry(props.eventType, props.countingMode || null, props.flowShape || null)
  emitPoints(next.points)
}

function cancelDrag() {
  dragOrigin.value = null
  dragTarget.value = null
  dragHandleIndex.value = -1
  activePointerId = null
}

function onSurfaceDown(event) {
  if (props.disabled || playerInteractive.value || event.button !== 0) return
  const pt = toPoint(event)
  if (!pt) return
  drawError.value = ''
  if (activeTool.value === 'polygon') {
    if (!polyDrawingOpen.value) {
      polyDrawingOpen.value = true
      draftPoly.value = [pt]
      return
    }
    if (draftPoly.value.length < 8) {
      draftPoly.value = [...draftPoly.value, pt]
      if (draftPoly.value.length === 8) finishPolygon()
    }
    return
  }
  activePointerId = event.pointerId
  dragHandleIndex.value = -1
  dragOrigin.value = pt
  dragTarget.value = pt
  svgRef.value?.setPointerCapture?.(event.pointerId)
}

function onHandleDown(event, index) {
  if (props.disabled || playerInteractive.value || event.button !== 0) return
  if (polyDrawingOpen.value && index === 0 && draftPoly.value.length >= 3) {
    finishPolygon()
    return
  }
  if (polyDrawingOpen.value) return
  drawError.value = ''
  activePointerId = event.pointerId
  dragHandleIndex.value = index
  svgRef.value?.setPointerCapture?.(event.pointerId)
}

function onSurfaceMove(event) {
  const pt = toPoint(event)
  if (!pt) return
  if (polyDrawingOpen.value) {
    cursorPoint.value = pt
    return
  }
  if (activePointerId !== event.pointerId) return
  if (dragHandleIndex.value >= 0) {
    const next = points.value.map(p => ({ x: p.x, y: p.y }))
    if (isModelFreeRectOnly.value && next.length === 4) {
      const oppIdx = (dragHandleIndex.value + 2) % 4
      const opp = next[oppIdx]
      emitPoints(buildShape(opp, pt, 'rect'))
    } else {
      next[dragHandleIndex.value] = pt
      emitPoints(next)
    }
    return
  }
  if (dragOrigin.value) {
    dragTarget.value = pt
  }
}

function onSurfaceUp(event) {
  if (activePointerId !== event.pointerId) return
  const pt = toPoint(event)
  if (dragHandleIndex.value === -1 && dragOrigin.value && pt) {
    const candidate = buildShape(dragOrigin.value, pt, activeTool.value)
    try {
      validateSmartGeometry({ points: candidate }, props.eventType, props.countingMode || null, props.flowShape || null)
      drawError.value = ''
      emitPoints(candidate)
    } catch (err) {
      drawError.value = err.message
    }
  }
  cancelDrag()
  svgRef.value?.releasePointerCapture?.(event.pointerId)
}
</script>

<style scoped>
.srg-card {
  display: flex;
  flex-direction: column;
  height: auto;
  min-height: 0;
  min-width: 0;
  border-radius: 12px;
  border: 1px solid #e5ebf5;
  background: #ffffff;
  overflow: hidden;
}

.srg-card.is-fullscreen {
  width: 100vw;
  height: 100dvh;
  border-radius: 0;
  border: 0;
  background: #0f172a;
}

.srg-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px 12px;
  padding: 9px 14px;
  background: #fcfdff;
  border-bottom: 1px solid #e5ebf5;
  flex-shrink: 0;
}

.srg-toolbar-left,
.srg-toolbar-right,
.srg-tool-group {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px 8px;
  min-width: 0;
}

.srg-stage-title {
  font-size: 13.5px;
  font-weight: 600;
  color: #172b4d;
  white-space: nowrap;
  margin-right: 4px;
}

.srg-tool-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  height: 30px;
  padding: 0 11px;
  border: 1px solid #d5deec;
  border-radius: 8px;
  background: #ffffff;
  color: #334155;
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  white-space: nowrap;
  transition: border-color 0.14s ease, color 0.14s ease, background-color 0.14s ease;
}

.srg-tool-btn:hover:not(:disabled) {
  border-color: #2468f2;
  color: #2468f2;
}

.srg-tool-btn.is-active {
  background: #2468f2;
  border-color: #2468f2;
  color: #ffffff;
}

.srg-tool-btn.is-confirm {
  background: #059669;
  border-color: #059669;
  color: #ffffff;
}

.srg-tool-btn.is-ghost {
  background: #f8fafc;
}

.srg-tool-btn.is-accent {
  border-color: #bfd6ff;
  background: #eff5ff;
  color: #1d4ed8;
}

.srg-tool-btn.is-accent:hover:not(:disabled) {
  background: #dbeafe;
  border-color: #93c5fd;
  color: #1d4ed8;
}

.srg-tool-btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.srg-above-video {
  padding: 7px 14px;
  background: #f8fafd;
  border-bottom: 1px solid #eef2f7;
  flex-shrink: 0;
}

.srg-stage-well {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 0;
  background: #0b1220;
  overflow: hidden;
}

.srg-card.is-fullscreen .srg-stage-well {
  flex: 1;
  min-height: 0;
  padding: 10px 16px;
  background: #0f172a;
}

.srg-stage {
  position: relative;
  width: 100%;
  max-width: calc((min(94vh, 860px) - 202px) * var(--srg-ratio, 1.77778));
  aspect-ratio: var(--srg-ratio, 1.77778);
  border-radius: 0;
  overflow: visible;
  background: #0b1220;
}

.srg-card.has-above-video .srg-stage {
  max-width: calc((min(94vh, 860px) - 246px) * var(--srg-ratio, 1.77778));
}

.srg-card.is-fullscreen .srg-stage {
  width: min(100vw, calc((100dvh - 104px) * var(--srg-ratio, 1.77778)));
  max-width: 100vw;
}

.srg-stage.is-grid-bg {
  background-color: #162033;
  background-image:
    linear-gradient(rgba(148, 163, 184, 0.14) 1px, transparent 1px),
    linear-gradient(90deg, rgba(148, 163, 184, 0.14) 1px, transparent 1px);
  background-size: 32px 32px;
}

.srg-player-layer {
  position: absolute;
  inset: 0;
  border-radius: 0;
  overflow: hidden;
  pointer-events: none;
}

.srg-player-layer.is-interactive {
  pointer-events: auto;
}

.srg-grid-fallback {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  pointer-events: none;
}

.srg-grid-hint {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 8px 14px;
  border-radius: 999px;
  background: rgba(15, 23, 42, 0.62);
  border: 1px solid rgba(148, 163, 184, 0.28);
  color: #cbd5e1;
  font-size: 12.5px;
}

.srg-overlay {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  overflow: visible;
  touch-action: none;
  user-select: none;
}

.srg-overlay.is-drawing {
  cursor: crosshair;
}

.srg-overlay.is-pass-through {
  pointer-events: none;
}

.srg-handle {
  cursor: grab;
}

.srg-handle.is-disabled {
  cursor: default;
}

.srg-overlay :deep(.srg-pt-lbl),
.srg-pt-lbl {
  font-size: 12.5px;
  font-weight: 700;
  fill: #1d4ed8;
  pointer-events: none;
}

.srg-handle circle:nth-of-type(2) {
  filter: drop-shadow(0 1px 2px rgba(15, 23, 42, 0.45));
}

.srg-side-lbl {
  font-size: 24px;
  font-weight: 700;
  fill: #ffffff;
  stroke: #0f172a;
  stroke-width: 3px;
  paint-order: stroke;
  text-anchor: middle;
  pointer-events: none;
}

.srg-edge-tag {
  font-size: 11px;
  font-weight: 600;
  fill: #ffffff;
  pointer-events: none;
}

.srg-coordinates, .srg-coordinates div, .srg-coordinates label {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}
.srg-coordinates { gap: 10px 18px; padding: 8px 12px; font-size: 12px; color: #52637a; }
.srg-coordinates .el-input-number { width: 70px; }
.srg-rule-id { max-width: 170px; text-overflow: ellipsis; white-space: nowrap; overflow: hidden; }
.srg-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 36px;
  padding: 5px 14px;
  background: #fcfdff;
  border-top: 1px solid #e5ebf5;
  flex-shrink: 0;
}

.srg-footer-left {
  display: flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
  font-size: 12px;
  color: #475569;
  font-variant-numeric: tabular-nums;
}

.srg-footer-left.is-error {
  color: #dc2626;
  font-weight: 500;
}

.srg-footer-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.srg-status-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #94a3b8;
  flex-shrink: 0;
}

.srg-status-dot.is-green { background: #16a34a; }
.srg-status-dot.is-blue { background: #2468f2; }
.srg-status-dot.is-amber { background: #d97706; }
.srg-status-dot.is-red { background: #dc2626; }

.srg-footer-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}

@media (max-width: 920px) {
  .srg-stage {
    width: 100%;
  }
}
</style>
