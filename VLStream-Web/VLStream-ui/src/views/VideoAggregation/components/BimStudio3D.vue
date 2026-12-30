<template>
  <div class="bim-studio" :class="'theme-' + stylePreset">
    <input ref="glbInputRef" type="file" accept=".glb,.gltf" style="display:none" @change="handleGlbFileChange" />

    <div class="studio-viewport" v-loading="iotLoading || layoutLoading || starting">
      <div v-show="!showArt" ref="container" class="studio-canvas" :aria-label="$tp(effectiveTemplate.name)" />
      <img v-if="showArt" :key="activeTemplateId" class="inspection-art" :src="artUrl"
        :alt="[$tp(effectiveTemplate.name), $tp(inspection.work), $tp('AI 场景图')].join(' · ')" decoding="async"
        @error="changeCamera('work')" />
      <div v-if="inInspection" class="inspection-views" role="group" :aria-label="$tp('现场视角')">
        <span>{{ $tp(showArt ? 'AI 场景图' : '三维演示') }}</span>
        <button v-for="shot in inspectionCameras" :key="shot.id" type="button"
          :aria-pressed="cameraMode === shot.id" @click="changeCamera(shot.id)">
          {{ $tp(shot.label) }}
        </button>
        <button type="button" @click="changeCamera('overview')">{{ $tp(inspection.back) }}</button>
      </div>

      <div v-if="editMode" class="edit-banner" role="status">
        <span>{{ $tp('拖动点位调整位置，完成后保存') }}</span>
        <button
          type="button"
          class="edit-banner-btn is-primary"
          :disabled="layoutLoading || savingLayout || !hasUnsavedChanges"
          @click="handleSaveLayout"
        >
          {{ savingLayout ? '...' : $tp(hasUnsavedChanges ? '保存点位 *' : '保存点位') }}
        </button>
        <button type="button" class="edit-banner-btn" @click="editMode = false">
          {{ $tp('完成编辑') }}
        </button>
      </div>

      <SceneFloatingTools
        v-model="toolsOpen"
        :title="$tp('BIM 工具栏')"
        :tone="floatingTone"
        :active="active"
        :has-indicator="hasToolIndicator"
        :indicator-tone="indicatorTone"
      >
        <template #header-actions>
          <span class="bim-head-wrap" :class="'theme-' + stylePreset">
            <button
              type="button"
              class="bim-head-icon-btn"
              :title="$tp('刷新设备图谱')"
              :aria-label="$tp('刷新设备图谱')"
              @click="emit('refresh')"
            >
              ↻
            </button>
          </span>
        </template>

        <div class="bim-tools-content" :class="'theme-' + stylePreset">
        <section class="bim-tool-section">
          <div class="bim-tool-label">{{ $tp('场景模板') }}</div>
          <button type="button" class="tpl-picker-btn is-block" @click="openTemplateGallery">
            <i class="tpl-accent-dot" :style="{ background: effectiveTemplate.accent }" />
            <span class="tpl-ind">{{ $tp(effectiveTemplate.industryName) }}</span>
            <span class="tpl-sep">/</span>
            <strong class="tpl-title">{{ $tp(effectiveTemplate.name) }}</strong>
            <span class="tpl-matrix-badge">{{ $tp('152套模板库') }} ▾</span>
          </button>
          <div v-if="templateCustomized" class="bim-pill-wrap">
            <span class="coverage-pill">{{ $tp('已由助手调整') }}</span>
            <button class="action-pill" type="button" :disabled="restoringTemplate" @click="emit('restore-template')">
              {{ $tp('还原初始模板') }}
            </button>
          </div>
          <div class="bim-pill-wrap">
            <span class="coverage-pill" :title="$tp('当前所有设备均已自动或手动落位到建筑内')">
              {{ $tp('已落位') }} <strong>{{ placement.placedCount }}</strong> / {{ filteredDevices.length }}
            </span>
            <button type="button" class="action-pill" :disabled="starting || modelBusy" @click="glbInputRef?.click()">
              {{ $tp('导入 GLB') }}
            </button>
            <button
              v-if="customGlbName"
              type="button"
              class="action-pill"
              :disabled="modelBusy"
              :title="customGlbName"
              @click="clearModel"
            >
              {{ $tp('清除模型') }}
            </button>
          </div>
        </section>

        <section class="bim-tool-section">
          <div class="bim-tool-label">{{ $tp('视觉主题') }}</div>
          <div class="studio-seg bim-pill-wrap" role="group" :aria-label="$tp('视觉主题')">
            <button
              v-for="th in themeOptions"
              :key="th.id"
              type="button"
              class="seg-btn"
              :class="{ 'is-active': stylePreset === th.id }"
              @click="changeTheme(th.id)"
            >
              {{ $tp(th.short) }}
            </button>
          </div>
        </section>

        <section class="bim-tool-section">
          <div class="bim-tool-label">{{ $tp('视角与建筑') }}</div>
          <div class="bim-pill-wrap" role="group" :aria-label="$tp('视角与建筑')">
            <button
              v-for="item in availableCameras"
              :key="item.id"
              type="button"
              class="action-pill"
              :class="{ 'is-primary': cameraMode === item.id }"
              :aria-pressed="cameraMode === item.id"
              @click="changeCamera(item.id)"
            >
              {{ $tp(item.label) }}
            </button>
          </div>
          <div class="bim-pill-wrap" role="group" :aria-label="$tp('镜头与建筑')">
            <button
              type="button"
              class="action-pill"
              :class="{ 'is-primary': !focusedBuilding }"
              :aria-pressed="!focusedBuilding"
              @click="changeCamera('overview')"
            >
              {{ $tp('全部建筑') }}
            </button>
            <button
              v-for="building in buildings.slice(0, 5)"
              :key="building.buildingId"
              type="button"
              class="action-pill"
              :class="{ 'is-primary': focusedBuilding === building.buildingId }"
              :title="building.label"
              :aria-pressed="focusedBuilding === building.buildingId"
              @click="changeCamera(building.buildingId)"
            >
              {{ $tp(building.label) }}
            </button>
          </div>
        </section>

        <section class="bim-tool-section">
          <div class="bim-tool-label">{{ $tp('楼层剖切') }}</div>
          <div class="bim-pill-wrap" role="group" :aria-label="$tp('楼层剖切')">
            <button
              type="button"
              class="action-pill"
              :class="{ 'is-primary': activeFloorIndex === null }"
              :aria-pressed="activeFloorIndex === null"
              @click="selectFloor(null)"
            >
              {{ $tp('全楼总览') }}
            </button>
            <button
              v-for="fl in effectiveTemplate.floors"
              :key="fl.index"
              type="button"
              class="action-pill"
              :class="{ 'is-primary': activeFloorIndex === fl.index }"
              :aria-pressed="activeFloorIndex === fl.index"
              @click="selectFloor(fl.index)"
            >
              {{ $tp(fl.label) }}
            </button>
          </div>
        </section>

        <section class="bim-tool-section">
          <div class="bim-tool-label">{{ $tp('设备筛选') }}</div>
          <div class="studio-seg bim-pill-wrap" role="group" :aria-label="$tp('设备筛选')">
            <button
              v-for="cat in categoryOptions"
              :key="cat.value"
              type="button"
              class="seg-btn"
              :class="{ 'is-active': filterCategory === cat.value }"
              @click="filterCategory = cat.value"
            >
              {{ $tp(cat.label) }}
            </button>
          </div>
        </section>

        <section class="bim-tool-section">
          <div class="bim-tool-label">{{ $tp('点位与操作') }}</div>
          <div class="bim-action-grid">
            <button
              type="button"
              class="action-pill"
              :class="{ 'is-editing': editMode }"
              :aria-pressed="editMode"
              @click="editMode = !editMode"
            >
              {{ $tp(editMode ? '完成编辑' : '点位编辑') }}
            </button>

            <button
              type="button"
              class="action-pill is-primary"
              :disabled="layoutLoading || savingLayout || (!editMode && !hasUnsavedChanges)"
              @click="handleSaveLayout"
            >
              {{ savingLayout ? '...' : $tp(hasUnsavedChanges ? '保存点位 *' : '保存点位') }}
            </button>

            <button
              type="button"
              class="action-pill"
              :disabled="layoutLoading || savingLayout || (!layoutSaved && !Object.keys(pinOverrides).length)"
              @click="handleResetLayout"
            >
              {{ $tp('重置默认') }}
            </button>

            <button type="button" class="action-pill refresh-btn" :title="$tp('刷新设备图谱')" @click="emit('refresh')">
              ↻ {{ $tp('刷新') }}
            </button>
            <slot name="toolbar-extra" />
          </div>
        </section>

        <section class="bim-tool-section">
          <div class="bim-tool-label">{{ $tp('图例') }}</div>
          <div class="bim-panel-legend">
            <span><i class="lg-dot is-video" /> {{ $tp('视频设备') }}</span>
            <span><i class="lg-dot is-iot" /> {{ $tp('IoT 主设备') }}</span>
            <span><i class="lg-dot is-sub" /> {{ $tp('子设备 / 传感器') }}</span>
            <span><i class="lg-line" /> {{ $tp('主从通信链路') }}</span>
          </div>
        </section>
        </div>
      </SceneFloatingTools>

      <Transition name="inspector-fade">
          <aside v-if="inspectedPin" class="bim-inspector-card" :aria-label="inspectedPin.deviceName" @pointerenter="holdInspector" @pointerleave="releaseInspector">
            <div class="insp-head">
              <div class="insp-title">
                <strong>{{ inspectedPin.deviceName }}</strong>
                <code>{{ inspectedPin.deviceId }}</code>
              </div>
              <span class="pro-status-pill" :class="inspectedPin.onlineStatus === 'ONLINE' ? 'is-green' : 'is-gray'">
                {{ $tp(formatOnline(inspectedPin.onlineStatus)) }}
              </span>
            </div>

            <div class="insp-meta">
              <span>{{ $tp(formatCategory(inspectedPin)) }}</span>
              <span>·</span>
              <span>{{ $tp(inspectedPin.zoneLabel || '默认区域') }}</span>
              <span>·</span>
              <span class="insp-mode">{{ $tp(formatPlacementMode(inspectedPin.placementMode)) }}</span>
            </div>

            <div v-if="telemetryEntries(inspectedPin).length" class="insp-telemetry">
              <div v-for="entry in telemetryEntries(inspectedPin)" :key="entry.k" class="insp-kv">
                <span>{{ entry.k }}</span>
                <strong>{{ entry.v }}</strong>
              </div>
            </div>

            <div class="insp-actions">
              <button
                v-if="canOpenVideo(inspectedPin)"
                type="button"
                class="insp-btn is-video"
                @click="triggerVideo(inspectedPin)"
              >
                {{ $tp('观看实时视频') }}
              </button>
              <button
                v-if="!canOpenVideo(inspectedPin) || Boolean(inspectedPin.productId)"
                type="button"
                class="insp-btn is-iot"
                @click="openIotCard(inspectedPin)"
              >
                {{ $tp('物模型控制 / 影子') }}
              </button>
              <button type="button" class="insp-btn" @click="clearInspector">
                {{ $tp('关闭') }}
              </button>
            </div>
          </aside>
        </Transition>
      </div>

    <BimTemplateGalleryDialog v-model="galleryVisible" :active-template-id="activeTemplateId" :theme="stylePreset" @select="handleSelectTemplate" />
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { BIM_TEMPLATES, BIM_THEMES, getBimTemplateById } from '@/utils/bimTemplateCatalog.mjs'
import { getInspection } from '@/utils/bim3d/inspections/catalog.mjs'
import { applyBimTemplatePatch, buildTemplateSnapshot } from '@/utils/bim3d/bimTemplatePatch.mjs'
import { placeDevicesOnBimTemplate } from '@/utils/bimAutoPlacement.mjs'
import { resolveDeviceVisualMeta, resolvePlayableVideoDevice } from '@/utils/unifiedDeviceGraph.mjs'
import { deleteStoredGlb, loadStoredGlb, MAX_GLB_BYTES, saveCustomGlb } from '@/utils/bim3d/glbImporter.js'
import { getBimLayout, resetBimLayout, saveBimLayout } from '@/api/proIot'
import { translatePhrase } from '@/i18n'
import BimTemplateGalleryDialog from './BimTemplateGalleryDialog.vue'
import SceneFloatingTools from './SceneFloatingTools.vue'

