<template>
  <div class="topo-root" :class="{ 'is-legacy': useLegacyMode, 'is-dark': themeMode === 'dark' }">
    <!-- Unified All-Device Real-Time Topology Mode -->
    <template v-if="!useLegacyMode">
      <div
        ref="viewportRef"
        v-loading="iotLoading"
        class="topo-viewport"
        @mousedown="startPan"
        @mousemove="onPan"
        @mouseup="endPan"
        @mouseleave="endPan"
        @wheel.prevent="onWheelZoom"
      >
        <!-- Column Layer Guides -->
        <div class="topo-stage-wrap" :style="stageTransformStyle">
          <div class="topo-column-headers">
            <span v-for="(colTitle, idx) in layout.columns" :key="idx" class="topo-col-pill">
              {{ $tp(colTitle) }}
            </span>
          </div>

          <svg
            class="topo-svg"
            :width="layout.width"
            :height="layout.height"
            :viewBox="`0 0 ${layout.width} ${layout.height}`"
          >
            <defs>
              <marker :id="arrowId" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="6" markerHeight="6" orient="auto">
                <path d="M 1 2 L 8 5 L 1 8 z" fill="currentColor" />
              </marker>
            </defs>

            <!-- Edges -->
            <g
              v-for="edge in layout.edges"
              :key="edge.id"
              class="u-edge"
              :class="{
                'is-online': edge.online,
                'is-highlighted': edge.highlighted,
                'is-dimmed': hasSearchHighlight && !edge.highlighted
              }"
            >
              <path :d="edge.path" fill="none" class="u-wire" :marker-end="`url(#${arrowId})`" />
              <path v-if="edge.online" :d="edge.path" fill="none" class="u-pulse" />
            </g>

            <!-- Nodes -->
            <foreignObject
              v-for="node in layout.nodes"
              :key="node.id"
              :x="node.x"
              :y="node.y"
              :width="node.width"
              :height="node.height"
            >
              <div
                xmlns="http://www.w3.org/1999/xhtml"
                class="u-node-card"
                :class="[
                  `kind-${node.kind}`,
                  ...resolveNodeVisualClasses(node),
                  {
                    'is-selected': selected && (selected === node.deviceId || selected === node.id),
                    'is-highlighted': node.highlighted,
                    'is-matched': node.matched,
                    'is-dimmed': hasSearchHighlight && !node.highlighted
                  }
                ]"
                @click.stop="handleNodeClick(node)"
              >
                <div class="u-node-icon">
                  <el-icon :size="18">
                    <component :is="resolveNodeIcon(node)" />
                  </el-icon>
                </div>

                <div class="u-node-body">
                  <div class="u-node-title-row">
                    <strong class="u-node-title" :title="node.deviceName">{{ node.deviceName }}</strong>
                    <span v-if="node.kind === 'device' && node.depth > 1" class="u-depth-chip">
                      L{{ node.depth }}
                    </span>
                  </div>

                  <div class="u-node-sub-row">
                    <template v-if="node.kind === 'device'">
                      <span class="u-status-dot" :class="node.onlineStatus" />
                      <span class="u-status-label">{{ formatNodeStatus(node) }}</span>
                      <span v-if="formatTelemetrySnippet(node)" class="u-telemetry-badge">
                        {{ formatTelemetrySnippet(node) }}
                      </span>
                    </template>
                    <template v-else>
                      <span class="u-hub-sub">{{ node.subtitle }}</span>
                    </template>
                  </div>
                </div>

                <button
                  v-if="node.kind === 'device' && node.subDeviceCount > 0"
                  type="button"
                  class="u-collapse-btn"
                  :title="node.collapsed ? $tp('展开子设备') : $tp('折叠子设备')"
                  @click.stop="toggleCollapse(node.deviceId)"
                >
                  {{ node.collapsed ? `+${node.subDeviceCount}` : `▾ ${node.subDeviceCount}` }}
                </button>
              </div>
            </foreignObject>
          </svg>
        </div>
      </div>

      <SceneFloatingTools
        v-model="toolsOpen"
        :title="$tp('拓扑工具栏')"
        :tone="themeMode === 'dark' ? 'dark' : 'light'"
        :active="active"
        :has-indicator="hasToolIndicator"
        indicator-tone="accent"
      >
        <template #header-actions>
          <span class="topo-head-wrap" :class="{ 'is-dark': themeMode === 'dark' }">
            <button
              type="button"
              class="topo-icon-btn topo-head-refresh"
              :title="$tp('刷新实时图谱')"
              :aria-label="$tp('刷新实时图谱')"
              @click="emit('refresh')"
            >
              ↻
            </button>
          </span>
        </template>

        <div class="topo-tools-content" :class="{ 'is-dark': themeMode === 'dark' }">
        <section class="topo-tool-section">
          <div class="topo-tool-label">{{ $tp('节点概览') }}</div>
          <div class="topo-kpi-chips">
            <span class="topo-kpi-chip">
              <strong>{{ summary.total }}</strong> {{ $tp('全部节点') }}
            </span>
            <span class="topo-kpi-chip is-green">
              <i class="dot" /><strong>{{ summary.online }}</strong> {{ $tp('在线') }}
            </span>
            <span class="topo-kpi-chip is-blue">
              <strong>{{ summary.videoCount }}</strong> {{ $tp('视频主设备') }}
            </span>
            <span class="topo-kpi-chip is-indigo">
              <strong>{{ summary.iotMainCount }}</strong> {{ $tp('IoT 主设备') }}
            </span>
            <span class="topo-kpi-chip is-amber">
              <strong>{{ summary.subDeviceCount }}</strong> {{ $tp('子设备') }}
            </span>
          </div>
        </section>

        <section class="topo-tool-section">
          <div class="topo-tool-label">{{ $tp('搜索链路') }}</div>
          <el-input
            v-model="searchKeyword"
            size="small"
            clearable
            class="topo-search-input"
            :placeholder="$tp('搜索设备突出显示链路')"
          >
            <template #prefix>
              <el-icon><Search /></el-icon>
            </template>
          </el-input>
        </section>

        <section class="topo-tool-section">
          <div class="topo-tool-label">{{ $tp('在线状态') }}</div>
          <div class="topo-seg" role="group" :aria-label="$tp('在线状态')">
            <button
              v-for="opt in onlineOptions"
              :key="opt.value"
              type="button"
              class="topo-seg-btn"
              :class="{ 'is-active': filterOnline === opt.value }"
              :aria-pressed="filterOnline === opt.value"
              @click="filterOnline = opt.value"
            >
              {{ $tp(opt.label) }}
            </button>
          </div>
        </section>

        <section class="topo-tool-section">
          <div class="topo-tool-label">{{ $tp('设备分类') }}</div>
          <div class="topo-filter-group">
            <button
              v-for="cat in categoryOptions"
              :key="cat.value"
              type="button"
              class="topo-pill"
              :class="{ 'is-active': filterCategory === cat.value }"
              :aria-pressed="filterCategory === cat.value"
              @click="filterCategory = cat.value"
            >
              {{ $tp(cat.label) }}
            </button>
          </div>
        </section>

        <section class="topo-tool-section">
          <div class="topo-tool-label">{{ $tp('视图控制') }}</div>
          <div class="topo-view-row">
            <div class="topo-zoom-group">
              <button type="button" class="topo-icon-btn" :title="$tp('缩小')" :aria-label="$tp('缩小')" @click="adjustZoom(-0.15)">−</button>
              <span class="topo-zoom-pct">{{ Math.round(zoom * 100) }}%</span>
              <button type="button" class="topo-icon-btn" :title="$tp('放大')" :aria-label="$tp('放大')" @click="adjustZoom(0.15)">+</button>
              <button type="button" class="topo-icon-btn" :title="$tp('重置视角')" :aria-label="$tp('重置视角')" @click="resetView">⌖</button>
            </div>
            <button
              v-if="collapsedIds.length"
              type="button"
              class="topo-pill"
              @click="collapsedIds = []"
            >
              {{ $tp('展开全部') }}
            </button>
            <button type="button" class="topo-pill" :title="$tp('刷新实时图谱')" @click="emit('refresh')">
              ↻ {{ $tp('刷新') }}
            </button>
          </div>
        </section>
        </div>
      </SceneFloatingTools>
    </template>

    <!-- Legacy AI-Generated Topology View (100% backward compatible with existing tests & scenes) -->
    <div v-else ref="legacyViewport" class="network-scroll" tabindex="0">
      <svg class="network" :viewBox="`0 0 ${legacyGraph.width} ${legacyGraph.height}`" :style="{ '--scene-accent': scene.accent }">
        <defs>
          <marker :id="arrowId" viewBox="0 0 10 10" refX="7" refY="5" markerWidth="6" markerHeight="6" orient="auto">
            <path d="M 1 2 L 8 5 L 1 8 z" fill="var(--wire)" />
          </marker>
        </defs>
        <g v-for="edge in legacyEdges" :key="edge.id" class="connection" :class="{ traced: selected && (edge.from === selected || edge.to === selected) }">
          <path :d="edge.path" fill="none" class="wire" :marker-end="`url(#${arrowId})`" />
          <path :d="edge.path" fill="none" class="signal" pathLength="100" />
        </g>
        <foreignObject v-for="node in legacyGraph.nodes" :key="node.id" :x="node.x" :y="node.y" :width="node.width" :height="node.height">
          <component :is="!sample && deviceMap.has(node.deviceId) ? 'button' : 'div'"
            :type="!sample && deviceMap.has(node.deviceId) ? 'button' : undefined"
            class="equipment" :class="{ selected: selected === node.id, camera: cameraKinds.includes(node.kind) }"
            :aria-label="!sample && deviceMap.has(node.deviceId) ? `${node.label}，${$tp('打开视频画面')}` : undefined"
            @click="selectLegacy(node)">
            <span class="equipment-icon" aria-hidden="true">
              <VideoCamera v-if="node.kind === 'camera' || node.kind === 'dome' || node.kind === 'drone' || node.kind === 'mobile'" />
              <Share v-else-if="node.kind === 'switch'" />
              <Monitor v-else-if="node.kind === 'display'" />
              <Odometer v-else-if="node.kind === 'sensor'" />
              <Connection v-else-if="node.kind === 'cloud'" />
              <Cpu v-else />
            </span>
            <span class="caption">
              <strong>{{ sample ? translatePhrase(node.label) : node.label }}</strong>
              <small v-if="!sample && deviceMap.has(node.deviceId)" class="live"><i :class="deviceMap.get(node.deviceId).status" />{{ statusText(deviceMap.get(node.deviceId).status) }}</small>
              <small v-else>{{ $tp(kinds[node.kind] || '设备') }}</small>
            </span>
          </component>
        </foreignObject>
      </svg>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, useId, watch } from 'vue'
