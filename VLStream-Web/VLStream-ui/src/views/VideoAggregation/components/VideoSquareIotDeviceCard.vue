<template>
  <Teleport :to="portal">
    <Transition name="vls-iot-card-fade">
      <div
        v-if="modelValue"
        class="vls-iot-card-overlay"
        :data-theme="theme"
        role="dialog"
        aria-modal="true"
        :aria-label="cardAriaLabel"
        @mousedown.self="close"
      >
        <div
          class="vls-iot-card"
          :class="[`is-${viewMode}`, { 'is-dark': theme === 'dark' }]"
          @click.stop
        >
          <header class="vls-iot-card-head" :class="{ 'is-compact': viewMode === 'detail' }">
            <div v-if="viewMode === 'control'" class="vls-iot-card-identity">
              <div class="vls-iot-card-badge" :class="{ 'is-video': isVideoSurface }" aria-hidden="true">
                <Camera v-if="isVideoSurface" :size="18" :stroke-width="1.8" />
                <Cpu v-else :size="18" :stroke-width="1.8" />
              </div>
              <div class="vls-iot-card-titles">
                <div class="vls-iot-card-title-row">
                  <h3 :title="displayTitle">{{ displayTitle }}</h3>
                  <code class="vls-iot-id-chip">{{ activeDeviceId || '-' }}</code>
                  <span class="pro-status-pill vls-iot-pill" :class="statusPillClass">
                    {{ $tp(formatOnlineStatus(effectiveOnlineStatus)) }}
                  </span>
                  <span v-if="effectiveNodeType" class="pro-status-pill is-blue vls-iot-pill">
                    {{ $tp(formatNodeType(effectiveNodeType)) }}
                  </span>
                </div>
                <div class="vls-iot-card-meta">
                  <span>{{ $tp('模型') }}：<strong>{{ device.productKey || node?.productKey || '-' }}</strong></span>
                  <span v-if="parentGatewayId">
                    {{ $tp('所属主设备') }}：
                    <el-button link type="primary" size="small" @click="switchToDevice(parentGatewayId)">
                      {{ parentDevice?.deviceName || parentGatewayId }}
                    </el-button>
                  </span>
                  <span v-if="device.address || node?.address">{{ $tp('位置') }}：{{ device.address || node?.address }}</span>
                </div>
              </div>
            </div>
            <div v-else class="vls-iot-card-identity is-compact">
              <div class="vls-iot-card-badge is-compact" :class="{ 'is-video': isVideoSurface }" aria-hidden="true">
                <Camera v-if="isVideoSurface" :size="16" :stroke-width="1.8" />
                <Cpu v-else :size="16" :stroke-width="1.8" />
              </div>
              <span class="vls-iot-compact-title">{{ $tp('完整设备详情') }}</span>
            </div>

            <div class="vls-iot-card-actions">
              <div class="vls-iot-mode-seg" role="tablist" :aria-label="$tp('视图切换')">
                <button
                  type="button"
                  role="tab"
                  class="vls-iot-seg-btn"
                  :class="{ 'is-active': viewMode === 'control' }"
                  :aria-selected="viewMode === 'control'"
                  @click="viewMode = 'control'"
                >
                  {{ $tp('快捷控制') }}
                </button>
                <button
                  type="button"
                  role="tab"
                  class="vls-iot-seg-btn"
                  :class="{ 'is-active': viewMode === 'detail' }"
                  :aria-selected="viewMode === 'detail'"
                  @click="viewMode = 'detail'"
                >
                  {{ $tp('完整详情') }}
                </button>
              </div>

              <el-button
                v-if="playableVideoDevice"
                class="pro-btn-soft vls-iot-action-btn"
                size="small"
                @click="triggerPlayVideo"
              >
                <Video :size="14" />
                <span>{{ $tp('播放实时视频') }}</span>
              </el-button>

              <el-button
                v-if="viewMode === 'control'"
                class="pro-btn-soft vls-iot-action-btn"
                size="small"
                :loading="loading"
                @click="loadAll"
              >
                <RefreshCw :size="13" :class="{ 'vls-spin': loading }" />
                <span>{{ $tp('刷新') }}</span>
              </el-button>

              <button
                type="button"
                class="vls-iot-close-btn"
                :title="$tp('关闭')"
                :aria-label="$tp('关闭')"
                @click="close"
              >
                <X :size="16" />
              </button>
            </div>
          </header>

          <div v-loading="loading && viewMode === 'control'" class="vls-iot-card-body">
            <template v-if="viewMode === 'control'">
              <div v-if="showNoVideoHint" class="vls-iot-hint-banner" role="status">
                <Info :size="15" />
                <span>{{ $tp('该设备暂未关联可播放的视频流，当前在卡片内展示物模型实时控制。') }}</span>
              </div>

              <el-alert
                v-if="loadError"
                :title="loadError"
                type="error"
                :closable="false"
                show-icon
              />

              <!-- Live Properties & Desired Write -->
              <section class="pro-surface vls-iot-section">
                <div class="vls-iot-section-head">
                  <div class="pro-section-title">{{ $tp('实时属性与状态控制') }}</div>
                  <span class="vls-iot-version-text">
                    {{ $tp('上报') }} v{{ shadow.reportedVersion || 0 }} · {{ $tp('期望') }} v{{ shadow.desiredVersion || 0 }}
                    <span v-if="hasDelta" class="pro-status-pill is-amber vls-iot-delta-pill">{{ $tp('待同步') }}</span>
                  </span>
                </div>

                <div v-if="!tsl.properties?.length" class="vls-iot-empty">{{ $tp('该模型暂未定义物模型属性') }}</div>
                <div v-else class="vls-iot-props-grid">
                  <div v-for="prop in tsl.properties" :key="prop.identifier" class="vls-iot-prop-card">
                    <div class="vls-iot-prop-head">
                      <span class="vls-iot-prop-name" :title="prop.name">{{ prop.name }}</span>
                      <span class="pro-status-pill" :class="prop.accessMode === 'rw' ? 'is-green' : 'is-gray'">
                        {{ $tp(formatAccessMode(prop.accessMode)) }}
                      </span>
                    </div>
                    <div class="vls-iot-prop-val">
                      <span>{{ formatPropValue(prop) }}</span>
                      <span v-if="prop.specs?.unit" class="vls-iot-prop-unit">{{ prop.specs.unit }}</span>
                    </div>
                    <div class="vls-iot-prop-id">
                      <span>{{ prop.identifier }}</span>
                      <span
                        v-if="shadow.delta && Object.prototype.hasOwnProperty.call(shadow.delta, prop.identifier)"
                        class="vls-iot-delta-tag"
                      >
                        {{ $tp('待同步') }}: {{ String(shadow.delta[prop.identifier]) }}
                      </span>
                    </div>

                    <div v-if="prop.accessMode === 'rw'" class="vls-iot-prop-write">
                      <el-switch
                        v-if="prop.dataType === 'BOOL'"
                        v-model="desiredDraft[prop.identifier]"
                        :loading="busyKey === prop.identifier"
                        @change="val => sendDesired(prop, val)"
                      />
                      <div v-else-if="prop.dataType === 'ENUM' && enumOptions(prop).length" class="vls-iot-inline-input">
                        <el-select
                          v-model="desiredDraft[prop.identifier]"
                          size="small"
                          :teleported="!isFullscreenPortal"
                          style="flex: 1"
                        >
                          <el-option v-for="opt in enumOptions(prop)" :key="opt.value" :label="opt.label" :value="opt.value" />
                        </el-select>
                        <el-button
                          class="pro-btn-soft"
                          size="small"
                          :loading="busyKey === prop.identifier"
                          @click="sendDesired(prop, desiredDraft[prop.identifier])"
                        >
                          {{ $tp('下发') }}
                        </el-button>
                      </div>
                      <div v-else class="vls-iot-inline-input">
                        <el-input v-model="desiredDraft[prop.identifier]" size="small" style="flex: 1" />
                        <el-button
                          class="pro-btn-soft"
                          size="small"
                          :loading="busyKey === prop.identifier"
                          @click="sendDesired(prop, desiredDraft[prop.identifier])"
                        >
                          {{ $tp('下发') }}
                        </el-button>
                      </div>
                    </div>
                  </div>
                </div>
              </section>

              <!-- TSL Services -->
              <section class="pro-surface vls-iot-section">
                <div class="vls-iot-section-head">
                  <div class="pro-section-title">{{ $tp('远程指令下发') }}</div>
                </div>
                <div v-if="!tsl.services?.length" class="vls-iot-empty">{{ $tp('该模型未定义控制服务') }}</div>
                <div v-else class="vls-iot-svc-list">
                  <div v-for="svc in tsl.services" :key="svc.identifier" class="vls-iot-svc-item">
                    <div class="vls-iot-svc-info">
                      <div class="vls-iot-svc-title">
                        <strong>{{ svc.name }}</strong>
                        <span class="pro-status-pill is-blue">{{ $tp(formatCallType(svc.callType)) }}</span>
                      </div>
                      <div class="vls-iot-prop-id">{{ svc.identifier }}</div>
                      <div v-if="svc.inputParams?.length" class="vls-iot-svc-params">
                        <div v-for="param in svc.inputParams" :key="param.identifier" class="vls-iot-param-field">
                          <span class="vls-iot-param-label">{{ param.name || param.identifier }}</span>
                          <el-switch
                            v-if="param.dataType === 'BOOL'"
                            v-model="serviceParams[svc.identifier][param.identifier]"
                            size="small"
                          />
                          <el-input
                            v-else
                            v-model="serviceParams[svc.identifier][param.identifier]"
                            size="small"
                            :placeholder="param.identifier"
                            style="width: 130px"
                          />
                        </div>
                      </div>
                    </div>
                    <el-button
                      class="pro-btn-primary"
                      size="small"
                      :loading="busyKey === `svc:${svc.identifier}`"
                      @click="runService(svc)"
                    >
                      {{ $tp('执行') }}
                    </el-button>
                  </div>
                </div>
              </section>

              <!-- Recent Commands -->
              <section class="pro-surface vls-iot-section">
                <div class="vls-iot-section-head">
                  <div class="pro-section-title">{{ $tp('最近下发追踪') }}</div>
                </div>
                <div v-if="!commands.length" class="vls-iot-empty">{{ $tp('暂无指令下发记录') }}</div>
                <el-table v-else :data="commands.slice(0, 6)" class="pro-table" size="small">
                  <el-table-column prop="identifier" :label="$tp('指令/属性')" min-width="115" show-overflow-tooltip />
                  <el-table-column :label="$tp('类型')" width="96">
                    <template #default="{ row }">{{ $tp(formatCommandType(row.commandType)) }}</template>
                  </el-table-column>
                  <el-table-column :label="$tp('状态')" width="130">
                    <template #default="{ row }">
                      <el-tooltip :disabled="!row.errorMessage" :content="row.errorMessage" placement="top">
                        <span class="pro-status-pill" :class="commandPillClass(row.status)">
                          {{ $tp(formatDispatchStatus(row.status)) }}
                        </span>
                      </el-tooltip>
                    </template>
                  </el-table-column>
                  <el-table-column prop="messageId" :label="$tp('流水号')" show-overflow-tooltip />
                </el-table>
              </section>
            </template>

            <div v-else class="vls-iot-detail-wrap">
              <UnifiedDeviceDetailPanel
                mode="modal"
                :allow-navigation="false"
                :can-detach="false"
                :loading="loading"
                :is-video-surface="isVideoSurface"
                :device-id="activeDeviceId"
                :wvp-device="null"
                :runtime-profile="mergedRuntimeProfile"
                :sub-devices="subDevices"
                :parent-device="parentDevice"
                :sibling-sub-devices="siblingSubDevices"
                :now="clockNow"
                :preferred-model-ids="preferredModelIds"
                @refresh="loadAll"
                @select-device="handleSelectDevice"
                @model-bound="handleModelBound"
                @updated="handleDetailUpdated"
              />
            </div>
          </div>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<script setup>