const props = defineProps({
  templatePatch: { type: Object, default: null },
  templateCustomized: { type: Boolean, default: false },
  patchRevision: { type: Number, default: 0 },
  restoringTemplate: { type: Boolean, default: false },
  deviceMap: { type: Map, default: () => new Map() }, unifiedGraph: Object, iotLoading: Boolean,
  themeMode: { type: String, default: 'light' }, active: { type: Boolean, default: true }, selected: String,
})
const emit = defineEmits(['select', 'open-iot', 'refresh', 'clear', 'webgl-unavailable', 'template-change', 'restore-template'])
const TEMPLATE_STORAGE_KEY = 'vls.pro.bim.activeTemplateId'
function readStoredTemplateId() {
  try {
    const saved = localStorage.getItem(TEMPLATE_STORAGE_KEY)
    if (saved && BIM_TEMPLATES.some(t => t.id === saved)) return saved
  } catch {
    // ignore storage errors
  }
  return BIM_TEMPLATES[0]?.id || 'smart-park-01'
}

const activeTemplateId = ref(readStoredTemplateId())
const baseTemplate = computed(() => getBimTemplateById(activeTemplateId.value))
const patchedResult = computed(() => applyBimTemplatePatch(baseTemplate.value, props.templatePatch))
const effectiveTemplate = computed(() => patchedResult.value.template)
let manualStylePreset = 'day'
const stylePreset = ref(manualStylePreset)
const activeFloorIndex = ref(null)
const filterCategory = ref('ALL')
const galleryVisible = ref(false)
const editMode = ref(false)
const layoutLoading = ref(false)
const savingLayout = ref(false)
const layoutSaved = ref(false)
const hasUnsavedChanges = ref(false)
const pinOverrides = ref({})
const expandedClusterId = ref(null)
const hoveredPin = ref(null)
const selectedPin = ref(null)
const toolsOpen = ref(false)
const floatingTone = computed(() => (stylePreset.value === 'day' ? 'light' : 'dark'))
const hasToolIndicator = computed(() =>
  props.templateCustomized ||
  editMode.value ||
  hasUnsavedChanges.value ||
  activeFloorIndex.value !== null ||
  filterCategory.value !== 'ALL' ||
  Boolean(customGlbName.value)
)
const indicatorTone = computed(() => (editMode.value || hasUnsavedChanges.value ? 'warn' : 'accent'))
function openTemplateGallery() {
  toolsOpen.value = false
  galleryVisible.value = true
}