import {
  Connection,
  Cpu,
  Monitor,
  Odometer,
  Search,
  Share,
  SwitchButton,
  VideoCamera
} from '@element-plus/icons-vue'
import { translatePhrase } from '@/i18n'
import { topologyLayout } from '@/utils/videoSquareScenes.mjs'
import SceneFloatingTools from './SceneFloatingTools.vue'

const statusText = status => translatePhrase(status === 'ONLINE' ? '在线' : status === 'OFFLINE' ? '离线' : '未知')
import {
  filterAndHighlightUnifiedGraph,
  layoutUnifiedTopology,
  resolveDeviceVisualMeta,
  resolvePlayableVideoDevice
} from '@/utils/unifiedDeviceGraph.mjs'

defineOptions({ name: 'VideoSquareTopology' })

const props = defineProps({
  scene: { type: Object, default: () => ({ nodes: [], edges: [] }) },
  deviceMap: { type: Map, default: () => new Map() },
  unifiedGraph: { type: Object, default: null },
  iotLoading: { type: Boolean, default: false },
  forceLegacy: { type: Boolean, default: false },
  themeMode: { type: String, default: 'light' },
  active: { type: Boolean, default: true },
  sample: Boolean,
  selected: String
})

const emit = defineEmits(['select', 'open-iot', 'refresh'])

