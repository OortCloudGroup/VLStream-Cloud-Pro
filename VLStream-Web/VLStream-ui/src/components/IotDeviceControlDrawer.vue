<template>
  <el-drawer
    :model-value="modelValue"
    :title="drawerTitle"
    size="min(620px, 95vw)"
    class="pro-drawer"
    append-to-body
    destroy-on-close
    @update:model-value="val => emit('update:modelValue', val)"
  >
    <div v-loading="loading" class="ctrl-drawer-body">
      <div class="pro-surface ctrl-head-card">
        <div class="ctrl-head-top">
          <div class="ctrl-title-group">
            <h3>{{ device.deviceName || activeDeviceId }}</h3>
            <code class="ctrl-id-chip">{{ activeDeviceId }}</code>
          </div>
          <div class="ctrl-pills">
            <span class="pro-status-pill" :class="statusPillClass">
              {{ $tp(formatOnlineStatus(device.onlineStatus)) }}
            </span>
            <span class="pro-status-pill is-blue">
              {{ $tp(formatNodeType(device.nodeType)) }}
            </span>
          </div>
        </div>
        <div class="ctrl-meta-row">
          <span>{{ $tp('模型') }}：<strong>{{ device.productKey || '-' }}</strong></span>
          <span v-if="device.parentGatewayDeviceId">
            {{ $tp('所属主设备') }}：
            <el-button link type="primary" size="small" @click="switchToDevice(device.parentGatewayDeviceId)">
              {{ device.parentGatewayDeviceId }}
            </el-button>
          </span>
          <span v-if="device.address">{{ $tp('位置') }}：{{ device.address }}</span>
        </div>
        <div class="ctrl-head-actions">
          <el-button class="pro-btn-soft" size="small" :loading="loading" @click="loadAll">
            {{ $tp('刷新影子') }}
          </el-button>
          <el-button type="primary" link size="small" @click="openFullDetail">
            {{ $tp('打开完整设备详情') }} →
          </el-button>
        </div>
      </div>

      <el-alert
        v-if="loadError"
        :title="loadError"
        type="error"
        :closable="false"
        show-icon
      />

      <!-- Live Properties & Desired Write -->
      <div class="pro-surface ctrl-section">
        <div class="ctrl-section-head">
          <div class="pro-section-title">{{ $tp('实时属性与状态控制') }}</div>
          <span class="ctrl-version-text">
            {{ $tp('上报') }} v{{ shadow.reportedVersion || 0 }} · {{ $tp('期望') }} v{{ shadow.desiredVersion || 0 }}
            <span v-if="hasDelta" class="pro-status-pill is-amber" style="margin-left: 6px">{{ $tp('待同步') }}</span>
          </span>
        </div>

        <div v-if="!tsl.properties?.length" class="ctrl-empty">{{ $tp('该模型暂未定义物模型属性') }}</div>
        <div v-else class="ctrl-props-grid">
          <div v-for="prop in tsl.properties" :key="prop.identifier" class="ctrl-prop-card">
            <div class="ctrl-prop-head">
              <span class="ctrl-prop-name" :title="prop.name">{{ prop.name }}</span>
              <span class="pro-status-pill" :class="prop.accessMode === 'rw' ? 'is-green' : 'is-gray'">
                {{ $tp(formatAccessMode(prop.accessMode)) }}
              </span>
            </div>
            <div class="ctrl-prop-val">
              <span>{{ formatPropValue(prop) }}</span>
              <span v-if="prop.specs?.unit" class="ctrl-prop-unit">{{ prop.specs.unit }}</span>
            </div>
            <div class="ctrl-prop-id">
              <span>{{ prop.identifier }}</span>
              <span v-if="shadow.delta && Object.prototype.hasOwnProperty.call(shadow.delta, prop.identifier)" class="delta-tag">
                {{ $tp('待同步') }}: {{ String(shadow.delta[prop.identifier]) }}
              </span>
            </div>

            <div v-if="prop.accessMode === 'rw'" class="ctrl-prop-write">
              <el-switch
                v-if="prop.dataType === 'BOOL'"
                v-model="desiredDraft[prop.identifier]"
                :loading="busyKey === prop.identifier"
                @change="val => sendDesired(prop, val)"
              />
              <div v-else-if="prop.dataType === 'ENUM' && enumOptions(prop).length" class="ctrl-inline-input">
                <el-select v-model="desiredDraft[prop.identifier]" size="small" style="flex: 1">
                  <el-option v-for="opt in enumOptions(prop)" :key="opt.value" :label="opt.label" :value="opt.value" />
                </el-select>
                <el-button class="pro-btn-soft" size="small" :loading="busyKey === prop.identifier" @click="sendDesired(prop, desiredDraft[prop.identifier])">
                  {{ $tp('下发') }}
                </el-button>
              </div>
              <div v-else class="ctrl-inline-input">
                <el-input v-model="desiredDraft[prop.identifier]" size="small" style="flex: 1" />
                <el-button class="pro-btn-soft" size="small" :loading="busyKey === prop.identifier" @click="sendDesired(prop, desiredDraft[prop.identifier])">
                  {{ $tp('下发') }}
                </el-button>
              </div>
            </div>
          </div>
        </div>
      </div>

      <!-- TSL Services -->
      <div class="pro-surface ctrl-section">
        <div class="ctrl-section-head">
          <div class="pro-section-title">{{ $tp('远程指令下发') }}</div>
        </div>
        <div v-if="!tsl.services?.length" class="ctrl-empty">{{ $tp('该模型未定义控制服务') }}</div>
        <div v-else class="ctrl-svc-list">
          <div v-for="svc in tsl.services" :key="svc.identifier" class="ctrl-svc-item">
            <div class="ctrl-svc-info">
              <div class="ctrl-svc-title">
                <strong>{{ svc.name }}</strong>
                <span class="pro-status-pill is-blue">{{ $tp(formatCallType(svc.callType)) }}</span>
              </div>
              <div class="ctrl-prop-id">{{ svc.identifier }}</div>
              <div v-if="svc.inputParams?.length" class="ctrl-svc-params">
                <div v-for="param in svc.inputParams" :key="param.identifier" class="ctrl-param-field">
                  <span class="ctrl-param-label">{{ param.name || param.identifier }}</span>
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
      </div>

      <!-- Recent Commands -->
      <div class="pro-surface ctrl-section">
        <div class="ctrl-section-head">
          <div class="pro-section-title">{{ $tp('最近下发追踪') }}</div>
        </div>
        <div v-if="!commands.length" class="ctrl-empty">{{ $tp('暂无指令下发记录') }}</div>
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
      </div>
    </div>
  </el-drawer>