const themeOptions = [
  { id: 'day', short: '白昼' },
  { id: 'night', short: '暗夜' },
  { id: 'blueprint', short: '蓝图' }
]

const categoryOptions = [
  { label: '全部', value: 'ALL' },
  { label: '视频', value: 'VIDEO' },
  { label: 'IoT 主设备', value: 'IOT_MAIN' },
  { label: '子设备', value: 'SUB_DEVICE' }
]

const filteredDevices = computed(() => {
  const list = Array.isArray(props.unifiedGraph?.nodes) ? props.unifiedGraph.nodes : []
  const cat = filterCategory.value
  return list
    .filter((d) => d && d.kind !== 'core' && d.kind !== 'hub')
    .map((d) => ({
      ...d,
      playableVideo: Boolean(resolvePlayableVideoDevice(d, props.deviceMap))
    }))
    .filter((d) => {
      const meta = resolveDeviceVisualMeta(d, props.deviceMap)
      if (cat === 'VIDEO') return meta.playableVideo
      if (cat === 'IOT_MAIN') return !meta.playableVideo && !meta.isSubDevice
      if (cat === 'SUB_DEVICE') return meta.isSubDevice
      return true
    })
})


function getTemplateSnapshot({ fresh = false } = {}) {
  return buildTemplateSnapshot(fresh ? baseTemplate.value : effectiveTemplate.value, {
    stylePreset: fresh ? manualStylePreset : stylePreset.value, devices: filteredDevices.value
  })
}
defineExpose({ getTemplateSnapshot })

function announceTemplate() {
  emit('template-change', { templateId: activeTemplateId.value, templateName: baseTemplate.value.name,
    baseTemplate: baseTemplate.value, effectiveTemplate: effectiveTemplate.value })
}

const placement = computed(() => placeDevicesOnBimTemplate({
  template: effectiveTemplate.value,
  devices: filteredDevices.value,
  overrides: pinOverrides.value,
  activeFloorIndex: activeFloorIndex.value,
  expandedClusterId: expandedClusterId.value
}))

const selectedPinId = computed(() => selectedPin.value?.deviceId || props.selected || '')
const inspectedPin = computed(() => hoveredPin.value || null)


let layoutLoadSeq = 0, themeTouchedSeq = -1