const arrowId = 'square-arrow-' + useId()
const kinds = { camera: '摄像机', dome: '球机', drone: '无人机', mobile: '移动终端', switch: '交换机', server: '服务器', storage: '存储', cloud: '云平台', display: '显示终端', sensor: '传感器' }
const cameraKinds = ['camera', 'dome', 'drone', 'mobile']

const useLegacyMode = computed(() => {
  if (props.sample || props.forceLegacy) return true
  if (props.unifiedGraph && Array.isArray(props.unifiedGraph.nodes)) return false
  return true
})

// Unified real-time topology controls
const viewportRef = ref(null)
const filterCategory = ref('ALL')
const filterOnline = ref('ALL')
const searchKeyword = ref('')
const collapsedIds = ref([])
const zoom = ref(1)
const pan = reactive({ x: 0, y: 0, dragging: false, startX: 0, startY: 0, origX: 0, origY: 0 })
const toolsOpen = ref(false)
const onlineOptions = [
  { label: '全部状态', value: 'ALL' },
  { label: '仅在线', value: 'ONLINE' },
  { label: '仅离线', value: 'OFFLINE' }
]
const hasToolIndicator = computed(() =>
  filterCategory.value !== 'ALL' ||
  filterOnline.value !== 'ALL' ||
  Boolean(searchKeyword.value.trim()) ||
  collapsedIds.value.length > 0 ||
  zoom.value !== 1
)