</template>

<script setup>
import '@/assets/style/pro-design.scss'
import { computed, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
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

defineOptions({ name: 'IotDeviceControlDrawer' })

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  deviceId: { type: String, default: '' }
})

const emit = defineEmits(['update:modelValue', 'updated'])

const router = useRouter()
const activeDeviceId = ref('')
const loading = ref(false)
const loadError = ref('')
const busyKey = ref('')
const device = ref({})
const tsl = ref({ properties: [], events: [], services: [] })
const shadow = ref({ reported: {}, desired: {}, delta: {} })
const commands = ref([])
const desiredDraft = reactive({})
const serviceParams = reactive({})

const drawerTitle = computed(() => {
  const name = device.value?.deviceName || activeDeviceId.value || tp('设备')
  return `${tp('物模型实时控制')} · ${name}`
})

const statusPillClass = computed(() => {
  if (device.value?.onlineStatus === 'ONLINE') return 'is-green'
  if (device.value?.onlineStatus === 'OFFLINE') return 'is-gray'
  return 'is-amber'
})

const hasDelta = computed(() => Object.keys(shadow.value?.delta || {}).length > 0)

watch(
  () => [props.modelValue, props.deviceId],
  ([open, nextId]) => {
    if (open && nextId) {
      activeDeviceId.value = String(nextId)
      void loadAll()
    }
  },
  { immediate: true }
)