async function loadSavedLayout(templateId) {
  if (!templateId) return
  const seq = ++layoutLoadSeq
  layoutLoading.value = true
  try {
    const res = await getBimLayout(templateId)
    if (seq !== layoutLoadSeq) return
    const data = res?.data || {}
    pinOverrides.value = data.pins && typeof data.pins === 'object' ? { ...data.pins } : {}
    layoutSaved.value = Boolean(data.saved)
    hasUnsavedChanges.value = false
    if (data.saved && Object.hasOwn(BIM_THEMES, data.stylePreset) && themeTouchedSeq !== seq) {
      manualStylePreset = data.stylePreset
      stylePreset.value = patchedResult.value.stylePreset || manualStylePreset
    }
  } catch {
    if (seq !== layoutLoadSeq) return
    pinOverrides.value = {}
    layoutSaved.value = false
    hasUnsavedChanges.value = false
  } finally {
    if (seq === layoutLoadSeq) layoutLoading.value = false
  }
}


const container = ref(null), starting = ref(true), buildings = ref([]), cameraMode = ref('overview'), focusedBuilding = ref(null)
const cameras = [{ id: 'overview', label: '全景' }, { id: 'top', label: '俯视' }, { id: 'orbit', label: '环绕' }]
const inspection = computed(() => getInspection(activeTemplateId.value))
const inspectionCameras = computed(() => inspection.value ? [
  { id: 'work', label: inspection.value.work }, { id: 'detail', label: inspection.value.detail }, { id: 'art', label: '写实特写' },
] : [])
const canInspect = ref(false)
const availableCameras = computed(() => canInspect.value && !editMode.value ? [...cameras, inspectionCameras.value[0]] : cameras)
const inInspection = computed(() => inspectionCameras.value.some(shot => shot.id === cameraMode.value))
const showArt = computed(() => inInspection.value && cameraMode.value === 'art')
const artUrl = computed(() => import.meta.env.BASE_URL + 'bim-assets/' + inspection.value.image)
let engine, unmounted = false, hoverTimer
const glbInputRef = ref(null), customGlbName = ref(''), modelBusy = ref(false)
let modelSequence = 0
function currentModel(seq, id) { return !unmounted && seq === modelSequence && id === activeTemplateId.value }
function syncModelControls() {
  customGlbName.value = engine.getCustomGlbName(); buildings.value = engine.getBuildings()
  canInspect.value = engine.canInspect()
  cameraMode.value = 'overview'; focusedBuilding.value = null
}
async function restoreModel(id, seq) {
  try {
    const record = await loadStoredGlb(id)
    if (record && currentModel(seq, id) && await engine.loadCustomGlb(record.buffer, record.fileName) && currentModel(seq, id)) syncModelControls()
  } catch (error) { if (currentModel(seq, id)) ElMessage.warning(translatePhrase('恢复自定义模型失败：{message}', { message: translatePhrase(error.message) })) }
  finally { if (currentModel(seq, id)) modelBusy.value = false }
}
async function handleGlbFileChange(event) {
  const file = event.target.files?.[0]; event.target.value = ''
  if (!file || !engine || modelBusy.value) return
  const id = activeTemplateId.value, seq = ++modelSequence
  modelBusy.value = true
  try {
    if (file.size > MAX_GLB_BYTES) throw new Error('模型文件不能超过 80 MB')
    const buffer = await file.arrayBuffer()
    if (!currentModel(seq, id) || !await engine.loadCustomGlb(buffer, file.name) || !currentModel(seq, id)) return
    syncModelControls()
    try { await saveCustomGlb(id, file.name, buffer) }
    catch (error) { throw new Error(translatePhrase('模型已显示，但未能保存到此浏览器：{message}', { message: translatePhrase(error.message) })) }
    if (currentModel(seq, id)) ElMessage.success(translatePhrase('已导入并保存：{name}', { name: file.name }))
  } catch (error) { if (currentModel(seq, id)) ElMessage.error(translatePhrase(error.message)) }
  finally { if (currentModel(seq, id)) modelBusy.value = false }
}
async function clearModel() {
  if (!engine || modelBusy.value) return
  const id = activeTemplateId.value, seq = ++modelSequence
  modelBusy.value = true
  try {
    await deleteStoredGlb(id)
    if (!currentModel(seq, id)) return
    engine.clearCustomGlb(); syncModelControls(); ElMessage.success(translatePhrase('已恢复原模板模型'))
  } catch (error) { if (currentModel(seq, id)) ElMessage.error(translatePhrase('清除模型失败：{message}', { message: translatePhrase(error.message) })) }
  finally { if (currentModel(seq, id)) modelBusy.value = false }
}
function unavailable(error) {
  if (unmounted) return
  console.warn('[BIM 3D]', error)
  emit('webgl-unavailable')
}
function syncPins() { engine?.setPins({ ...placement.value, selectedId: selectedPinId.value, expandedClusterId: expandedClusterId.value }) }
function mountScene() {
  if (!engine) return
  try {
    engine.loadTemplate(effectiveTemplate.value)
    engine.setTheme(stylePreset.value)
    engine.setActiveLevel(activeFloorIndex.value)
    engine.setEditMode(editMode.value && !savingLayout.value && !layoutLoading.value)
    syncModelControls()
    syncPins()
    modelSequence++
    modelBusy.value = !patchedResult.value.customized
    if (modelBusy.value) void restoreModel(activeTemplateId.value, modelSequence)
    const view = patchedResult.value.view
    const focus = view?.focusEntity && buildings.value.find(item => item.buildingId === view.focusEntity || item.label === view.focusEntity)
    if (focus) changeCamera(focus.buildingId)
    else if (view?.cameraPreset) changeCamera(view.cameraPreset)
  } catch (error) { unavailable(error) }
}
function changeCamera(id) {
  const wasShowingArt = showArt.value
  const inspectionShot = inspectionCameras.value.some(shot => shot.id === id)
  if (inspectionShot) {
    if (!canInspect.value || editMode.value) return
    clearInspector()
  }
  const preset = cameras.some(item => item.id === id) || inspectionShot
  focusedBuilding.value = preset ? null : id; cameraMode.value = preset ? id : null
  if (showArt.value) return
  if (wasShowingArt) {
    nextTick(() => { engine?.resize(); engine?.setCameraPreset(id) })
    return
  }
  engine?.setCameraPreset(id)
}
function holdInspector() { clearTimeout(hoverTimer) }
function releaseInspector() { holdInspector(); hoverTimer = setTimeout(() => { hoveredPin.value = null }, 300) }
function clearInspector() { holdInspector(); selectedPin.value = hoveredPin.value = null; emit('clear') }
watch(activeTemplateId, nextId => {
  stylePreset.value = manualStylePreset
  activeFloorIndex.value = expandedClusterId.value = null
  clearInspector(); editMode.value = false
  pinOverrides.value = {}; hasUnsavedChanges.value = layoutSaved.value = false
  try { localStorage.setItem(TEMPLATE_STORAGE_KEY, nextId) } catch {}
  announceTemplate()
  loadSavedLayout(nextId); mountScene()
  nextTick(() => engine?.resize?.())
}, { flush: 'sync' })
watch([() => props.templatePatch, () => props.patchRevision], ([patch, revision], [previous, previousRevision]) => {
  if (patch?.templateId && patch.templateId !== activeTemplateId.value) return
  if (!patch && previous?.templateId && previous.templateId !== activeTemplateId.value) return
  if (revision !== previousRevision || patch !== previous) {
    const { stylePreset: preset, view } = patchedResult.value
    stylePreset.value = preset || manualStylePreset
    const floor = view?.activeFloorIndex
    activeFloorIndex.value = effectiveTemplate.value.floors.some(item => item.index === floor) ? floor : null
    expandedClusterId.value = null
    clearInspector()
    mountScene()
  }
})
watch(stylePreset, id => engine?.setTheme(id))
watch(activeFloorIndex, index => engine?.setActiveLevel(index))
watch([placement, selectedPinId], syncPins)
watch([editMode, savingLayout, layoutLoading], ([edit, saving, loading]) => {
  if (edit && inInspection.value) changeCamera('overview')
  engine?.setEditMode(edit && !saving && !loading)
})
watch(filterCategory, () => { expandedClusterId.value = null; clearInspector() })
watch(() => props.active, isActive => {
  if (!isActive) return
  nextTick(() => {
    engine?.resize?.()
    requestAnimationFrame(() => engine?.resize?.())
  })
})
function beforeUnload(event) { if (hasUnsavedChanges.value) { event.preventDefault(); event.returnValue = '' } }
onMounted(async () => {
  window.addEventListener('beforeunload', beforeUnload)
  try {
    const { createBimSceneEngine } = await import('@/utils/bim3d/BimSceneEngine.js')
    if (unmounted) return
    engine = createBimSceneEngine({ container: container.value, callbacks: {
      onUnavailable: unavailable, onPinClick: activatePin, onClusterClick: toggleCluster,
      onPinHover(pin) { holdInspector(); if (pin) hoveredPin.value = pin; else releaseInspector() },
      onBuildingClick(id) { focusedBuilding.value = id; cameraMode.value = null },
      inspectionLabel: label => translatePhrase(label),
      onVisit() { clearInspector(); focusedBuilding.value = null; cameraMode.value = 'work' },
      onPinDrag(id, coords) {
        const pin = placement.value.pins.find(item => item.deviceId === id)
        pinOverrides.value = { ...pinOverrides.value, [id]: { ...coords, zoneLabel: String(pin?.zoneLabel || '自定义点位').slice(0, 64) } }
        hasUnsavedChanges.value = true
      },
    } })
    mountScene(); loadSavedLayout(activeTemplateId.value); announceTemplate()
    nextTick(() => engine?.resize?.())
  } catch (error) { unavailable(error) } finally { starting.value = false }
})
onBeforeUnmount(() => {
  unmounted = true; layoutLoadSeq++; holdInspector(); window.removeEventListener('beforeunload', beforeUnload)
  engine?.dispose(); engine = null
})
async function handleSelectTemplate(tpl, previewTheme) {
  if (!tpl?.id || savingLayout.value) return
  if (tpl.id === activeTemplateId.value) {
    if (previewTheme && stylePreset.value !== 'blueprint') changeTheme(previewTheme)
    return
  }
  if (hasUnsavedChanges.value) {
    try { await ElMessageBox.confirm(translatePhrase('当前模板有未保存的修改，仍要切换吗？')) } catch { return }
  }
  manualStylePreset = previewTheme
  activeTemplateId.value = tpl.id
}
function changeTheme(presetId) {
  if (savingLayout.value || stylePreset.value === presetId) return
  themeTouchedSeq = layoutLoadSeq
  manualStylePreset = stylePreset.value = presetId
  hasUnsavedChanges.value = true
}