const categoryOptions = [
  { label: '全部', value: 'ALL' },
  { label: '视频设备', value: 'VIDEO' },
  { label: 'IoT 主设备', value: 'IOT_MAIN' },
  { label: '子设备', value: 'SUB_DEVICE' },
  { label: '传感器', value: 'SENSOR' },
  { label: '开关/控制', value: 'SWITCH' },
  { label: '梯控', value: 'ELEVATOR' }
]

const summary = computed(() => ({
  total: props.unifiedGraph?.summary?.total ?? 0,
  online: props.unifiedGraph?.summary?.online ?? 0,
  videoCount: props.unifiedGraph?.summary?.videoCount ?? 0,
  iotMainCount: props.unifiedGraph?.summary?.iotMainCount ?? 0,
  subDeviceCount: props.unifiedGraph?.summary?.subDeviceCount ?? 0
}))

const filteredUnified = computed(() => filterAndHighlightUnifiedGraph(props.unifiedGraph || { nodes: [], edges: [] }, {
  category: filterCategory.value,
  onlineStatus: filterOnline.value,
  keyword: searchKeyword.value,
  collapsedIds: collapsedIds.value
}))

const hasSearchHighlight = computed(() => filteredUnified.value.highlightedIds.size > 0)

const layout = computed(() => layoutUnifiedTopology(filteredUnified.value))

const stageTransformStyle = computed(() => ({
  transform: `translate(${pan.x}px, ${pan.y}px) scale(${zoom.value})`,
  transformOrigin: '0 0'
}))

function resolveNodeIcon(node) {
  if (node.kind === 'core') return Cpu
  if (node.kind === 'hub') return Connection
  const { iconKind } = resolveDeviceVisualMeta(node, props.deviceMap)
  if (iconKind === 'video') return VideoCamera
  if (iconKind === 'switch') return SwitchButton
  if (iconKind === 'elevator') return Monitor
  if (iconKind === 'sensor') return Odometer
  if (iconKind === 'gateway') return Connection
  return Share
}

function resolveNodeVisualClasses(node) {
  if (!node || node.kind !== 'device') {
    return [`cat-${String(node?.category || 'other').toLowerCase()}`]
  }
  const meta = resolveDeviceVisualMeta(node, props.deviceMap)
  return [`cat-${meta.iconKind}`, meta.isSubDevice ? 'is-sub-node' : ''].filter(Boolean)
}

function formatNodeStatus(node) {
  const statusMap = { ONLINE: '在线', OFFLINE: '离线', UNKNOWN: '未知' }
  const statusTxt = translatePhrase(statusMap[node.onlineStatus] || '未知')
  const proto = node.protocolType || ''
  return proto ? `${statusTxt} · ${proto}` : statusTxt
}

function formatTelemetrySnippet(node) {
  const rep = node.shadowReported
  if (!rep || typeof rep !== 'object') return ''
  if (rep.temperature != null) return `${rep.temperature}°C`
  if (rep.humidity != null) return `${rep.humidity}%RH`
  if (typeof rep.power_switch === 'boolean') return rep.power_switch ? 'ON' : 'OFF'
  if (typeof rep.alarm_state === 'boolean') return rep.alarm_state ? 'ALARM' : 'IDLE'
  const keys = Object.keys(rep)
  if (!keys.length) return ''
  const firstKey = keys[0]
  const val = rep[firstKey]
  if (typeof val === 'number' || typeof val === 'boolean' || typeof val === 'string') {
    return `${firstKey}:${String(val).slice(0, 10)}`
  }
  return ''
}

function toggleCollapse(deviceId) {
  if (!deviceId) return
  collapsedIds.value = collapsedIds.value.includes(deviceId)
    ? collapsedIds.value.filter(id => id !== deviceId)
    : [...collapsedIds.value, deviceId]
}