import '@/assets/style/pro-design.scss'
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Camera, Cpu, Info, RefreshCw, Video, X } from 'lucide-vue-next'
import {
  getIotDeviceCommands,
  getIotDeviceRuntimeProfile,
  getIotDeviceShadow,
  invokeIotDeviceService,
  setIotDeviceDesired
} from '@/api/proIot'
import {
  formatAccessMode,
  formatCallType,
  formatCommandType,
  formatDispatchStatus,
  formatNodeType,
  formatOnlineStatus
} from '@/utils/proLabels'
import { translatePhrase as tp } from '@/i18n'
import UnifiedDeviceDetailPanel from '@/components/UnifiedDeviceDetailPanel.vue'

defineOptions({ name: 'VideoSquareIotDeviceCard' })

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  deviceId: { type: String, default: '' },
  node: { type: Object, default: null },
  portal: { type: [String, Object], default: 'body' },
  theme: { type: String, default: 'light' }
})

const emit = defineEmits(['update:modelValue', 'updated', 'play-video'])

const viewMode = ref('control')
const activeDeviceId = ref('')
const loading = ref(false)
const loadError = ref('')
const busyKey = ref('')
const runtimeProfile = ref(null)
const device = ref({})
const tsl = ref({ properties: [], events: [], services: [] })
const shadow = ref({ reported: {}, desired: {}, delta: {} })
const commands = ref([])
const desiredDraft = reactive({})
const serviceParams = reactive({})
const clockNow = ref(Date.now())