function switchToDevice(nextId) {
  if (!nextId) return
  activeDeviceId.value = String(nextId)
  void loadAll()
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

function commandPillClass(status) {
  const s = String(status || '').toUpperCase()
  if (s === 'FAILED' || s === 'TIMEOUT') return 'is-red'
  if (s === 'PENDING' || s === 'UNKNOWN') return 'is-amber'
  return 'is-green'
}

async function loadAll() {
  if (!activeDeviceId.value) return
  loading.value = true
  loadError.value = ''
  try {
    const [profileRes, shadowRes, cmdRes] = await Promise.allSettled([
      getIotDeviceRuntimeProfile(activeDeviceId.value),
      getIotDeviceShadow(activeDeviceId.value),
      getIotDeviceCommands(activeDeviceId.value)
    ])
    if (profileRes.status === 'fulfilled' && profileRes.value?.data) {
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
    }
    for (const prop of tsl.value.properties || []) {
      const val = shadow.value?.desired?.[prop.identifier] ?? shadow.value?.reported?.[prop.identifier]
      if (prop.dataType === 'BOOL') {
        desiredDraft[prop.identifier] = Boolean(val)
      } else {
        desiredDraft[prop.identifier] = val ?? ''
      }
    }
    syncServiceInputs()
  } catch (err) {
    loadError.value = err?.message || tp('设备物模型加载失败')
  } finally {
    loading.value = false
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

function openFullDetail() {
  emit('update:modelValue', false)
  router.push(`/iot-devices/${encodeURIComponent(activeDeviceId.value)}`)
}
</script>

<style scoped lang="scss">
.ctrl-drawer-body {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.ctrl-head-card {
  padding: 16px;
}

.ctrl-head-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.ctrl-title-group {
  display: flex;
  flex-direction: column;
  gap: 6px;

  h3 {
    margin: 0;
    font-size: 16px;
    font-weight: 600;
    color: var(--vls-text-primary, #1f2329);
  }
}

.ctrl-id-chip {
  font-size: 12px;
  color: #4e5969;
  background: #f2f3f5;
  padding: 2px 8px;
  border-radius: 6px;
  width: fit-content;
}

.ctrl-pills {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

.ctrl-meta-row {
  margin-top: 10px;
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  font-size: 12.5px;
  color: #646a73;
}

.ctrl-head-actions {
  margin-top: 12px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-top: 10px;
  border-top: 1px solid #eef0f4;
}

.ctrl-section {
  padding: 16px;
}

.ctrl-section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.ctrl-version-text {
  font-size: 12px;
  color: #646a73;
}

.ctrl-empty {
  text-align: center;
  color: #8f959e;
  font-size: 13px;
  padding: 16px 0;
}

.ctrl-props-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 10px;
}

.ctrl-prop-card {
  border: 1px solid #e5e8ef;
  border-radius: 10px;
  padding: 12px;
  background: #fafbfc;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.ctrl-prop-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.ctrl-prop-name {
  font-size: 13px;
  font-weight: 600;
  color: #1f2329;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ctrl-prop-val {
  font-size: 20px;
  font-weight: 700;
  color: #165dff;
  word-break: break-all;
}

.ctrl-prop-unit {
  font-size: 12px;
  font-weight: 500;
  color: #646a73;
  margin-left: 4px;
}

.ctrl-prop-id {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 11.5px;
  color: #8f959e;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
}

.delta-tag {
  color: #d97706;
  font-family: inherit;
}

.ctrl-prop-write {
  margin-top: 4px;
  padding-top: 8px;
  border-top: 1px dashed #e2e6ee;
}

.ctrl-inline-input {
  display: flex;
  align-items: center;
  gap: 6px;
}

.ctrl-svc-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.ctrl-svc-item {
  border: 1px solid #e5e8ef;
  border-radius: 10px;
  padding: 12px 14px;
  background: #fafbfc;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.ctrl-svc-info {
  flex: 1;
  min-width: 0;
}

.ctrl-svc-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13.5px;
  color: #1f2329;
}

.ctrl-svc-params {
  margin-top: 8px;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.ctrl-param-field {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: #4e5969;
}
</style>