function handleNodeClick(node) {
  if (!node || node.kind !== 'device') return
  const dev = resolvePlayableVideoDevice(node, props.deviceMap)
  if (dev) {
    emit('select', { ...node, key: node.deviceId, label: node.deviceName, deviceId: dev.id || node.deviceId, videoDevice: dev })
    return
  }
  emit('open-iot', node)
}

function adjustZoom(delta) {
  zoom.value = Math.max(0.45, Math.min(1.85, Math.round((zoom.value + delta) * 100) / 100))
}

function fitView() {
  if (useLegacyMode.value) return
  const el = viewportRef.value
  if (!el) return
  const vw = el.clientWidth
  const vh = el.clientHeight
  if (vw <= 0 || vh <= 0) return

  const style = typeof getComputedStyle === 'function' ? getComputedStyle(el) : null
  const padLeft = parseFloat(style?.paddingLeft || '20') || 20
  const padRight = parseFloat(style?.paddingRight || '20') || 20
  const padTop = parseFloat(style?.paddingTop || '90') || 90
  const padBottom = parseFloat(style?.paddingBottom || '24') || 24
  const availW = Math.max(200, vw - padLeft - padRight - 24)
  const availH = Math.max(160, vh - padTop - padBottom - 24)

  const nodes = layout.value.nodes || []
  let minX = 0
  let minY = 0
  let maxX = layout.value.width || 960
  let maxY = layout.value.height || 360
  if (nodes.length) {
    minX = Infinity
    minY = Infinity
    maxX = -Infinity
    maxY = -Infinity
    for (const node of nodes) {
      minX = Math.min(minX, node.x)
      minY = Math.min(minY, node.y)
      maxX = Math.max(maxX, node.x + node.width)
      maxY = Math.max(maxY, node.y + node.height)
    }
    minY = Math.max(0, minY - 30)
  }

  const headerEl = el.querySelector?.('.topo-column-headers')
  const headerHeight = Math.ceil(headerEl?.offsetHeight || 32)
  const contentW = Math.max(1, maxX - minX)
  const contentH = Math.max(1, (maxY - minY) + headerHeight)
  const scale = Math.max(0.45, Math.min(1.15, Math.min(availW / contentW, availH / contentH)))
  const roundedScale = Math.round(scale * 100) / 100

  zoom.value = roundedScale
  pan.x = Math.round((vw - padLeft - padRight - contentW * roundedScale) / 2 - minX * roundedScale)
  pan.y = Math.round(Math.max(0, (vh - padTop - padBottom - contentH * roundedScale) / 2) - minY * roundedScale)
}

function resetView() {
  fitView()
}

let viewportObserver = null
onMounted(() => {
  nextTick(fitView)
  if (typeof ResizeObserver !== 'undefined' && viewportRef.value) {
    viewportObserver = new ResizeObserver(() => {
      if (props.active && !useLegacyMode.value) fitView()
    })
    viewportObserver.observe(viewportRef.value)
  }
})
onBeforeUnmount(() => {
  viewportObserver?.disconnect()
  viewportObserver = null
})
watch(
  [() => layout.value.width, () => layout.value.height, () => layout.value.nodes.length, () => props.active],
  ([, , , active]) => {
    if (active && !useLegacyMode.value) nextTick(fitView)
  }
)

function startPan(e) {
  if (e.button !== 0 || e.target.closest('.u-node-card')) return
  pan.dragging = true
  pan.startX = e.clientX
  pan.startY = e.clientY
  pan.origX = pan.x
  pan.origY = pan.y
}

function onPan(e) {
  if (!pan.dragging) return
  pan.x = pan.origX + (e.clientX - pan.startX)
  pan.y = pan.origY + (e.clientY - pan.startY)
}

function endPan() {
  pan.dragging = false
}

function onWheelZoom(e) {
  const step = e.deltaY < 0 ? 0.08 : -0.08
  adjustZoom(step)
}

// Legacy AI-scene layout computation
const legacyGraph = computed(() => topologyLayout(props.scene || { nodes: [], edges: [] }))
const legacyEdges = computed(() => (props.scene?.edges || []).map((edge, idx) => ({
  id: `${edge.from}-${edge.to}-${idx}`,
  from: edge.from,
  to: edge.to,
  path: legacyGraph.value.edges[idx] || ''
})))