let loadSeq = 0
let clockTimer = 0

const isFullscreenPortal = computed(() => props.portal && props.portal !== 'body')
const subDevices = computed(() => (Array.isArray(runtimeProfile.value?.subDevices) ? runtimeProfile.value.subDevices : []))
const parentDevice = computed(() => runtimeProfile.value?.parentDevice || null)
const siblingSubDevices = computed(() => (Array.isArray(runtimeProfile.value?.siblingSubDevices) ? runtimeProfile.value.siblingSubDevices : []))
const parentGatewayId = computed(() => device.value?.parentGatewayDeviceId || parentDevice.value?.deviceId || '')
const preferredModelIds = computed(() => {
  const list = runtimeProfile.value?.blueprintSubModels
  if (!Array.isArray(list)) return []
  return list.map(item => item?.subProductId || item?.subProduct?.id).filter(Boolean)
})
const traitCodes = computed(() => (Array.isArray(runtimeProfile.value?.traitCodes) ? runtimeProfile.value.traitCodes : []))
const isVideoSurface = computed(() => {
  if (traitCodes.value.includes('video_stream')) return true
  if (props.node?.deviceId === activeDeviceId.value && props.node?.isVideoDevice) return true
  return false
})
const playableVideoDevice = computed(() => {
  if (props.node?.deviceId === activeDeviceId.value && props.node?.videoDevice) {
    return props.node.videoDevice
  }
  return null
})
const showNoVideoHint = computed(() => isVideoSurface.value && !playableVideoDevice.value)
const displayTitle = computed(() => device.value?.deviceName || (props.node?.deviceId === activeDeviceId.value ? props.node?.deviceName : '') || activeDeviceId.value || '-')
const effectiveOnlineStatus = computed(() => device.value?.onlineStatus || (props.node?.deviceId === activeDeviceId.value ? props.node?.onlineStatus : '') || 'UNKNOWN')
const effectiveNodeType = computed(() => device.value?.nodeType || (props.node?.deviceId === activeDeviceId.value ? props.node?.nodeType : '') || '')
const cardAriaLabel = computed(() => `${tp('设备详情')} · ${displayTitle.value}`)

