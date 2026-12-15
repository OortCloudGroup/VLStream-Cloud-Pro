<template>
  <div v-loading="loading" class="pro-page">
    <div class="pro-surface detail-header">
      <div class="header-left">
        <el-button link @click="router.push('/device-models')">← {{ $tp('设备模型') }}</el-button>
        <h2>{{ device.deviceName || deviceId }}</h2>
        <span class="pro-status-pill" :class="device.onlineStatus === 'ONLINE' ? 'is-green' : 'is-gray'">
          {{ $tp(formatOnlineStatus(device.onlineStatus)) }}
        </span>
        <span class="pro-status-pill is-blue">{{ $tp(formatNodeType(device.nodeType)) }}</span>
        <span class="meta-text" :title="device.productKey">v{{ device.modelVersion || 1 }}</span>
        <el-tag v-if="adapter.wvpProtocol || adapter.wvpRowId != null" size="small" effect="plain">WVP · {{ adapter.wvpProtocol || '—' }} · ID {{ adapter.wvpRowId ?? '—' }}</el-tag>
      </div>
      <div class="header-right">
        <span v-if="device.parentGatewayDeviceId" class="meta-text">
          {{ $tp('所属主设备') }}：
          <el-button link type="primary" @click="router.push(`/iot-devices/${encodeURIComponent(device.parentGatewayDeviceId)}`)">
            {{ device.parentGatewayDeviceId }}
          </el-button>
        </span>
        <el-button class="pro-btn-soft" size="small" @click="loadAll">{{ $tp('刷新状态') }}</el-button>
      </div>
    </div>

    <!-- Video & PTZ Panel -->
    <div v-if="hasVideoTrait || hasPtzTrait" class="pro-surface">
      <div class="card-header">
        <div class="pro-section-title">{{ $tp('实时视频与云台控制') }}</div>
        <span class="meta-text">{{ $tp('音视频流经媒体服务实时传输，平台控制云台方向与通道状态') }}</span>
      </div>
      <div class="video-trait-grid">
        <div class="video-box">
          <VlsDevicePlayer v-if="wvpVideoRef" :device="wvpVideoRef" />
          <div v-else class="video-placeholder">
            <div>
              <strong>{{ $tp('已开通音视频流能力') }}</strong>
              <p>{{ $tp('主码流') }}: {{ shadow.reported?.main_stream_url || $tp('待设备上报或视频接入绑定') }}</p>
              <p>{{ $tp('分辨率') }}: {{ shadow.reported?.resolution || '-' }} · {{ $tp('码率') }}: {{ shadow.reported?.bitrate_kbps || '-' }} kbps</p>
            </div>
          </div>
        </div>
        <div v-if="hasPtzTrait" class="ptz-box">
          <h4>{{ $tp('云台控制') }}</h4>
          <div class="ptz-pad">
            <el-button size="small" @click="invokePtz('UP')">▲</el-button>
            <div class="ptz-mid">
              <el-button size="small" @click="invokePtz('LEFT')">◀</el-button>
              <el-button size="small" type="danger" plain @click="invokeSimpleService('ptz_stop')">■</el-button>
              <el-button size="small" @click="invokePtz('RIGHT')">▶</el-button>
            </div>
            <el-button size="small" @click="invokePtz('DOWN')">▼</el-button>
          </div>
          <div class="ptz-meta">
            <span>{{ $tp('水平角') }}: {{ shadow.reported?.pan_angle ?? '-' }}°</span>
            <span>{{ $tp('俯仰角') }}: {{ shadow.reported?.tilt_angle ?? '-' }}°</span>
          </div>
        </div>
      </div>
    </div>

    <!-- Schema-Driven Properties & Desired State Control -->
    <div class="pro-surface">
      <div class="card-header">
        <div ref="propertySection" class="pro-section-title">{{ $tp('实时属性与状态控制') }}</div>
        <span class="meta-text">
          {{ $tp('最新上报') }} v{{ shadow.reportedVersion || 0 }} · {{ $tp('期望下发') }} v{{ shadow.desiredVersion || 0 }}
          <span v-if="hasDelta" class="pro-status-pill is-amber" style="margin-left: 8px">{{ $tp('待同步') }}</span>
        </span>
      </div>
      <div class="props-grid">
        <div v-for="prop in tsl.properties" :key="prop.identifier" class="prop-card">
          <div class="prop-head">
            <span class="prop-name">{{ prop.name }}</span>
            <span class="pro-status-pill" :class="prop.accessMode === 'rw' ? 'is-green' : 'is-gray'">
              {{ $tp(formatAccessMode(prop.accessMode)) }}
            </span>
          </div>
          <div class="prop-value">
            {{ formatPropValue(prop) }}
            <span v-if="prop.specs?.unit" class="prop-unit">{{ prop.specs.unit }}</span>
          </div>
          <div class="prop-id">{{ prop.identifier }}</div>
          <div v-if="prop.accessMode === 'rw'" class="prop-control">
            <el-switch
              v-if="prop.dataType === 'BOOL'"
              v-model="desiredDraft[prop.identifier]"
              @change="val => sendDesired(prop.identifier, val)"
            />
            <div v-else class="inline-set">
              <el-input v-model="desiredDraft[prop.identifier]" size="small" style="width: 110px" />
              <el-button class="pro-btn-soft" size="small" @click="sendDesired(prop.identifier, desiredDraft[prop.identifier])">{{ $tp('下发') }}</el-button>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- Historical Trend SVG Chart -->
    <div class="pro-surface">
      <div class="card-header">
        <div ref="telemetrySection" class="pro-section-title">{{ $tp('历史数据趋势') }}</div>
        <div class="header-right">
          <el-tooltip
            v-if="telemetryStore"
            placement="top"
            :content="`${$tp('存储模式')}: ${telemetryStore.activeMode || 'mysql'} · ${$tp('数据库')}: ${telemetryStore.database || 'MySQL'}`"
          >
            <span class="pro-status-pill" :class="telemetryStore.tdengineHealthy ? 'is-green' : 'is-blue'">
              {{ telemetryStore.tdengineHealthy
                ? `${$tp('TDengine 时序库')} ${telemetryStore.tdengineVersion ? 'v' + telemetryStore.tdengineVersion : ''}`.trim()
                : $tp('MySQL 轻量时序') }}
            </span>
          </el-tooltip>
          <el-select v-model="selectedMetric" size="small" style="width: 220px" @change="loadTelemetry">
            <el-option v-for="p in numericProperties" :key="p.identifier" :label="p.name" :value="p.identifier" />
          </el-select>
        </div>
      </div>
      <div v-if="!telemetryPoints.length" class="empty-chart">{{ $tp('暂无该指标历史采样数据') }}</div>
      <div v-else class="chart-wrap">
        <svg viewBox="0 0 600 160" class="telemetry-svg">
          <polyline fill="none" stroke="#2468f2" stroke-width="2" :points="chartPolyline" />
          <circle v-for="(pt, idx) in chartCoords" :key="idx" :cx="pt.x" :cy="pt.y" r="3" fill="#2468f2" />
        </svg>
        <div class="chart-axis">
          <span>{{ $tp('最小') }}: {{ chartBounds.min }}</span>
          <span>{{ $tp('最新') }}: {{ telemetryPoints[telemetryPoints.length - 1]?.valueNum }}</span>
          <span>{{ $tp('最大') }}: {{ chartBounds.max }}</span>
        </div>
      </div>
    </div>

    <!-- Schema-Driven Service Control & Command Log -->
    <div class="two-col">
      <div class="pro-surface">
        <div ref="serviceSection" class="card-header"><div class="pro-section-title">{{ $tp('远程控制') }}</div></div>
        <div v-if="!tsl.services?.length" class="empty-chart">{{ $tp('该模型未定义控制服务') }}</div>
        <div v-else class="svc-list">
          <div v-for="svc in tsl.services" :key="svc.identifier" class="svc-item">
            <div>
              <strong>{{ svc.name }}</strong>
              <div class="prop-id">{{ $tp(formatCallType(svc.callType)) }}</div>
            </div>
            <el-button class="pro-btn-primary" size="small" @click="invokeSimpleService(svc.identifier)">{{ $tp('执行') }}</el-button>
          </div>
        </div>
      </div>

      <div class="pro-surface">
        <div class="card-header"><div class="pro-section-title">{{ $tp('最近指令下发追踪') }}</div></div>
        <el-table :data="commands" class="pro-table" max-height="260">
          <el-table-column prop="identifier" :label="$tp('指令/属性')" min-width="120" />
          <el-table-column :label="$tp('类型')" width="110">
            <template #default="{ row }">{{ $tp(formatCommandType(row.commandType)) }}</template>
          </el-table-column>
          <el-table-column :label="$tp('状态')" width="105">
            <template #default="{ row }">
              <span class="pro-status-pill" :class="row.status === 'FAILED' ? 'is-red' : 'is-green'">
                {{ $tp(formatDispatchStatus(row.status)) }}
              </span>
            </template>
          </el-table-column>
          <el-table-column prop="messageId" :label="$tp('指令流水号')" show-overflow-tooltip />
        </el-table>
      </div>
    </div>

    <!-- Main Device / Cascade Sub-Devices Panel -->
    <div v-if="device.nodeType !== 'SUB_DEVICE' || subDevices.length > 0" class="pro-surface">
      <div class="card-header"><div class="pro-section-title">{{ $tp('下挂子设备拓扑') }}</div>
        <div class="header-right">
          <el-button class="pro-btn-soft" size="small" @click="subManager.visible = true">{{ $tp('挂载 / 管理子设备') }}</el-button>
          <el-button size="small" @click="openChild">{{ $tp('新建子设备') }}</el-button>
        </div>
      </div>
      <el-dialog v-model="child.visible" :title="$tp('下挂子设备')" width="min(440px, 94vw)" append-to-body>
        <el-form label-position="top">
          <el-form-item :label="$tp('子设备模型')" required>
            <el-select v-model="child.productId" filterable>
              <el-option v-for="item in child.products" :key="item.id" :label="item.name" :value="item.id" />
            </el-select>
          </el-form-item>
          <el-form-item :label="$tp('设备名称')" required><el-input v-model.trim="child.name" /></el-form-item>
        </el-form>
        <template #footer><el-button @click="child.visible = false">{{ $tp('取消') }}</el-button><el-button type="primary" :disabled="!child.productId || !child.name" :loading="child.saving" @click="saveChild">{{ $tp('确认注册') }}</el-button></template>
      </el-dialog>
      <el-table :data="subDevices" class="pro-table">
        <el-table-column prop="deviceName" :label="$tp('子设备名称')" />
        <el-table-column prop="deviceId" :label="$tp('子设备编号')" />
        <el-table-column :label="$tp('在线状态')" width="110">
          <template #default="{ row }">
            <span class="pro-status-pill" :class="row.onlineStatus === 'ONLINE' ? 'is-green' : 'is-gray'">
              {{ $tp(formatOnlineStatus(row.onlineStatus)) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column :label="$tp('操作')" width="170" align="right">
          <template #default="{ row }">
            <el-button link type="warning" size="small" @click="handleDetachChild(row)">{{ $tp('解绑') }}</el-button>
            <el-button link type="primary" size="small" @click="router.push(`/iot-devices/${encodeURIComponent(row.deviceId)}`)">{{ $tp('进入详情') }}</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <SubDeviceManagerDrawer
      v-model="subManager.visible"
      :parent-device="{ deviceId: device.deviceId || deviceId, deviceName: device.deviceName || deviceId, protocol: '', ensured: true }"
      @changed="loadAll"
    />
  </div>
</template>

<script setup>
import '@/assets/style/pro-design.scss'
import { computed, defineAsyncComponent, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  detachIotSubDevice,
  getIotDevice,
  getIotDeviceCommands,
  getIotDeviceShadow,
  getIotDeviceTelemetry,
  getIotProductTsl,
  getIotSubDevices,
  getTelemetryStoreStatus,
  listIotProducts,
  registerIotDevice,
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
import SubDeviceManagerDrawer from '@/components/SubDeviceManagerDrawer.vue'

defineOptions({ name: 'IotDeviceDetailView' })

const VlsDevicePlayer = defineAsyncComponent(() => import('@/components/VlsDevicePlayer.vue'))

const route = useRoute()
const router = useRouter()
const deviceId = computed(() => String(route.params.deviceId || ''))

const loading = ref(false)
const device = ref({})
const adapter = computed(() => {
  const raw = device.value.externalAdapterRefJson
  try { return (typeof raw === 'string' ? JSON.parse(raw) : raw) || {} } catch { return {} }
})
const child = reactive({ visible: false, saving: false, products: [], productId: null, name: '' })
const subManager = reactive({ visible: false })
watch(deviceId, () => { child.visible = false; subManager.visible = false })
async function openChild() {
  Object.assign(child, { visible: true, name: '', productId: null, products: [] })
  const { data } = await listIotProducts({ nodeType: 'SUB_DEVICE' })
  child.products = (data || []).map(item => item?.product || item).filter(item => item?.nodeType === 'SUB_DEVICE')
}
async function handleDetachChild(row) {
  await ElMessageBox.confirm(tp('确认解除该子设备与所属主设备的绑定关系吗？'), tp('解绑确认'), { type: 'warning' })
  await detachIotSubDevice(row.deviceId)
  ElMessage.success(tp('已解绑'))
  await loadAll()
}
async function saveChild() {
  child.saving = true
  try {
    await registerIotDevice({ productId: child.productId, nodeType: 'SUB_DEVICE', deviceName: child.name, parentGatewayDeviceId: device.value.deviceId })
    child.visible = false
    await loadAll()
  } finally { child.saving = false }
}
const traitCodes = ref([])
const tsl = ref({ properties: [], events: [], services: [] })
const shadow = ref({ reported: {}, desired: {}, delta: {} })
const desiredDraft = reactive({})
const telemetryPoints = ref([])
const selectedMetric = ref('')
const commands = ref([])
const subDevices = ref([])
const telemetryStore = ref(null)

const hasVideoTrait = computed(() => traitCodes.value.includes('video_stream'))
const hasPtzTrait = computed(() => traitCodes.value.includes('ptz_control'))
const hasDelta = computed(() => Object.keys(shadow.value?.delta || {}).length > 0)
const numericProperties = computed(() => (tsl.value.properties || []).filter(p => ['INT', 'FLOAT', 'DOUBLE', 'NUMERIC'].includes(p.dataType)))

const wvpVideoRef = computed(() => {
  if (!device.value.externalAdapterRefJson) return null
  try {
    const refObj = JSON.parse(device.value.externalAdapterRefJson)
    return refObj?.wvpRowId ? { deviceId: device.value.deviceId, deviceName: device.value.deviceName, ...refObj } : null
  } catch {
    return null
  }
})

const chartBounds = computed(() => {
  const vals = telemetryPoints.value.map(p => Number(p.valueNum)).filter(v => Number.isFinite(v))
  if (!vals.length) return { min: 0, max: 100 }
  const min = Math.min(...vals)
  const max = Math.max(...vals)
  return { min, max: max === min ? min + 1 : max }
})

const chartCoords = computed(() => {
  const pts = telemetryPoints.value.filter(p => Number.isFinite(Number(p.valueNum)))
  if (!pts.length) return []
  const { min, max } = chartBounds.value
  return pts.map((p, idx) => {
    const x = pts.length === 1 ? 300 : (20 + (idx / (pts.length - 1)) * 560)
    const y = 140 - ((Number(p.valueNum) - min) / (max - min)) * 120
    return { x: Number(x.toFixed(1)), y: Number(y.toFixed(1)) }
  })
})

const chartPolyline = computed(() => chartCoords.value.map(c => `${c.x},${c.y}`).join(' '))

function formatPropValue(prop) {
  const val = shadow.value?.reported?.[prop.identifier]
  if (val === undefined || val === null) return '-'
  return String(val)
}

async function loadTelemetry() {
  if (!selectedMetric.value) {
    telemetryPoints.value = []
    return
  }
  const res = await getIotDeviceTelemetry(deviceId.value, { identifier: selectedMetric.value, limit: 60 })
  telemetryPoints.value = Array.isArray(res?.data) ? res.data : []
}

async function loadAll() {
  loading.value = true
  try {
    const devRes = await getIotDevice(deviceId.value)
    device.value = devRes?.data || {}

    const [tslRes, shadowRes, cmdRes, storeRes] = await Promise.allSettled([
      device.value.productId ? getIotProductTsl(device.value.productId) : Promise.resolve(null),
      getIotDeviceShadow(deviceId.value),
      getIotDeviceCommands(deviceId.value),
      getTelemetryStoreStatus()
    ])

    if (tslRes.status === 'fulfilled' && tslRes.value?.data) {
      tsl.value = tslRes.value.data.tsl || { properties: [], events: [], services: [] }
      traitCodes.value = tslRes.value.data.traitCodes || []
      if (!selectedMetric.value && numericProperties.value.length) {
        selectedMetric.value = numericProperties.value[0].identifier
      }
    }
    if (shadowRes.status === 'fulfilled' && shadowRes.value?.data) {
      shadow.value = shadowRes.value.data
      for (const p of tsl.value.properties || []) {
        desiredDraft[p.identifier] = shadow.value.desired?.[p.identifier] ?? shadow.value.reported?.[p.identifier] ?? (p.dataType === 'BOOL' ? false : '')
      }
    }
    if (cmdRes.status === 'fulfilled') {
      commands.value = Array.isArray(cmdRes.value?.data) ? cmdRes.value.data : []
    }
    if (storeRes.status === 'fulfilled') {
      telemetryStore.value = storeRes.value?.data || null
    }
    const subRes = await getIotSubDevices(deviceId.value).catch(() => null)
    subDevices.value = Array.isArray(subRes?.data) ? subRes.data : []
    await loadTelemetry()
  } finally {
    loading.value = false
  }
}

async function sendDesired(identifier, rawVal) {
  const propDef = (tsl.value.properties || []).find(p => p.identifier === identifier)
  let value = rawVal
  if (propDef && ['INT', 'FLOAT', 'DOUBLE', 'NUMERIC'].includes(propDef.dataType)) {
    value = Number(rawVal)
  }
  await setIotDeviceDesired(deviceId.value, { [identifier]: value })
  ElMessage.success(tp('影子期望值已下发'))
  await loadAll()
}

async function invokeSimpleService(identifier, params = {}) {
  await invokeIotDeviceService(deviceId.value, identifier, params)
  ElMessage.success(tp('服务指令已发送'))
  const res = await getIotDeviceCommands(deviceId.value)
  commands.value = Array.isArray(res?.data) ? res.data : []
}

async function invokePtz(direction) {
  await invokeSimpleService('ptz_move', { direction, speed: 5 })
}

const propertySection = ref(null)
const telemetrySection = ref(null)
const serviceSection = ref(null)
async function openDeviceSection() {
  await loadAll()
  const sections = { property: propertySection, telemetry: telemetrySection, service: serviceSection }
  sections[route.query.section]?.value?.scrollIntoView({ block: 'center' })
}
watch(deviceId, openDeviceSection)
onMounted(openDeviceSection)
</script>

<style scoped>
.iot-detail-page { padding: 20px; background: #f5f7fa; min-height: 100%; display: flex; flex-direction: column; gap: 16px; }
.detail-header { background: #fff; padding: 14px 20px; border-radius: 10px; border: 1px solid #eef1f6; display: flex; justify-content: space-between; align-items: center; }
.header-left, .header-right { display: flex; align-items: center; gap: 10px; }
.header-left h2 { margin: 0; font-size: 18px; }
.meta-text { font-size: 12px; color: #64748b; }
.panel-card { background: #fff; border-radius: 10px; padding: 18px 20px; border: 1px solid #eef1f6; }
.card-header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 14px; }
.card-header h3 { margin: 0; font-size: 15px; border-left: 4px solid #1a53ff; padding-left: 10px; }
.video-trait-grid { display: grid; grid-template-columns: 2fr 1fr; gap: 16px; }
.video-box { background: #0f172a; border-radius: 8px; min-height: 220px; overflow: hidden; display: flex; align-items: center; justify-content: center; color: #e2e8f0; }
.video-placeholder { padding: 24px; text-align: center; font-size: 13px; }
.ptz-box { background: #f8fafc; border-radius: 8px; padding: 16px; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 12px; }
.ptz-box h4 { margin: 0; font-size: 14px; }
.ptz-pad { display: flex; flex-direction: column; align-items: center; gap: 6px; }
.ptz-mid { display: flex; gap: 6px; }
.ptz-meta { display: flex; gap: 12px; font-size: 12px; color: #475569; }
.props-grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 12px; }
@media (max-width: 1100px) { .props-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
.prop-card { border: 1px solid #e2e8f0; border-radius: 8px; padding: 12px 14px; display: flex; flex-direction: column; gap: 6px; }
.prop-head { display: flex; justify-content: space-between; align-items: center; }
.prop-name { font-size: 13px; font-weight: 600; color: #0f172a; }
.prop-value { font-size: 20px; font-weight: 700; color: #1a53ff; }
.prop-unit { font-size: 12px; font-weight: 400; color: #64748b; }
.prop-id { font-size: 11px; color: #94a3b8; }
.inline-set { display: flex; gap: 6px; align-items: center; margin-top: 4px; }
.empty-chart { color: #94a3b8; font-size: 13px; padding: 24px 0; text-align: center; }
.telemetry-svg { width: 100%; height: 160px; background: #f8fafc; border-radius: 8px; }
.chart-axis { display: flex; justify-content: space-between; font-size: 12px; color: #64748b; margin-top: 6px; }
.two-col { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; }
.svc-list { display: flex; flex-direction: column; gap: 10px; }
.svc-item { display: flex; justify-content: space-between; align-items: center; padding: 10px 12px; border: 1px solid #e2e8f0; border-radius: 8px; }
</style>
