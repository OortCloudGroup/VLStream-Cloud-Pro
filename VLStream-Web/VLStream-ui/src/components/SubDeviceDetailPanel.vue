<template>
  <div class="subdev-detail-panel">
    <!-- Multi-sub-device switcher bar (only shown when > 1 sub-device attached) -->
    <div v-if="subDevices.length > 1" class="subdev-switcher" role="tablist">
      <button
        v-for="item in subDevices"
        :key="item.deviceId"
        type="button"
        role="tab"
        :aria-selected="activeSubId === item.deviceId"
        class="subdev-pill"
        :class="{ 'is-active': activeSubId === item.deviceId }"
        @click="selectSubDevice(item.deviceId)"
      >
        <span class="subdev-dot" :class="statusClass(item.onlineStatus)" aria-hidden="true" />
        <span class="subdev-pill-name">{{ item.deviceName || item.deviceId }}</span>
        <el-tag size="small" effect="plain" class="subdev-pill-tag">
          {{ $tp(formatNodeType(item.nodeType || 'SUB_DEVICE')) }}
        </el-tag>
      </button>
    </div>

    <div v-if="!activeSubId" class="subdev-empty">
      <el-empty :description="$tp('暂无子设备')" />
    </div>

    <div v-else v-loading="loading" class="subdev-body">
      <!-- Clean summary action header -->
      <div class="subdev-head-bar">
        <div class="subdev-head-left">
          <span class="subdev-dot" :class="statusClass(mergedDevice.onlineStatus)" aria-hidden="true" />
          <strong class="subdev-title">{{ mergedDevice.deviceName || activeSubId }}</strong>
          <el-tag
            size="small"
            :type="mergedDevice.onlineStatus === 'ONLINE' ? 'success' : (mergedDevice.onlineStatus === 'OFFLINE' ? 'info' : 'warning')"
            effect="light"
          >
            {{ $tp(formatOnlineStatus(mergedDevice.onlineStatus)) }}
          </el-tag>
        </div>
        <div class="subdev-head-actions">
          <el-button size="small" :loading="loading" @click="loadActiveSubDevice(true)">
            {{ $tp('刷新') }}
          </el-button>
          <el-button type="primary" link size="small" @click="openFullDetail">
            {{ $tp('完整页面') }}
          </el-button>
          <el-button
            v-hasPermi="['vls:iot:device:edit', 'vls:iot:product:edit']"
            type="danger"
            link
            size="small"
            :loading="detaching"
            @click="handleDetach"
          >
            {{ $tp('解绑') }}
          </el-button>
        </div>
      </div>

      <!-- Device Basic Info matching VlstreamMqttDevice el-descriptions style -->
      <el-descriptions :column="2" border>
        <el-descriptions-item :label="$tp('设备名称')">
          {{ mergedDevice.deviceName || '-' }}
        </el-descriptions-item>
        <el-descriptions-item :label="$tp('设备 ID')">
          {{ activeSubId }}
        </el-descriptions-item>
        <el-descriptions-item :label="$tp('所属物模型')">
          {{ mergedDevice.productName || mergedDevice.productKey || '-' }}
        </el-descriptions-item>
        <el-descriptions-item :label="$tp('在线状态')">
          {{ $tp(formatOnlineStatus(mergedDevice.onlineStatus)) }}
        </el-descriptions-item>
        <el-descriptions-item :label="$tp('节点类型')">
          {{ $tp(formatNodeType(mergedDevice.nodeType || 'SUB_DEVICE')) }}
        </el-descriptions-item>
        <el-descriptions-item :label="$tp('接入协议')">
          {{ $tp(formatProtocol(mergedDevice.protocolType)) }}
        </el-descriptions-item>
        <el-descriptions-item :label="$tp('所属主设备')">
          {{ mergedDevice.parentGatewayDeviceId || mergedDevice.parentDeviceId || parentDeviceId || '-' }}
        </el-descriptions-item>
        <el-descriptions-item :label="$tp('安装位置')">
          {{ mergedDevice.address || '-' }}
        </el-descriptions-item>
        <el-descriptions-item :label="$tp('最近心跳')">
          {{ formatDeviceTime(mergedDevice.lastHeartbeatAt) }}
        </el-descriptions-item>
        <el-descriptions-item :label="$tp('最后更新时间')">
          {{ formatDeviceTime(mergedDevice.updateTime) }}
        </el-descriptions-item>
      </el-descriptions>

      <CameraObservations v-if="observationProfile?.observations && observationProfile.deviceId === activeSubId"
        :key="activeSubId" :profile="observationProfile" />
      <!-- Live TSL Properties & Shadow Desired Write -->
      <div v-if="!observationProfile?.observations || liveProperties.length" class="subdev-section">
        <div class="subdev-section-head">
          <h4>{{ $tp('实时属性与状态控制') }}</h4>
          <div class="subdev-shadow-meta">
            <span>{{ $tp('上报') }} v{{ shadow.reportedVersion || 0 }} · {{ $tp('期望') }} v{{ shadow.desiredVersion || 0 }}</span>
            <el-tag v-if="hasDelta" size="small" type="warning" effect="light">{{ $tp('待同步') }}</el-tag>
          </div>
        </div>

        <div v-if="liveProperties.length" class="subdev-props-grid">
          <div v-for="prop in liveProperties" :key="prop.identifier" class="subdev-prop-card">
            <div class="subdev-prop-top">
              <span class="subdev-prop-name" :title="prop.name">{{ prop.name || prop.identifier }}</span>
              <el-tag size="small" :type="prop.accessMode === 'rw' ? 'success' : 'info'" effect="plain">
                {{ $tp(formatAccessMode(prop.accessMode)) }}
              </el-tag>
            </div>
            <div class="subdev-prop-value">
              <span>{{ formatPropValue(prop) }}</span>
              <span v-if="prop.specs?.unit" class="subdev-prop-unit">{{ prop.specs.unit }}</span>
            </div>
            <div class="subdev-prop-id">
              <span>{{ prop.identifier }}</span>
              <span
                v-if="shadow.delta && Object.prototype.hasOwnProperty.call(shadow.delta, prop.identifier)"
                class="subdev-delta-text"
              >
                {{ $tp('待同步') }}: {{ String(shadow.delta[prop.identifier]) }}
              </span>
            </div>

            <div v-if="prop.accessMode === 'rw'" class="subdev-prop-control">
              <el-switch
                v-if="prop.dataType === 'BOOL'"
                v-model="desiredDraft[prop.identifier]"
                :loading="busyKey === prop.identifier"
                @change="val => sendDesired(prop, val)"
              />
              <div v-else-if="prop.dataType === 'ENUM' && enumOptions(prop).length" class="subdev-inline-row">
                <el-select v-model="desiredDraft[prop.identifier]" size="small" style="flex: 1">
                  <el-option v-for="opt in enumOptions(prop)" :key="opt.value" :label="opt.label" :value="opt.value" />
                </el-select>
                <el-button size="small" type="primary" plain :loading="busyKey === prop.identifier" @click="sendDesired(prop, desiredDraft[prop.identifier])">
                  {{ $tp('下发') }}
                </el-button>
              </div>
              <div v-else class="subdev-inline-row">
                <el-input v-model="desiredDraft[prop.identifier]" size="small" style="flex: 1" />
                <el-button size="small" type="primary" plain :loading="busyKey === prop.identifier" @click="sendDesired(prop, desiredDraft[prop.identifier])">
                  {{ $tp('下发') }}
                </el-button>
              </div>
            </div>
          </div>
        </div>

        <el-descriptions v-else-if="reportedEntries.length" :column="2" border>
          <el-descriptions-item v-for="entry in reportedEntries" :key="entry.key" :label="entry.key">
            {{ entry.value }}
          </el-descriptions-item>
        </el-descriptions>

        <div v-else class="subdev-muted-empty">{{ $tp('暂无已上报属性') }}</div>
      </div>

      <!-- Remote Services -->
      <div v-if="tsl.services.length" class="subdev-section">
        <div class="subdev-section-head">
          <h4>{{ $tp('远程指令下发') }}</h4>
        </div>
        <div class="subdev-svc-list">
          <div v-for="svc in tsl.services" :key="svc.identifier" class="subdev-svc-row">
            <div class="subdev-svc-info">
              <div class="subdev-svc-title">
                <strong>{{ svc.name || svc.identifier }}</strong>
                <el-tag size="small" effect="plain">{{ $tp(formatCallType(svc.callType)) }}</el-tag>
              </div>
              <div class="subdev-prop-id">{{ svc.identifier }}</div>
              <div v-if="svc.inputParams?.length" class="subdev-svc-params">
                <div v-for="param in svc.inputParams" :key="param.identifier" class="subdev-param-item">
                  <span class="subdev-param-lbl">{{ param.name || param.identifier }}</span>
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
              type="primary"
              size="small"
              :loading="busyKey === `svc:${svc.identifier}`"
              @click="runService(svc)"
            >
              {{ $tp('执行') }}
            </el-button>
          </div>
        </div>
      </div>

      <!-- Recent Commands -->
      <div v-if="commands.length" class="subdev-section">
        <div class="subdev-section-head">
          <h4>{{ $tp('最近下发追踪') }}</h4>
        </div>
        <el-table :data="commands.slice(0, 6)" border size="small">
          <el-table-column prop="identifier" :label="$tp('指令/属性')" min-width="120" show-overflow-tooltip />
          <el-table-column :label="$tp('类型')" width="100">
            <template #default="{ row }">{{ $tp(formatCommandType(row.commandType)) }}</template>
          </el-table-column>
          <el-table-column :label="$tp('状态')" width="130">
            <template #default="{ row }">
              <el-tooltip :disabled="!row.errorMessage" :content="row.errorMessage" placement="top">
                <el-tag size="small" :type="commandTagType(row.status)" effect="light">
                  {{ $tp(formatDispatchStatus(row.status)) }}
                </el-tag>
              </el-tooltip>
            </template>
          </el-table-column>
          <el-table-column prop="messageId" :label="$tp('流水号')" min-width="140" show-overflow-tooltip />
        </el-table>
      </div>
    </div>
  </div>