const statusPillClass = computed(() => {
  if (effectiveOnlineStatus.value === 'ONLINE') return 'is-green'
  if (effectiveOnlineStatus.value === 'OFFLINE') return 'is-gray'
  return 'is-amber'
})

const hasDelta = computed(() => Object.keys(shadow.value?.delta || {}).length > 0)

const mergedRuntimeProfile = computed(() => {
  const base = runtimeProfile.value && typeof runtimeProfile.value === 'object'
    ? runtimeProfile.value
    : { bound: false, deviceId: activeDeviceId.value }
  return {
    ...base,
    shadow: shadow.value || base.shadow || { reported: {}, desired: {}, delta: {} },
    commands: commands.value.length ? commands.value : (base.commands || [])
  }
})

function hasVisibleInnerOverlay() {
  if (typeof document === 'undefined') return false
  const overlays = document.querySelectorAll('.el-overlay-dialog, .el-select__popper, .el-popper')
  for (const el of overlays) {
    const style = window.getComputedStyle(el)
    if (style.display !== 'none' && style.visibility !== 'hidden') {
      const container = el.closest('.el-overlay') || el
      const containerStyle = window.getComputedStyle(container)
      if (containerStyle.display !== 'none' && containerStyle.visibility !== 'hidden') {
        return true
      }
    }
  }
  return false
}