function selectFloor(idx) {
  clearInspector()
  activeFloorIndex.value = idx
  expandedClusterId.value = null
}


function toggleCluster(clusterId) {
  expandedClusterId.value = expandedClusterId.value === clusterId ? null : clusterId
}

function canOpenVideo(pin) {
  return Boolean(resolvePlayableVideoDevice(pin, props.deviceMap))
}

function triggerVideo(pin) {
  const dev = resolvePlayableVideoDevice(pin, props.deviceMap)
  if (!dev) return
  hoveredPin.value = null
  selectedPin.value = pin
  emit('select', { ...pin, key: pin.deviceId, label: pin.deviceName, deviceId: dev.id || pin.deviceId, videoDevice: dev })
}

function openIotCard(pin) {
  holdInspector()
  hoveredPin.value = null
  selectedPin.value = pin
  emit('open-iot', pin)
}

function activatePin(pin) {
  if (canOpenVideo(pin)) {
    triggerVideo(pin)
    return
  }
  openIotCard(pin)
}


async function handleSaveLayout() {
  if (layoutLoading.value || savingLayout.value) return
  const request = layoutLoadSeq
  savingLayout.value = true
  try {
    const res = await saveBimLayout(activeTemplateId.value, {
      stylePreset: manualStylePreset,
      pins: pinOverrides.value
    })
    if (request !== layoutLoadSeq) return
    const savedData = res?.data || {}
    pinOverrides.value = savedData.pins && typeof savedData.pins === 'object' ? { ...savedData.pins } : { ...pinOverrides.value }
    layoutSaved.value = true
    hasUnsavedChanges.value = false
    editMode.value = false
    ElMessage.success(translatePhrase('BIM 空间点位布局已保存'))
  } catch (err) {
    if (request !== layoutLoadSeq) return
    ElMessage.error(err?.response?.data?.msg || err?.message || translatePhrase('保存 BIM 布局失败'))
  } finally {
    savingLayout.value = false
  }
}