</template>

<script setup>
import CameraObservations from './CameraObservations.vue'
import { genericProperties } from '@/utils/observationView.mjs'
import { computed, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  detachIotSubDevice,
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
  formatOnlineStatus,
  formatProtocol
} from '@/utils/proLabels'
import { formatDeviceTime } from '@/utils/deviceStateDisplay'
import { invalidateSubDeviceIndex } from '@/utils/subDeviceIndexStore'
import { translatePhrase as tp } from '@/i18n'

defineOptions({ name: 'SubDeviceDetailPanel' })

const props = defineProps({
  parentDeviceId: { type: String, default: '' },
  subDevices: { type: Array, default: () => [] }
})

const emit = defineEmits(['updated', 'detached', 'navigate'])

const router = useRouter()
const activeSubId = ref('')
const loading = ref(false)
const detaching = ref(false)
const busyKey = ref('')
const detail = ref({})
const observationProfile = ref(null)
const shadow = ref({ reported: {}, desired: {}, delta: {} })
const tsl = ref({ properties: [], events: [], services: [] })
const commands = ref([])
const desiredDraft = reactive({})
const serviceParams = reactive({})
let loadSeq = 0

const activeSummary = computed(() => {
  return props.subDevices.find(item => item?.deviceId === activeSubId.value) || props.subDevices[0] || {}
})