function handleKeydown(event) {
  if (!props.modelValue || event.key !== 'Escape' || event.isComposing) return
  if (hasVisibleInnerOverlay()) return
  event.preventDefault()
  event.stopPropagation()
  close()
}

function startClock() {
  stopClock()
  clockNow.value = Date.now()
  clockTimer = window.setInterval(() => {
    clockNow.value = Date.now()
  }, 30000)
}

function stopClock() {
  if (clockTimer) {
    window.clearInterval(clockTimer)
    clockTimer = 0
  }
}

watch(
  () => [props.modelValue, props.deviceId],
  ([open, nextId]) => {
    if (open) {
      viewMode.value = 'control'
      if (nextId) {
        activeDeviceId.value = String(nextId)
        void loadAll()
      }
      startClock()
      window.addEventListener('keydown', handleKeydown, true)
    } else {
      loadSeq++
      loading.value = false
      loadError.value = ''
      stopClock()
      window.removeEventListener('keydown', handleKeydown, true)
    }
  },
  { immediate: true }
)

onBeforeUnmount(() => {
  loadSeq++
  stopClock()
  window.removeEventListener('keydown', handleKeydown, true)
})

function close() {
  emit('update:modelValue', false)
}

function triggerPlayVideo() {
  const dev = playableVideoDevice.value
  if (!dev) return
  close()
  emit('play-video', {
    ...(props.node || {}),
    key: activeDeviceId.value,
    label: displayTitle.value,
    deviceId: dev.id || activeDeviceId.value,
    videoDevice: dev
  })
}

function switchToDevice(nextId) {
  const cleanId = String(nextId || '').trim()
  if (!cleanId || cleanId === activeDeviceId.value) return
  activeDeviceId.value = cleanId
  void loadAll()
}

function handleSelectDevice(targetId) {
  const cleanId = String(targetId || '').trim()
  if (!cleanId) {
    if (parentGatewayId.value) switchToDevice(parentGatewayId.value)
    return
  }
  switchToDevice(cleanId)
}

function handleModelBound(updatedProfile) {
  if (updatedProfile) {
    runtimeProfile.value = updatedProfile
    device.value = updatedProfile.device || {}
    tsl.value = updatedProfile.tsl || { properties: [], events: [], services: [] }
  }
  void loadAll()
  emit('updated', activeDeviceId.value)
}

function handleDetailUpdated() {
  void loadAll()
  emit('updated', activeDeviceId.value)
}

function enumOptions(prop) {
  const map = prop?.specs?.enumMap
  if (!map || typeof map !== 'object') return []
  return Object.entries(map).map(([value, label]) => ({ value, label: `${label} (${value})` }))
}

function formatPropValue(prop) {
  const raw = shadow.value?.reported?.[prop.identifier]
  if (raw === undefined || raw === null || raw === '') return '-'
  if (prop.dataType === 'BOOL') return raw === true || raw === 'true' || raw === 1 ? tp('开启') : tp('关闭')
  if (prop.dataType === 'ENUM' && prop.specs?.enumMap?.[String(raw)]) {
    return `${prop.specs.enumMap[String(raw)]} (${raw})`
  }
  if (typeof raw === 'object') return JSON.stringify(raw)
  return String(raw)
}

function syncServiceInputs() {
  for (const key of Object.keys(serviceParams)) {
    delete serviceParams[key]
  }
  for (const svc of tsl.value?.services || []) {
    const bucket = {}
    for (const param of svc.inputParams || []) {
      bucket[param.identifier] = param.dataType === 'BOOL' ? false : ''
    }
    serviceParams[svc.identifier] = bucket
  }
}