function selectLegacy(node) {
  if (!props.sample && props.deviceMap.has(node.deviceId)) emit('select', { ...node, key: node.id })
}
</script>

<style scoped>
.topo-root {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-width: 0;
  min-height: 0;
  position: relative;
}

.topo-head-wrap {
  display: inline-flex;
  align-items: center;
}

.topo-tools-content {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.topo-tool-section {
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.topo-tool-label {
  font-size: 11px;
  font-weight: 650;
  letter-spacing: 0.03em;
  color: var(--sw-muted, #5a6a80);
}

.topo-head-refresh {
  border: 1px solid var(--sw-border, #d9e2ee);
  background: var(--sw-surface-2, #f4f7fc);
}

.topo-search-input {
  width: 100%;
}

.is-dark .topo-search-input :deep(.el-input__wrapper) {
  background: rgba(15, 23, 42, 0.72);
  box-shadow: inset 0 0 0 1px rgba(148, 163, 184, 0.28);
}

.is-dark .topo-search-input :deep(.el-input__inner) {
  color: var(--sw-text, #e6eefc);
}

.topo-seg {
  display: inline-flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 2px;
  padding: 2px;
  width: fit-content;
  max-width: 100%;
  border-radius: 9px;
  background: var(--sw-surface-2, #f4f7fc);
  border: 1px solid var(--sw-border, #d9e2ee);
}

.topo-seg-btn {
  height: 24px;
  padding: 0 9px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: var(--sw-muted, #5a6a80);
  font-size: 11.5px;
  cursor: pointer;
  transition: background .16s ease, color .16s ease, box-shadow .16s ease;
}

.topo-seg-btn.is-active {
  background: var(--sw-raised, #ffffff);
  color: var(--sw-accent, #2f6bff);
  font-weight: 650;
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.1);
}

.topo-view-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.topo-kpi-chips {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.topo-kpi-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 3px 9px;
  border-radius: 999px;
  font-size: 11.5px;
  background: var(--sw-surface-2, #f4f7fc);
  border: 1px solid var(--sw-border, #d9e2ee);
  color: var(--sw-muted, #5a6a80);
}

.topo-kpi-chip strong {
  color: var(--sw-text, #13223a);
  font-weight: 700;
}

.topo-kpi-chip.is-green .dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #10b981;
}

.topo-kpi-chip.is-blue strong { color: #2563eb; }
.topo-kpi-chip.is-indigo strong { color: #6366f1; }
.topo-kpi-chip.is-amber strong { color: #d97706; }

.topo-filter-group {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.topo-pill {
  height: 26px;
  padding: 0 10px;
  border-radius: 999px;
  border: 1px solid var(--sw-border, #d9e2ee);
  background: var(--sw-raised, #fff);
  color: var(--sw-muted, #5a6a80);
  font-size: 11.5px;
  cursor: pointer;
  transition: all 0.16s ease;
}

.topo-pill:hover {
  border-color: var(--sw-accent, #2f6bff);
  color: var(--sw-accent, #2f6bff);
}

.topo-pill.is-active {
  background: var(--sw-accent, #2f6bff);
  border-color: var(--sw-accent, #2f6bff);
  color: #fff;
}

.topo-zoom-group {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 6px;
  border-radius: 8px;
  background: var(--sw-surface-2, #f4f7fc);
  border: 1px solid var(--sw-border, #d9e2ee);
}

.topo-icon-btn {
  width: 24px;
  height: 24px;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--sw-text, #13223a);
  font-size: 14px;
  cursor: pointer;
}

.topo-icon-btn:hover {
  background: var(--sw-accent-soft, rgba(47, 107, 255, 0.1));
  color: var(--sw-accent, #2f6bff);
}

.topo-zoom-pct {
  font-size: 11.5px;
  font-variant-numeric: tabular-nums;
  min-width: 38px;
  text-align: center;
  color: var(--sw-muted, #5a6a80);
}

.topo-viewport {
  flex: 1;
  min-width: 0;
  min-height: 0;
  overflow: hidden;
  box-sizing: border-box;
  position: relative;
  background-image: radial-gradient(color-mix(in srgb, var(--sw-muted, #64748b) 20%, transparent) 1px, transparent 1px);
  background-size: 22px 22px;
  cursor: grab;
  padding: calc(var(--toolbar-inset, 82px) + 8px) 20px 24px;
}

.topo-viewport:active {
  cursor: grabbing;
}

.topo-stage-wrap {
  display: inline-block;
  min-width: 100%;
  transition: transform 0.08s ease-out;
}

.topo-column-headers {
  display: flex;
  gap: 110px;
  padding: 0 36px 8px;
  pointer-events: none;
}

.topo-col-pill {
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.04em;
  text-transform: uppercase;
  padding: 3px 12px;
  border-radius: 999px;
  color: var(--sw-muted, #5a6a80);
  background: var(--sw-surface, rgba(255, 255, 255, 0.78));
  border: 1px solid var(--sw-border, #d9e2ee);
}

.topo-svg {
  display: block;
}

.u-edge {
  color: color-mix(in srgb, var(--sw-accent, #2f6bff) 60%, #94a3b8);
  transition: opacity 0.2s ease;
}

.u-wire {
  stroke: currentColor;
  stroke-width: 1.8;
}

.u-edge.is-online {
  color: #10b981;
}

.u-edge.is-highlighted {
  color: var(--sw-accent, #2f6bff);
}

.u-edge.is-highlighted .u-wire {
  stroke-width: 2.8;
}

.u-edge.is-dimmed {
  opacity: 0.22;
}

.u-pulse {
  stroke: #38bdf8;
  stroke-width: 3;
  stroke-linecap: round;
  stroke-dasharray: 5 18;
  animation: u-flow 2.2s linear infinite;
}

@keyframes u-flow {
  from { stroke-dashoffset: 46; }
  to { stroke-dashoffset: 0; }
}

.u-node-card {
  width: 100%;
  height: 100%;
  box-sizing: border-box;
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 8px 10px;
  border-radius: 11px;
  border: 1px solid var(--sw-border, #d9e2ee);
  background: var(--sw-raised, #fff);
  color: var(--sw-text, #13223a);
  box-shadow: 0 4px 14px rgba(15, 23, 42, 0.06);
  cursor: pointer;
  transition: border-color 0.16s, box-shadow 0.16s, opacity 0.2s;
}

.u-node-card.kind-core {
  background: linear-gradient(135deg, #1d4ed8, #0284c7);
  border-color: #2563eb;
  color: #fff;
  cursor: default;
}

.u-node-card.kind-hub {
  background: var(--sw-surface-2, #f4f7fc);
  border-style: dashed;
  cursor: default;
}

.u-node-card.kind-device:hover,
.u-node-card.is-selected {
  border-color: var(--sw-accent, #2f6bff);
  box-shadow: 0 0 0 2px color-mix(in srgb, var(--sw-accent, #2f6bff) 35%, transparent);
}

.u-node-card.is-highlighted {
  border-color: #0ea5e9;
  box-shadow: 0 0 0 2.5px rgba(14, 165, 233, 0.45);
}

.u-node-card.is-dimmed {
  opacity: 0.28;
}

.u-node-icon {
  width: 36px;
  height: 36px;
  border-radius: 9px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  background: var(--sw-accent-soft, rgba(47, 107, 255, 0.1));
  color: var(--sw-accent, #2f6bff);
}

.kind-core .u-node-icon {
  background: rgba(255, 255, 255, 0.18);
  color: #fff;
}

.cat-video .u-node-icon {
  background: rgba(37, 99, 235, 0.12);
  color: #2563eb;
}

.cat-sensor .u-node-icon {
  background: rgba(16, 185, 129, 0.14);
  color: #059669;
}

.cat-switch .u-node-icon {
  background: rgba(245, 158, 11, 0.14);
  color: #d97706;
}

.cat-elevator .u-node-icon {
  background: rgba(139, 92, 246, 0.14);
  color: #7c3aed;
}

.cat-gateway .u-node-icon {
  background: rgba(245, 158, 11, 0.14);
  color: #d97706;
}

.cat-sub .u-node-icon {
  background: rgba(168, 85, 247, 0.14);
  color: #9333ea;
}

.u-node-body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.u-node-title-row {
  display: flex;
  align-items: center;
  gap: 5px;
}

.u-node-title {
  font-size: 12.5px;
  font-weight: 650;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.u-depth-chip {
  font-size: 9.5px;
  font-weight: 700;
  padding: 0 5px;
  border-radius: 999px;
  background: rgba(99, 102, 241, 0.15);
  color: #4f46e5;
  flex-shrink: 0;
}

.u-node-sub-row {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: 11px;
  color: var(--sw-muted, #5a6a80);
  overflow: hidden;
}

.kind-core .u-node-sub-row {
  color: rgba(255, 255, 255, 0.85);
}

.u-status-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #94a3b8;
  flex-shrink: 0;
}

.u-status-dot.ONLINE {
  background: #10b981;
  box-shadow: 0 0 6px #10b981;
}

.u-status-dot.OFFLINE {
  background: #ef4444;
}

.u-status-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.u-telemetry-badge {
  margin-left: auto;
  padding: 0 5px;
  border-radius: 5px;
  font-size: 10px;
  font-family: Consolas, monospace;
  background: rgba(14, 165, 233, 0.14);
  color: #0284c7;
  flex-shrink: 0;
}

.u-hub-sub {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.u-collapse-btn {
  flex-shrink: 0;
  height: 22px;
  padding: 0 6px;
  border-radius: 999px;
  border: 1px solid var(--sw-border, #d9e2ee);
  background: var(--sw-surface-2, #f4f7fc);
  color: var(--sw-text, #13223a);
  font-size: 10.5px;
  cursor: pointer;
}

.u-collapse-btn:hover {
  border-color: var(--sw-accent, #2f6bff);
  color: var(--sw-accent, #2f6bff);
}

/* Legacy AI-scene styles preserved intact */
.network-scroll { --wire: var(--scene-accent, #217cc5); display: flex; flex: 1; align-items: safe center; min-width: 0; min-height: 0; overflow: auto; overscroll-behavior: contain; padding: clamp(3px, 1.2vw, 16px); }
.network-scroll:focus-visible { outline: 2px solid var(--wire); outline-offset: -2px; }
.network { display: block; flex: 1 0 0; width: 100%; align-self: center; margin: auto; }
.wire { stroke: var(--wire); stroke-width: 1.7; }
.signal { stroke: var(--wire); stroke-linecap: round; stroke-width: 3.5; stroke-dasharray: 5 101; opacity: 0; pointer-events: none; }
.connection.traced .wire { stroke-width: 2.6; }
.equipment { display: flex; align-items: center; gap: 9px; width: 100%; height: 100%; padding: 6px 9px; box-sizing: border-box; background: linear-gradient(155deg,#fff 45%,#edf2f6); border: 1px solid #a7b8c6; border-radius: 6px; color: #203746; font: inherit; text-align: start; box-shadow: 0 2px 3px #142f4920; }
button.equipment { cursor: pointer; border-color: color-mix(in srgb, var(--wire) 54%, #9dadba); }
button.equipment:hover, .equipment.selected { border-color: var(--wire); box-shadow: 0 0 0 2px var(--wire); }
button.equipment:focus-visible { outline: 2px solid #172e42; outline-offset: 3px; box-shadow: 0 0 0 3px #fff; }
.equipment-icon { flex: none; width: 49px; height: 48px; display: grid; place-items: center; border-radius: 4px; border: 1px solid #d1dce3; background: linear-gradient(145deg,#fdfefe,#dce6ec); color: #2d455b; }
.caption { display: grid; gap: 5px; min-width: 0; }
.caption strong, .caption small { overflow: hidden; white-space: nowrap; text-overflow: ellipsis; }
.caption strong { font-size: 15px; font-weight: 600; }
.caption small { color: #627887; font-size: 11px; }
.live i { display: inline-block; width: 7px; height: 7px; border-radius: 50%; margin-right: 4px; background: #a3afbc; }
.live i.ONLINE { background: #269e73; } .live i.OFFLINE { background: #c97b69; }
@media (prefers-reduced-motion: no-preference) {
  .signal { animation: carry-signal 1.8s ease-in-out 2; }
  .connection.traced .signal { animation-name: trace-signal; }
  .equipment { transition: border-color .16s, box-shadow .16s; }
}
@keyframes carry-signal { 0% { opacity: 0; stroke-dashoffset: 7; } 12%, 76% { opacity: .85; } 100% { opacity: 0; stroke-dashoffset: -99; } }
@keyframes trace-signal { 0% { opacity: 0; stroke-dashoffset: 7; } 15%, 83% { opacity: 1; } 100% { opacity: 0; stroke-dashoffset: -99; } }
</style>