const mergedDevice = computed(() => ({
  ...activeSummary.value,
  ...detail.value
}))

const liveProperties = computed(() => genericProperties(tsl.value.properties || [], observationProfile.value))
const hasDelta = computed(() => Object.keys(shadow.value?.delta || {}).length > 0)

const reportedEntries = computed(() => {
  const reported = shadow.value?.reported || activeSummary.value?.shadowReported
  if (!reported || typeof reported !== 'object') return []
  return Object.entries(reported).map(([key, val]) => ({
    key,
    value: typeof val === 'object' && val !== null ? JSON.stringify(val) : String(val ?? '-')
  }))
})

watch(
  () => props.subDevices,
  (list) => {
    const items = Array.isArray(list) ? list : []
    if (!items.length) {
      activeSubId.value = ''
      detail.value = {}
      shadow.value = { reported: {}, desired: {}, delta: {} }
      tsl.value = { properties: [], events: [], services: [] }
      commands.value = []
      return
    }
    const stillExists = items.some(d => d?.deviceId === activeSubId.value)
    if (!stillExists) {
      activeSubId.value = String(items[0].deviceId || '')
    }
    if (activeSubId.value) {
      void loadActiveSubDevice()
    }
  },
  { immediate: true, deep: true }
)

function selectSubDevice(deviceId) {
  if (!deviceId || deviceId === activeSubId.value) return
  activeSubId.value = String(deviceId)
  void loadActiveSubDevice()
}