function syncDesiredDrafts() {
  for (const key of Object.keys(desiredDraft)) {
    delete desiredDraft[key]
  }
  for (const prop of tsl.value.properties || []) {
    const val = shadow.value?.desired?.[prop.identifier] ?? shadow.value?.reported?.[prop.identifier]
    desiredDraft[prop.identifier] = prop.dataType === 'BOOL' ? Boolean(val) : (val ?? '')
  }
}

function commandPillClass(status) {
  const s = String(status || '').toUpperCase()
  if (s === 'FAILED' || s === 'TIMEOUT') return 'is-red'
  if (s === 'PENDING' || s === 'UNKNOWN') return 'is-amber'
  return 'is-green'
}

async function loadAll() {
  const targetId = activeDeviceId.value
  if (!targetId) return
  const seq = ++loadSeq
  loading.value = true
  loadError.value = ''
  try {
    const [profileRes, shadowRes, cmdRes] = await Promise.allSettled([
      getIotDeviceRuntimeProfile(targetId),
      getIotDeviceShadow(targetId),
      getIotDeviceCommands(targetId)
    ])
    if (seq !== loadSeq) return
    if (profileRes.status === 'fulfilled' && profileRes.value?.data) {
      runtimeProfile.value = profileRes.value.data
      device.value = profileRes.value.data.device || {}
      tsl.value = profileRes.value.data.tsl || { properties: [], events: [], services: [] }
    } else {
      throw (profileRes.status === 'rejected' ? profileRes.reason : new Error(tp('设备物模型加载失败')))
    }
    if (shadowRes.status === 'fulfilled') {
      shadow.value = shadowRes.value?.data || { reported: {}, desired: {}, delta: {} }
    } else if (profileRes.value?.data?.shadow) {
      shadow.value = profileRes.value.data.shadow
    }
    if (cmdRes.status === 'fulfilled') {
      commands.value = Array.isArray(cmdRes.value?.data) ? cmdRes.value.data : []
    } else {
      commands.value = Array.isArray(profileRes.value?.data?.commands) ? profileRes.value.data.commands : []
    }
    syncDesiredDrafts()
    syncServiceInputs()
  } catch (err) {
    if (seq !== loadSeq) return
    loadError.value = err?.response?.data?.msg || err?.message || tp('设备物模型加载失败')
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

function coerceByDataType(dataType, rawVal) {
  if (dataType === 'BOOL') return Boolean(rawVal)
  if (dataType === 'INT') {
    const n = Number.parseInt(String(rawVal), 10)
    return Number.isNaN(n) ? rawVal : n
  }
  if (['DOUBLE', 'FLOAT', 'NUMERIC'].includes(String(dataType || '').toUpperCase())) {
    const n = Number(rawVal)
    return Number.isNaN(n) ? rawVal : n
  }
  return rawVal
}

async function sendDesired(prop, val) {
  const prevVal = desiredDraft[prop.identifier]
  busyKey.value = prop.identifier
  try {
    const coerced = coerceByDataType(prop.dataType, val)
    const res = await setIotDeviceDesired(activeDeviceId.value, { [prop.identifier]: coerced })
    const status = String(res?.data?.status || '').toUpperCase()
    if (status === 'PENDING') {
      ElMessage.warning(res?.data?.errorMessage || tp('设备当前离线，期望值已暂存待同步'))
    } else if (status === 'UNKNOWN') {
      ElMessage.warning(res?.data?.errorMessage || tp('指令结果未确认，请回读核实'))
    } else {
      ElMessage.success(`${tp('已下发期望属性')} ${prop.name || prop.identifier}`)
    }
    await loadAll()
    emit('updated', activeDeviceId.value)
  } catch (err) {
    if (prop.dataType === 'BOOL') desiredDraft[prop.identifier] = !val
    else desiredDraft[prop.identifier] = prevVal
    ElMessage.error(err?.response?.data?.msg || err?.message || tp('下发期望值失败'))
  } finally {
    busyKey.value = ''
  }
}

async function runService(svc) {
  busyKey.value = `svc:${svc.identifier}`
  try {
    const params = {}
    const draft = serviceParams[svc.identifier] || {}
    for (const p of svc.inputParams || []) {
      const val = draft[p.identifier]
      if (val !== '' && val !== undefined) {
        params[p.identifier] = coerceByDataType(p.dataType, val)
      }
    }
    const res = await invokeIotDeviceService(activeDeviceId.value, svc.identifier, params)
    const status = String(res?.data?.status || '').toUpperCase()
    if (status === 'PENDING') {
      ElMessage.warning(res?.data?.errorMessage || tp('设备当前离线，服务指令已暂存待同步'))
    } else {
      ElMessage.success(`${tp('服务指令已下发')}: ${svc.name || svc.identifier}`)
    }
    await loadAll()
    emit('updated', activeDeviceId.value)
  } catch (err) {
    ElMessage.error(err?.response?.data?.msg || err?.message || tp('指令下发失败'))
  } finally {
    busyKey.value = ''
  }
}
</script>

<style scoped lang="scss">
.vls-iot-card-overlay {
  position: fixed;
  inset: 0;
  z-index: 1960;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 16px;
  box-sizing: border-box;
  background: rgba(15, 23, 42, 0.36);
  backdrop-filter: blur(4px);
}

.vls-iot-card-overlay[data-theme='dark'] {
  background: rgba(3, 7, 18, 0.56);
}

.vls-iot-card {
  width: min(720px, calc(100vw - 32px));
  max-height: min(82vh, 760px);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  border-radius: 14px;
  background: #f4f6fa;
  border: 1px solid rgba(255, 255, 255, 0.85);
  box-shadow:
    0 24px 64px -16px rgba(15, 23, 42, 0.32),
    0 4px 18px rgba(15, 23, 42, 0.1),
    0 0 0 1px rgba(15, 23, 42, 0.08);
}

.vls-iot-card.is-detail {
  width: min(1100px, calc(100vw - 32px));
  max-height: min(88vh, 840px);
}

.vls-iot-card-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  padding: 14px 18px;
  background: #ffffff;
  border-bottom: 1px solid #e5e8ef;
  flex-shrink: 0;
}

.vls-iot-card-head.is-compact {
  align-items: center;
  padding: 10px 18px;
}

.vls-iot-card-identity {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  min-width: 0;
  flex: 1;
}

.vls-iot-card-identity.is-compact {
  align-items: center;
  gap: 10px;
}

.vls-iot-card-badge {
  width: 36px;
  height: 36px;
  border-radius: 10px;
  display: grid;
  place-items: center;
  flex-shrink: 0;
  background: #eef4ff;
  color: #2468f2;
  border: 1px solid #dbe7ff;
}

.vls-iot-card-badge.is-compact {
  width: 28px;
  height: 28px;
  border-radius: 8px;
}

.vls-iot-compact-title {
  font-size: 14px;
  font-weight: 600;
  color: #1f2329;
  white-space: nowrap;
}

.vls-iot-pill {
  white-space: nowrap;
  flex-shrink: 0;
}

.vls-iot-card-badge.is-video {
  background: #ecfeff;
  color: #0891b2;
  border-color: #cffafe;
}

.vls-iot-card-titles {
  min-width: 0;
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.vls-iot-card-title-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;

  h3 {
    margin: 0;
    font-size: 16px;
    font-weight: 600;
    color: #1f2329;
    line-height: 1.3;
    max-width: 280px;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
}

.vls-iot-id-chip {
  font-size: 11.5px;
  color: #4e5969;
  background: #f2f3f5;
  padding: 2px 8px;
  border-radius: 6px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
}

.vls-iot-card-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px 14px;
  font-size: 12.5px;
  color: #646a73;

  strong {
    color: #1f2329;
    font-weight: 600;
  }
}

.vls-iot-card-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
  flex-shrink: 0;
}