async function handleResetLayout() {
  if (layoutLoading.value || savingLayout.value) return
  const request = layoutLoadSeq
  savingLayout.value = true
  try {
    await resetBimLayout(activeTemplateId.value)
    if (request !== layoutLoadSeq) return
    pinOverrides.value = {}
    layoutSaved.value = false
    hasUnsavedChanges.value = false
    manualStylePreset = 'day'
    stylePreset.value = patchedResult.value.stylePreset || manualStylePreset
    ElMessage.success(translatePhrase('已重置为模板自动落位默认布局'))
  } catch (err) {
    if (request !== layoutLoadSeq) return
    ElMessage.error(err?.response?.data?.msg || err?.message || translatePhrase('重置 BIM 布局失败'))
  } finally {
    savingLayout.value = false
  }
}

function formatOnline(status) {
  if (status === 'ONLINE') return '在线'
  if (status === 'OFFLINE') return '离线'
  return '未知'
}

function formatCategory(pin) {
  return resolveDeviceVisualMeta(pin, props.deviceMap).categoryLabel
}

function formatPlacementMode(mode) {
  if (mode === 'OVERRIDE') return '手动锚定'
  if (mode === 'SEMANTIC') return '语义匹配'
  return '自动落位'
}

function telemetryEntries(pin) {
  const rep = pin?.shadowReported
  if (!rep || typeof rep !== 'object') return []
  return Object.entries(rep)
    .filter(([, val]) => typeof val === 'number' || typeof val === 'boolean' || typeof val === 'string')
    .slice(0, 3)
    .map(([k, val]) => ({ k, v: String(val).slice(0, 18) }))
}
</script>