function statusClass(status) {
  if (status === 'ONLINE') return 'is-online'
  if (status === 'OFFLINE') return 'is-offline'
  return 'is-unknown'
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

function syncDesiredAndServiceDrafts() {
  for (const prop of tsl.value.properties || []) {
    const val = shadow.value?.desired?.[prop.identifier] ?? shadow.value?.reported?.[prop.identifier]
    desiredDraft[prop.identifier] = prop.dataType === 'BOOL' ? Boolean(val) : (val ?? '')
  }
  for (const key of Object.keys(serviceParams)) {
    delete serviceParams[key]
  }
  for (const svc of tsl.value.services || []) {
    const bucket = {}
    for (const param of svc.inputParams || []) {
      bucket[param.identifier] = param.dataType === 'BOOL' ? false : ''
    }
    serviceParams[svc.identifier] = bucket
  }
}

function commandTagType(status) {
  const s = String(status || '').toUpperCase()
  if (s === 'FAILED' || s === 'TIMEOUT') return 'danger'
  if (s === 'PENDING' || s === 'UNKNOWN') return 'warning'
  return 'success'
}

async function loadActiveSubDevice(showFeedback = false) {
  const id = activeSubId.value
  if (!id) return
  const seq = ++loadSeq
  loading.value = true
  detail.value = {}
  observationProfile.value = null
  shadow.value = { reported: activeSummary.value?.shadowReported || {}, desired: {}, delta: {} }
  commands.value = []
  tsl.value = { properties: [], events: [], services: [] }

  try {
    const [profileRes, shadowRes, cmdRes] = await Promise.allSettled([
      getIotDeviceRuntimeProfile(id),
      getIotDeviceShadow(id),
      getIotDeviceCommands(id)
    ])
    if (seq !== loadSeq) return

    if (profileRes.status === 'fulfilled' && profileRes.value?.data) {
      observationProfile.value = profileRes.value.data
      detail.value = profileRes.value.data.device || {}
      tsl.value = profileRes.value.data.tsl || { properties: [], events: [], services: [] }
    }
    if (shadowRes.status === 'fulfilled' && shadowRes.value?.data) {
      shadow.value = shadowRes.value.data
    } else if (profileRes.status === 'fulfilled' && profileRes.value?.data?.shadow) {
      shadow.value = profileRes.value.data.shadow
    }
    if (cmdRes.status === 'fulfilled') {
      commands.value = Array.isArray(cmdRes.value?.data) ? cmdRes.value.data : []
    }
    syncDesiredAndServiceDrafts()
    if (showFeedback) {
      ElMessage.success(tp('刷新成功'))
    }
  } finally {
    if (seq === loadSeq) {
      loading.value = false
    }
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
  if (!activeSubId.value) return
  const prevVal = desiredDraft[prop.identifier]
  busyKey.value = prop.identifier
  try {
    const coerced = coerceByDataType(prop.dataType, val)
    const res = await setIotDeviceDesired(activeSubId.value, { [prop.identifier]: coerced })
    const status = String(res?.data?.status || '').toUpperCase()
    if (status === 'PENDING') {
      ElMessage.warning(res?.data?.errorMessage || tp('设备当前离线，期望值已暂存待同步'))
    } else if (status === 'UNKNOWN') {
      ElMessage.warning(res?.data?.errorMessage || tp('指令结果未确认，请回读核实'))
    } else {
      ElMessage.success(`${tp('已下发期望属性')} ${prop.name || prop.identifier}`)
    }
    await loadActiveSubDevice()
    emit('updated', activeSubId.value)
  } catch (err) {
    if (prop.dataType === 'BOOL') desiredDraft[prop.identifier] = !val
    else desiredDraft[prop.identifier] = prevVal
    ElMessage.error(err?.response?.data?.msg || err?.message || tp('下发期望值失败'))
  } finally {
    busyKey.value = ''
  }
}

async function runService(svc) {
  if (!activeSubId.value) return
  busyKey.value = `svc:${svc.identifier}`
  try {
    const params = {}
    const draft = serviceParams[svc.identifier] || {}
    for (const param of svc.inputParams || []) {
      const val = draft[param.identifier]
      if (val !== '' && val !== undefined) {
        params[param.identifier] = coerceByDataType(param.dataType, val)
      }
    }
    const res = await invokeIotDeviceService(activeSubId.value, svc.identifier, params)
    const status = String(res?.data?.status || '').toUpperCase()
    if (status === 'PENDING') {
      ElMessage.warning(res?.data?.errorMessage || tp('设备当前离线，服务指令已暂存待同步'))
    } else {
      ElMessage.success(`${tp('服务指令已下发')}: ${svc.name || svc.identifier}`)
    }
    await loadActiveSubDevice()
    emit('updated', activeSubId.value)
  } catch (err) {
    ElMessage.error(err?.response?.data?.msg || err?.message || tp('指令下发失败'))
  } finally {
    busyKey.value = ''
  }
}

async function handleDetach() {
  const targetId = activeSubId.value
  if (!targetId || detaching.value) return
  try {
    await ElMessageBox.confirm(
      `${tp('确认解绑子设备')}「${mergedDevice.value?.deviceName || targetId}」${tp('吗？解绑后设备将保留在“其他设备”列表中。')}`,
      tp('解绑确认'),
      { type: 'warning' }
    )
  } catch {
    return
  }
  detaching.value = true
  try {
    await detachIotSubDevice(targetId)
    invalidateSubDeviceIndex()
    ElMessage.success(tp('已解绑子设备'))
    emit('detached', targetId)
    emit('updated', targetId)
  } finally {
    detaching.value = false
  }
}

function openFullDetail() {
  if (!activeSubId.value) return
  emit('navigate', activeSubId.value)
  router.push(`/iot-devices/${encodeURIComponent(activeSubId.value)}`)
}
</script>

<style scoped>
.subdev-detail-panel {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.subdev-switcher {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.subdev-pill {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 6px 12px;
  border-radius: 8px;
  border: 1px solid #e2e8f0;
  background: #f8fafc;
  color: #334155;
  font-size: 13px;
  cursor: pointer;
  transition: border-color 0.15s ease, background-color 0.15s ease, color 0.15s ease;
}

.subdev-pill:hover {
  border-color: #93c5fd;
  background: #f0f7ff;
}

.subdev-pill.is-active {
  border-color: var(--el-color-primary, #409eff);
  background: #eff6ff;
  color: var(--el-color-primary, #1d4ed8);
  font-weight: 600;
}

.subdev-pill-name {
  max-width: 180px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.subdev-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
  background: #94a3b8;
}

.subdev-dot.is-online {
  background: #22c55e;
}

.subdev-dot.is-offline {
  background: #94a3b8;
}

.subdev-dot.is-unknown {
  background: #f59e0b;
}

.subdev-body {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.subdev-head-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.subdev-head-left,
.subdev-head-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.subdev-title {
  font-size: 15px;
  color: #0f172a;
}

.subdev-section {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.subdev-section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.subdev-section-head h4 {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: #1e293b;
}

.subdev-shadow-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: #64748b;
}

.subdev-props-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(230px, 1fr));
  gap: 10px;
}

.subdev-prop-card {
  padding: 10px 12px;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  background: #f8fafc;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.subdev-prop-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.subdev-prop-name {
  font-size: 13px;
  font-weight: 600;
  color: #1e293b;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.subdev-prop-value {
  font-size: 18px;
  font-weight: 700;
  color: #0f172a;
}

.subdev-prop-unit {
  margin-left: 4px;
  font-size: 12px;
  font-weight: 400;
  color: #64748b;
}

.subdev-prop-id {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 12px;
  color: #64748b;
}

.subdev-delta-text {
  color: #d97706;
}

.subdev-prop-control {
  margin-top: 2px;
}

.subdev-inline-row {
  display: flex;
  align-items: center;
  gap: 6px;
}

.subdev-svc-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.subdev-svc-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 12px;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  background: #f8fafc;
}

.subdev-svc-info {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.subdev-svc-title {
  display: flex;
  align-items: center;
  gap: 8px;
}

.subdev-svc-params {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-top: 4px;
}

.subdev-param-item {
  display: flex;
  align-items: center;
  gap: 6px;
}

.subdev-param-lbl {
  font-size: 12px;
  color: #475569;
}

.subdev-muted-empty {
  padding: 12px;
  border-radius: 8px;
  background: #f8fafc;
  color: #64748b;
  font-size: 13px;
  text-align: center;
}
</style>