.vls-iot-mode-seg {
  display: inline-flex;
  align-items: center;
  padding: 2px;
  border-radius: 9px;
  background: #f2f4f8;
  border: 1px solid #e2e8f0;
}

.vls-iot-seg-btn {
  height: 26px;
  padding: 0 11px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: #475569;
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
  white-space: nowrap;
  transition: background 0.15s ease, color 0.15s ease, box-shadow 0.15s ease;
}

.vls-iot-seg-btn.is-active {
  background: #ffffff;
  color: #2468f2;
  font-weight: 600;
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.1);
}

.vls-iot-action-btn.el-button {
  height: 30px;
  padding: 0 12px;
  font-size: 12.5px;
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.vls-iot-close-btn {
  width: 30px;
  height: 30px;
  border-radius: 8px;
  border: 1px solid transparent;
  background: transparent;
  color: #64748b;
  display: inline-grid;
  place-items: center;
  cursor: pointer;
  transition: background 0.15s ease, color 0.15s ease;

  &:hover {
    background: #f1f5f9;
    color: #0f172a;
  }
}

.vls-iot-card-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 14px 18px 18px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.vls-iot-hint-banner {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 9px 12px;
  border-radius: 10px;
  font-size: 12.5px;
  color: #1e40af;
  background: #eff6ff;
  border: 1px solid #dbeafe;
  flex-shrink: 0;
}

.vls-iot-section {
  padding: 14px 16px;
}

.vls-iot-section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.vls-iot-version-text {
  font-size: 12px;
  color: #646a73;
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.vls-iot-delta-pill {
  vertical-align: middle;
}

.vls-iot-empty {
  text-align: center;
  color: #8f959e;
  font-size: 13px;
  padding: 16px 0;
}

.vls-iot-props-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 10px;
}

.vls-iot-prop-card {
  border: 1px solid #e5e8ef;
  border-radius: 10px;
  padding: 12px;
  background: #fafbfc;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.vls-iot-prop-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.vls-iot-prop-name {
  font-size: 13px;
  font-weight: 600;
  color: #1f2329;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.vls-iot-prop-val {
  font-size: 19px;
  font-weight: 700;
  color: #165dff;
  word-break: break-all;
}

.vls-iot-prop-unit {
  font-size: 12px;
  font-weight: 500;
  color: #646a73;
  margin-left: 4px;
}

.vls-iot-prop-id {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 11.5px;
  color: #8f959e;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
}

.vls-iot-delta-tag {
  color: #d97706;
  font-family: inherit;
}

.vls-iot-prop-write {
  margin-top: 4px;
  padding-top: 8px;
  border-top: 1px dashed #e2e6ee;
}

.vls-iot-inline-input {
  display: flex;
  align-items: center;
  gap: 6px;
}

.vls-iot-svc-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.vls-iot-svc-item {
  border: 1px solid #e5e8ef;
  border-radius: 10px;
  padding: 12px 14px;
  background: #fafbfc;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.vls-iot-svc-info {
  flex: 1;
  min-width: 0;
}

.vls-iot-svc-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13.5px;
  color: #1f2329;
}

.vls-iot-svc-params {
  margin-top: 8px;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.vls-iot-param-field {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: #4e5969;
}

.vls-iot-detail-wrap {
  min-width: 0;
}

.vls-spin {
  animation: vls-iot-spin 0.9s linear infinite;
}

@keyframes vls-iot-spin {
  from { transform: rotate(0deg); }
  to { transform: rotate(360deg); }
}

.vls-iot-card-fade-enter-active,
.vls-iot-card-fade-leave-active {
  transition: opacity 0.18s ease;
}

.vls-iot-card-fade-enter-active .vls-iot-card,
.vls-iot-card-fade-leave-active .vls-iot-card {
  transition: transform 0.2s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.18s ease;
}

.vls-iot-card-fade-enter-from,
.vls-iot-card-fade-leave-to {
  opacity: 0;
}

.vls-iot-card-fade-enter-from .vls-iot-card,
.vls-iot-card-fade-leave-to .vls-iot-card {
  transform: translateY(10px) scale(0.985);
  opacity: 0;
}

@media (max-width: 760px) {
  .vls-iot-card-head {
    flex-direction: column;
    align-items: stretch;
  }

  .vls-iot-card-actions {
    justify-content: space-between;
  }
}
</style>