<style scoped>
/* The header and the tool body are teleported outside the studio. */
.bim-studio,
.bim-head-wrap,
.bim-tools-content {
  --bim-accent: var(--sw-accent, var(--vls-primary, #2278ff));
}

.bim-studio {
  display: flex;
  flex-direction: column;
  flex: 1;
  width: 100%;
  height: 100%;
  min-width: 0;
  min-height: 0;
  position: relative;
}

.bim-head-wrap {
  display: inline-flex;
  align-items: center;
}

.bim-tools-content {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.bim-tool-section {
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.bim-tool-label {
  font-size: 11px;
  font-weight: 650;
  letter-spacing: 0.03em;
  color: #64748b;
}

.theme-night .bim-tool-label,
.theme-blueprint .bim-tool-label {
  color: #94a3b8;
}

.bim-pill-wrap {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}

.bim-action-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.bim-head-icon-btn {
  width: 26px;
  height: 26px;
  padding: 0;
  border-radius: 8px;
  border: 1px solid #cbd5e1;
  background: rgba(255, 255, 255, 0.88);
  color: #1e293b;
  font-size: 13px;
  line-height: 1;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
}

.theme-night .bim-head-icon-btn,
.theme-blueprint .bim-head-icon-btn {
  border-color: rgba(148, 163, 184, 0.3);
  background: rgba(30, 41, 59, 0.85);
  color: #e2e8f0;
}

.bim-head-icon-btn:hover {
  border-color: var(--bim-accent, #2563eb);
  color: var(--bim-accent, #2563eb);
}

.tpl-picker-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-height: 32px;
  padding: 4px 11px;
  border-radius: 10px;
  border: 1px solid #cbd5e1;
  background: #ffffff;
  color: #0f172a;
  font-size: 12px;
  cursor: pointer;
  transition: border-color 0.16s, box-shadow 0.16s;
}

.tpl-picker-btn.is-block {
  width: 100%;
  justify-content: flex-start;
}

.tpl-picker-btn.is-block .tpl-matrix-badge {
  margin-left: auto;
  flex-shrink: 0;
}

.theme-night .tpl-picker-btn,
.theme-blueprint .tpl-picker-btn {
  background: rgba(30, 41, 59, 0.85);
  border-color: rgba(148, 163, 184, 0.3);
  color: #f8fafc;
}

.tpl-picker-btn:hover {
  border-color: var(--bim-accent, #2563eb);
  box-shadow: 0 0 0 2px color-mix(in srgb, var(--bim-accent, #2563eb) 20%, transparent);
}

.tpl-accent-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
}

.tpl-ind {
  font-size: 11px;
  color: #64748b;
}

.theme-night .tpl-ind,
.theme-blueprint .tpl-ind {
  color: #94a3b8;
}

.tpl-sep {
  color: #94a3b8;
}

.tpl-matrix-badge {
  padding: 1px 7px;
  border-radius: 999px;
  font-size: 10.5px;
  font-weight: 600;
  background: color-mix(in srgb, var(--bim-accent, #2563eb) 14%, transparent);
  color: var(--bim-accent, #2563eb);
}

.studio-seg {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  padding: 2px;
  border-radius: 9px;
  background: #f1f5f9;
  border: 1px solid #e2e8f0;
  flex-wrap: wrap;
}

.theme-night .studio-seg,
.theme-blueprint .studio-seg {
  background: rgba(15, 23, 42, 0.72);
  border-color: rgba(148, 163, 184, 0.22);
}

.seg-btn {
  height: 24px;
  padding: 0 9px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: #475569;
  font-size: 11.5px;
  cursor: pointer;
  transition: border-color 0.16s ease, box-shadow 0.16s ease;
}

.theme-night .seg-btn,
.theme-blueprint .seg-btn {
  color: #94a3b8;
}

.studio-seg .seg-btn.is-active {
  background: var(--bim-accent);
  color: #fff;
  font-weight: 650;
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.1);
}

.studio-seg .seg-btn:not(.is-active):hover {
  color: var(--bim-accent);
}

.bim-tools-content button:focus-visible,
.bim-head-icon-btn:focus-visible {
  outline: 2px solid var(--bim-accent);
  outline-offset: 2px;
}

.coverage-pill {
  padding: 3px 9px;
  border-radius: 999px;
  font-size: 11.5px;
  background: rgba(16, 185, 129, 0.12);
  color: #059669;
  border: 1px solid rgba(16, 185, 129, 0.28);
}

.action-pill {
  height: 28px;
  padding: 0 11px;
  border-radius: 8px;
  border: 1px solid #cbd5e1;
  background: #ffffff;
  color: #1e293b;
  font-size: 11.5px;
  font-weight: 600;
  cursor: pointer;
  transition: border-color 0.16s ease, box-shadow 0.16s ease;
}

.theme-night .action-pill,
.theme-blueprint .action-pill {
  background: rgba(30, 41, 59, 0.85);
  border-color: rgba(148, 163, 184, 0.3);
  color: #e2e8f0;
}

.action-pill:enabled:not(.is-primary):not(.is-editing):hover {
  border-color: var(--bim-accent);
  color: var(--bim-accent);
}

.action-pill.is-editing,
.action-pill.is-primary {
  background: var(--bim-accent);
  border-color: var(--bim-accent);
  color: #ffffff;
}

.action-pill:enabled:is(.is-primary, .is-editing):hover {
  background: color-mix(in srgb, var(--bim-accent) 88%, #10377c);
}

.action-pill:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.bim-inspector-card {
  position: absolute;
  left: 16px;
  bottom: 16px;
  z-index: 6;
  width: 310px;
  max-width: calc(100% - 32px);
  padding: 12px 14px;
  border-radius: 14px;
  background: rgba(255, 255, 255, 0.95);
  border: 1px solid #cbd5e1;
  box-shadow: 0 12px 32px rgba(15, 23, 42, 0.18);
  backdrop-filter: blur(12px);
  color: #0f172a;
}

.theme-night .bim-inspector-card,
.theme-blueprint .bim-inspector-card {
  background: rgba(15, 23, 42, 0.92);
  border-color: rgba(148, 163, 184, 0.3);
  color: #f8fafc;
}

.insp-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
}

.insp-head .pro-status-pill {
  white-space: nowrap;
  flex-shrink: 0;
}

.insp-title {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  flex: 1;
}

.insp-title strong {
  font-size: 13.5px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.insp-title code {
  font-size: 10.5px;
  color: #64748b;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.insp-meta {
  display: flex;
  align-items: center;
  gap: 5px;
  flex-wrap: wrap;
  margin-top: 6px;
  font-size: 11px;
  color: #64748b;
}

.insp-mode {
  color: #2563eb;
  font-weight: 600;
}

.insp-telemetry {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  margin-top: 8px;
  padding: 6px 8px;
  border-radius: 8px;
  background: rgba(148, 163, 184, 0.12);
}

.insp-kv {
  display: flex;
  flex-direction: column;
  font-size: 10.5px;
}

.insp-kv span { color: #64748b; }
.insp-kv strong { font-family: Consolas, monospace; font-size: 12px; }

.insp-actions {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
  margin-top: 10px;
}

.insp-btn {
  height: 26px;
  padding: 0 10px;
  border-radius: 7px;
  border: 1px solid #cbd5e1;
  background: transparent;
  color: inherit;
  font-size: 11px;
  font-weight: 600;
  cursor: pointer;
}

.insp-btn.is-video,
.insp-btn.is-iot {
  background: var(--bim-accent);
  border-color: var(--bim-accent);
  color: #fff;
}

.bim-panel-legend {
  display: flex;
  align-items: center;
  gap: 10px 14px;
  flex-wrap: wrap;
  padding: 8px 10px;
  border-radius: 10px;
  background: rgba(241, 245, 249, 0.9);
  border: 1px solid #e2e8f0;
  font-size: 11.5px;
  color: #475569;
}

.theme-night .bim-panel-legend,
.theme-blueprint .bim-panel-legend {
  background: rgba(15, 23, 42, 0.72);
  border-color: rgba(148, 163, 184, 0.22);
  color: #cbd5e1;
}

.bim-panel-legend span {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.lg-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
}

.lg-dot.is-video { background: #06b6d4; }
.lg-dot.is-iot { background: #f59e0b; }
.lg-dot.is-sub { background: #a855f7; border-radius: 3px; }
.lg-line { width: 14px; border-top: 2px dashed #10b981; }

.studio-seg.bim-pill-wrap { flex-wrap: wrap; width: fit-content; max-width: 100%; }
.tpl-title { max-width: 11em; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.tpl-picker-btn,.action-pill { padding-inline: 8px; white-space: nowrap; }
.seg-btn { padding-inline: 7px; white-space: nowrap; }
.studio-viewport { position: relative; isolation: isolate; flex: 1; width: 100%; height: 100%; min-height: 0; overflow: hidden; container-type: inline-size; background: #dbeafe; }
.theme-night .studio-viewport { background: #060b16; }
.theme-blueprint .studio-viewport { background: #0b1f3b; }
.studio-canvas { position: absolute; inset: 0; width: 100%; height: 100%; overflow: hidden; z-index: 0; }
.studio-canvas :deep(canvas) { display: block; }
.studio-canvas :deep(.b3-station) {
  pointer-events: auto; cursor: pointer; padding: 6px 10px; color: #fff; white-space: nowrap;
  border: 1px solid #a9f6df; background: #006c5c; border-radius: 6px;
  box-shadow: 0 2px 12px #041f2d75; font: 600 13px/1.25 system-ui;
}
.studio-canvas :deep(.b3-station)::after {
  content: ''; display: inline-block; width: 6px; height: 6px; margin: 0 2px 1px 8px;
  border: solid currentColor; border-width: 1.5px 1.5px 0 0; transform: rotate(45deg);
}
.studio-canvas :deep(.b3-station:hover) { background: #00816a; }
.inspection-art {
  position: absolute; inset: 0; box-sizing: border-box; width: 100%; height: 100%;
  object-fit: contain; background: #0b1c20; padding: 54px 0 70px;
}
.inspection-views {
  position: absolute; left: 50%; transform: translateX(-50%); bottom: 22px; z-index: 2;
  display: flex; align-items: center; gap: 4px; padding: 5px; border-radius: 10px;
  background: #082333ed; border: 1px solid #c9f0ff47; box-shadow: 0 4px 16px #061a2945;
  white-space: nowrap; color: #f4fbff; max-width: calc(100% - 20px); overflow-x: auto;
}
.inspection-views span { font-size: 12px; color: #b7d0dc; padding: 0 10px 0 8px; border-right: 1px solid #bfdcec52; }
.inspection-views button {
  border: 0; border-radius: 6px; padding: 8px 12px; font: 600 13px/1.3 system-ui;
  cursor: pointer; color: inherit; background: transparent;
}
.inspection-views button:hover { background: #265364; }
.inspection-views button[aria-pressed=true] { background: #90ecce; color: #073832; }
@container (min-width: 900px) {
  .inspection-views { left: 22px; transform: none; }
}
@container (max-width: 520px) {
  .inspection-views { bottom: 78px; flex-wrap: wrap; justify-content: center; width: max-content; }
  .inspection-views span { font-size: 11px; }
  .inspection-views button { padding-inline: 8px; }
}
.edit-banner {
  position: absolute;
  left: 20px;
  top: var(--toolbar-inset, 82px);
  z-index: 4;
  display: inline-flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  max-width: calc(100% - 84px);
  padding: 6px 10px;
  background: #101f32ed;
  color: #eff6ff;
  border: 1px solid #ffffff42;
  border-radius: 14px;
  font-size: 12px;
  pointer-events: auto;
  backdrop-filter: blur(10px);
}
.edit-banner-btn {
  height: 24px;
  padding: 0 9px;
  border-radius: 8px;
  border: 1px solid rgba(148, 163, 184, 0.35);
  background: rgba(30, 41, 59, 0.88);
  color: #f8fafc;
  font-size: 11.5px;
  font-weight: 600;
  cursor: pointer;
}
.edit-banner-btn.is-primary {
  background: var(--bim-accent, #2563eb);
  border-color: var(--bim-accent, #2563eb);
}
.edit-banner-btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}
.bim-inspector-card { bottom: 16px; left: 16px; }
.studio-canvas :deep(.b3-building),.studio-canvas :deep(.b3-pin) { pointer-events: auto; cursor: pointer; color: #f1f5f9; background: #122438ed; border: 1px solid #adc6d6; border-radius: 6px; font: 600 11px/1.2 system-ui; padding: 3px 6px; white-space: nowrap; }
.studio-canvas :deep(.b3-building) {
  display: flex; gap: 6px; align-items: center; min-height: 24px; padding: 4px 8px;
  background: linear-gradient(112deg, #092739f5, #0a2033e8);
  border: 1px solid #c1e1e85c; box-shadow: 0 3px 8px #071c2f38;
  color: #f6fbff; font-size: 12px; border-radius: 5px;
}
.studio-canvas :deep(.b3-building)::before {
  content: ''; width: 5px; height: 5px; border-radius: 50%; background: #83ded7;
}
.studio-canvas :deep(.b3-building:hover),.studio-canvas :deep(.b3-building.is-focused) {
  border-color: #6edbcd; background: #103b47;
}
.studio-canvas :deep(.b3-pin) { touch-action: none; display: grid; place-items: center; min-width: 24px; height: 24px; border-radius: 50%; color: var(--pin-color); border: 2px solid currentColor; padding: 2px; }
.studio-canvas :deep(.b3-pin svg) { width: 15px; height: 15px; fill: none; stroke: currentColor; stroke-width: 1.9; stroke-linecap: round; stroke-linejoin: round; }
.studio-canvas :deep(.b3-sub) { min-width: 22px; height: 22px; border-radius: 6px; }
.studio-canvas :deep(.b3-cluster) { padding-inline: 5px; border-radius: 12px; }
.studio-canvas :deep(.b3-pin.is-selected) { outline: 2px solid white; outline-offset: 2px; min-width: 28px; height: 28px; }
</style>
