<template>
  <div class="pro-page other-devices-page">
    <!-- Top Summary Bar -->
    <div class="pro-surface kpi-bar">
      <div class="kpi-brand">
        <div class="kpi-icon-badge">
          <el-icon :size="20"><Cpu /></el-icon>
        </div>
        <div>
          <div class="kpi-title">{{ $tp('其他设备') }}</div>
          <div class="kpi-subtitle">
            {{ $tp('统一纳管传感器、开关、梯控、工业网关等非视频 IoT 设备，支持主从拓扑、离线级联与影子控制') }}
          </div>
        </div>
      </div>

      <div class="kpi-metrics">
        <div class="kpi-stat">
          <span class="kpi-val">{{ summary.total || 0 }}</span>
          <span class="kpi-lbl">{{ $tp('设备总数') }}</span>
        </div>
        <div class="kpi-stat is-green">
          <span class="kpi-val">{{ summary.online || 0 }}</span>
          <span class="kpi-lbl">{{ $tp('在线') }}</span>
        </div>
        <div class="kpi-stat">
          <span class="kpi-val">{{ summary.mainCount || 0 }}</span>
          <span class="kpi-lbl">{{ $tp('主设备') }}</span>
        </div>
        <div class="kpi-stat is-amber">
          <span class="kpi-val">{{ summary.subCount || 0 }}</span>
          <span class="kpi-lbl">{{ $tp('子设备') }}</span>
        </div>
      </div>
    </div>

    <!-- Main Ledger Surface -->
    <div class="pro-surface">
      <div class="pro-toolbar">
        <div class="pro-toolbar-left">
          <el-button class="pro-btn-primary" @click="openRegisterDialog('')">
            <el-icon><Plus /></el-icon>
            <span>{{ $tp('注册设备') }}</span>
          </el-button>

          <div class="pro-pill-group">
            <button
              type="button"
              class="pro-pill-item"
              :class="{ 'is-active-filter': viewMode === 'tree' }"
              @click="switchViewMode('tree')"
            >
              <el-icon><Share /></el-icon>
              <span>{{ $tp('主从树形') }}</span>
            </button>
            <span class="pro-pill-divider" />
            <button
              type="button"
              class="pro-pill-item"
              :class="{ 'is-active-filter': viewMode === 'flat' }"
              @click="switchViewMode('flat')"
            >
              <el-icon><Grid /></el-icon>
              <span>{{ $tp('平铺列表') }}</span>
            </button>
          </div>
        </div>

        <div class="pro-toolbar-right">
          <el-select
            v-model="filters.productId"
            clearable
            filterable
            :placeholder="$tp('所属物模型')"
            style="width: 170px"
            @change="loadTree"
          >
            <el-option
              v-for="p in nonVideoProducts"
              :key="p.id"
              :label="p.name"
              :value="p.id"
            />
          </el-select>

          <el-select
            v-model="filters.nodeType"
            clearable
            :placeholder="$tp('节点类型')"
            style="width: 135px"
            @change="loadTree"
          >
            <el-option :label="$tp('联网主设备')" value="DIRECT" />
            <el-option :label="$tp('网关主设备')" value="GATEWAY" />
            <el-option :label="$tp('子设备')" value="SUB_DEVICE" />
          </el-select>

          <el-select
            v-model="filters.onlineStatus"
            clearable
            :placeholder="$tp('在线状态')"
            style="width: 115px"
            @change="loadTree"
          >
            <el-option :label="$tp('在线')" value="ONLINE" />
            <el-option :label="$tp('离线')" value="OFFLINE" />
            <el-option :label="$tp('未知')" value="UNKNOWN" />
          </el-select>

          <el-input
            v-model="filters.keyword"
            class="pro-search-pill"
            clearable
            :placeholder="$tp('搜索设备名称 / ID')"
            @keyup.enter="loadTree"
            @clear="loadTree"
          >
            <template #prefix>
              <el-icon><Search /></el-icon>
            </template>
          </el-input>

          <el-button class="pro-icon-btn" :title="$tp('刷新')" @click="loadTree">
            <el-icon><RefreshRight /></el-icon>
          </el-button>
        </div>
      </div>

      <el-alert
        v-if="loadError"
        :title="loadError"
        type="error"
        :closable="false"
        show-icon
        style="margin-bottom: 12px"
      />

      <el-table
        :key="`${viewMode}-${tableNonce}`"
        v-loading="loading"
        :data="tableData"
        row-key="deviceId"
        :tree-props="{ children: 'children' }"
        default-expand-all
        class="pro-table"
      >
        <el-table-column :label="$tp('设备名称 / 编号')" min-width="250">
          <template #default="{ row }">
            <div class="device-cell">
              <div class="device-title-line">
                <el-button link type="primary" class="device-name-link" @click="openControl(row.deviceId)">
                  {{ row.deviceName }}
                </el-button>
                <span class="depth-tag">L{{ row.depth || 1 }}</span>
              </div>
              <div class="pro-sub-text">{{ row.deviceId }}</div>
            </div>
          </template>
        </el-table-column>

        <el-table-column :label="$tp('物模型 / 协议')" min-width="175" show-overflow-tooltip>
          <template #default="{ row }">
            <div class="pro-two-line">
              <span class="pro-primary-text">{{ row.productName || row.productKey || '-' }}</span>
              <span class="pro-sub-text">{{ $tp(formatProtocol(row.protocolType)) }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column :label="$tp('节点角色')" width="120">
          <template #default="{ row }">
            <span class="pro-status-pill is-blue">{{ $tp(formatNodeType(row.nodeType)) }}</span>
          </template>
        </el-table-column>

        <el-table-column :label="$tp('在线状态')" width="100">
          <template #default="{ row }">
            <span
              class="pro-status-pill"
              :class="row.onlineStatus === 'ONLINE' ? 'is-green' : (row.onlineStatus === 'OFFLINE' ? 'is-gray' : 'is-amber')"
            >
              {{ $tp(formatOnlineStatus(row.onlineStatus)) }}
            </span>
          </template>
        </el-table-column>

        <el-table-column :label="$tp('所属主设备')" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <el-button
              v-if="row.parentDeviceId && !row.parentIsVideoDevice"
              link
              type="primary"
              size="small"
              @click="openControl(row.parentDeviceId)"
            >
              {{ row.parentDeviceName || row.parentDeviceId }}
            </el-button>
            <span v-else-if="row.parentDeviceId" class="muted-parent">
              {{ row.parentDeviceName ? `${row.parentDeviceName} (${row.parentDeviceId})` : row.parentDeviceId }}
            </span>
            <span v-else class="muted-dash">—</span>
          </template>
        </el-table-column>

        <el-table-column :label="$tp('子设备数')" width="96" align="center">
          <template #default="{ row }">
            <el-button
              v-if="(row.depth || 1) < 3"
              link
              type="primary"
              @click="openSubDrawer(row)"
            >
              {{ row.subDeviceCount || 0 }}
            </el-button>
            <span v-else class="muted-dash">{{ row.subDeviceCount || 0 }}</span>
          </template>
        </el-table-column>

        <el-table-column :label="$tp('位置 / 备注')" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ row.address || '-' }}</template>
        </el-table-column>

        <el-table-column :label="$tp('操作')" width="300" fixed="right" align="right">
          <template #default="{ row }">
            <div class="row-actions-inline">
              <el-button link type="primary" size="small" @click="openControl(row.deviceId)">
                {{ $tp('控制/影子') }}
              </el-button>
              <el-button
                v-if="(row.depth || 1) < 3"
                link
                type="primary"
                size="small"
                @click="openSubDrawer(row)"
              >
                {{ $tp('子设备') }}
              </el-button>
              <el-button link type="primary" size="small" @click="goDetail(row.deviceId)">
                {{ $tp('台账页') }}
              </el-button>
              <el-button
                v-if="row.parentDeviceId"
                link
                type="warning"
                size="small"
                @click="handleDetach(row)"
              >
                {{ $tp('解绑') }}
              </el-button>
              <el-button link type="danger" size="small" @click="handleDelete(row)">
                {{ $tp('删除') }}
              </el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- Register Device Dialog -->
    <el-dialog
      v-model="registerDialog.visible"
      :title="$tp('注册统一设备')"
      width="min(540px, 94vw)"
      class="pro-dialog"
      append-to-body
    >
      <el-form label-width="115px">
        <el-form-item :label="$tp('所属物模型')" required>
          <el-select
            v-model="registerDialog.form.productId"
            filterable
            style="width: 100%"
            :placeholder="$tp('请选择设备模型')"
            @change="onSelectRegisterProduct"
          >
            <el-option
              v-for="p in nonVideoProducts"
              :key="p.id"
              :label="`${p.name} (${formatNodeType(p.nodeType)} · ${formatProtocol(p.protocolType)})`"
              :value="p.id"
            />
          </el-select>
        </el-form-item>

        <el-form-item :label="$tp('节点角色')" required>
          <el-select v-model="registerDialog.form.nodeType" style="width: 100%">
            <el-option :label="$tp('联网主设备')" value="DIRECT" />
            <el-option :label="$tp('网关主设备')" value="GATEWAY" />
            <el-option :label="$tp('子设备')" value="SUB_DEVICE" />
          </el-select>
        </el-form-item>

        <el-form-item
          :label="$tp('所属主设备')"
          :required="registerDialog.form.nodeType === 'SUB_DEVICE'"
        >
          <el-select
            v-model="registerDialog.form.parentGatewayDeviceId"
            clearable
            filterable
            style="width: 100%"
            :placeholder="$tp('可选（可选择已有非视频主设备，子设备必选）')"
          >
            <el-option
              v-for="cand in parentCandidates"
              :key="cand.deviceId"
              :label="`${cand.deviceName} (${cand.deviceId}) · ${formatNodeType(cand.nodeType)}`"
              :value="cand.deviceId"
            />
          </el-select>
        </el-form-item>

        <el-form-item :label="$tp('设备名称')" required>
          <el-input v-model="registerDialog.form.deviceName" :placeholder="$tp('例如：配电房温湿度传感器-01')" />
        </el-form-item>

        <el-form-item :label="$tp('设备ID (可选)')">
          <el-input v-model="registerDialog.form.deviceId" :placeholder="$tp('留空将自动生成唯一 deviceId')" />
        </el-form-item>

        <el-form-item :label="$tp('安装位置')">
          <el-input v-model="registerDialog.form.address" :placeholder="$tp('例如：2F 机房北侧机柜')" />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button class="pro-btn-cancel" @click="registerDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" :loading="registerDialog.saving" @click="submitRegister">
          {{ $tp('确认注册') }}
        </el-button>
      </template>
    </el-dialog>

    <IotDeviceControlDrawer
      v-model="controlDrawer.visible"
      :device-id="controlDrawer.deviceId"
      @updated="loadTree"
    />

    <SubDeviceManagerDrawer
      v-model="subDrawer.visible"
      :parent-device="subDrawer.parentDevice"
      :exclude-video-candidates="true"
      @changed="onSubDevicesChanged"
    />
  </div>
</template>

<script setup>
import '@/assets/style/pro-design.scss'
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Cpu, Grid, Plus, RefreshRight, Search, Share } from '@element-plus/icons-vue'
import {
  deleteIotDevice,
  detachIotSubDevice,
  listIotDeviceTree,
  listIotProducts,
  registerIotDevice
} from '@/api/proIot'
import { invalidateSubDeviceIndex } from '@/utils/subDeviceIndexStore'
import { formatNodeType, formatOnlineStatus, formatProtocol } from '@/utils/proLabels'
import { translatePhrase as tp } from '@/i18n'
import IotDeviceControlDrawer from '@/components/IotDeviceControlDrawer.vue'
import SubDeviceManagerDrawer from '@/components/SubDeviceManagerDrawer.vue'

defineOptions({ name: 'OtherDevicesLedger' })

const router = useRouter()
const loading = ref(false)
const loadError = ref('')
const viewMode = ref('tree')
const tableNonce = ref(0)

const summary = ref({
  total: 0,
  online: 0,
  offline: 0,
  mainCount: 0,
  subCount: 0,
  videoCount: 0,
  otherCount: 0
})
const treeItems = ref([])
const flatItems = ref([])
const products = ref([])
const nonVideoDevices = ref([])

const filters = reactive({
  productId: '',
  nodeType: '',
  onlineStatus: '',
  keyword: ''
})

const registerDialog = reactive({
  visible: false,
  saving: false,
  form: {
    productId: '',
    nodeType: 'DIRECT',
    parentGatewayDeviceId: '',
    deviceName: '',
    deviceId: '',
    address: ''
  }
})

const controlDrawer = reactive({
  visible: false,
  deviceId: ''
})

const subDrawer = reactive({
  visible: false,
  parentDevice: {}
})

const tableData = computed(() => (viewMode.value === 'tree' ? treeItems.value : flatItems.value))

function isVideoProduct(prod) {
  if (!prod) return false
  const proto = String(prod.protocolType || '').toUpperCase()
  if (['GB28181', 'RTSP', 'ONVIF', 'ISUP', 'EHOME'].includes(proto)) return true
  if (String(prod.productKey || '').startsWith('VLS-AI-IPC')) return true
  try {
    const traits = Array.isArray(prod.traitCodes)
      ? prod.traitCodes
      : JSON.parse(String(prod.traitCodesJson || '[]'))
    if (Array.isArray(traits) && traits.includes('video_stream')) return true
  } catch { /* ignore malformed traits */ }
  return false
}

const nonVideoProducts = computed(() => products.value.filter(p => !isVideoProduct(p)))

const parentCandidates = computed(() => {
  return nonVideoDevices.value.filter((d) => {
    if (!d?.deviceId || d.isVideoDevice) return false
    const depth = d.depth || 1
    return depth < 3
  })
})

function switchViewMode(mode) {
  if (viewMode.value === mode) return
  viewMode.value = mode
  tableNonce.value++
}

async function loadMeta() {
  try {
    const [prodRes, treeRes] = await Promise.all([
      listIotProducts(),
      listIotDeviceTree({ excludeVideo: true })
    ])
    products.value = (Array.isArray(prodRes?.data) ? prodRes.data : [])
      .map(item => item?.product || item)
      .filter(Boolean)
    nonVideoDevices.value = Array.isArray(treeRes?.data?.flat) ? treeRes.data.flat : []
  } catch (err) {
    console.warn('loadMeta failed', err)
  }
}

async function loadTree() {
  loading.value = true
  loadError.value = ''
  try {
    const res = await listIotDeviceTree({
      productId: filters.productId || undefined,
      nodeType: filters.nodeType || undefined,
      onlineStatus: filters.onlineStatus || undefined,
      keyword: filters.keyword || undefined,
      excludeVideo: true
    })
    const data = res?.data || {}
    summary.value = { ...summary.value, ...(data.summary || {}) }
    treeItems.value = Array.isArray(data.items) ? data.items : []
    flatItems.value = Array.isArray(data.flat) ? data.flat : []
    tableNonce.value++
  } catch (err) {
    loadError.value = err?.response?.data?.msg || err?.message || tp('加载设备台账失败')
  } finally {
    loading.value = false
  }
}

async function openRegisterDialog(parentId = '') {
  await loadMeta()
  const available = nonVideoProducts.value
  const preferredProduct = available.find(p => p.nodeType !== 'SUB_DEVICE') || available[0]
  registerDialog.form = {
    productId: preferredProduct?.id || '',
    nodeType: parentId ? 'SUB_DEVICE' : (preferredProduct?.nodeType || 'DIRECT'),
    parentGatewayDeviceId: parentId || '',
    deviceName: '',
    deviceId: '',
    address: ''
  }
  registerDialog.visible = true
}

function onSelectRegisterProduct(productId) {
  const prod = nonVideoProducts.value.find(p => p.id === productId)
  if (prod?.nodeType && !registerDialog.form.parentGatewayDeviceId) {
    registerDialog.form.nodeType = prod.nodeType
  }
}

async function submitRegister() {
  if (!registerDialog.form.productId) {
    ElMessage.warning(tp('请选择所属物模型'))
    return
  }
  if (!registerDialog.form.deviceName.trim()) {
    ElMessage.warning(tp('请输入设备名称'))
    return
  }
  if (registerDialog.form.nodeType === 'SUB_DEVICE' && !registerDialog.form.parentGatewayDeviceId) {
    ElMessage.warning(tp('子设备必须绑定所属主设备'))
    return
  }
  registerDialog.saving = true
  try {
    await registerIotDevice({
      productId: registerDialog.form.productId,
      nodeType: registerDialog.form.nodeType,
      parentGatewayDeviceId: registerDialog.form.parentGatewayDeviceId || undefined,
      deviceName: registerDialog.form.deviceName.trim(),
      deviceId: registerDialog.form.deviceId?.trim() || undefined,
      address: registerDialog.form.address?.trim() || undefined
    })
    ElMessage.success(tp('设备注册成功'))
    invalidateSubDeviceIndex()
    registerDialog.visible = false
    await Promise.all([loadTree(), loadMeta()])
  } catch (err) {
    ElMessage.error(err?.response?.data?.msg || err?.message || tp('注册失败'))
  } finally {
    registerDialog.saving = false
  }
}

function openControl(deviceId) {
  if (!deviceId) return
  controlDrawer.deviceId = String(deviceId)
  controlDrawer.visible = true
}

function openSubDrawer(row) {
  if (!row?.deviceId) return
  subDrawer.parentDevice = {
    deviceId: row.deviceId,
    deviceName: row.deviceName || row.deviceId,
    protocol: '',
    ensured: true
  }
  subDrawer.visible = true
}

function goDetail(deviceId) {
  router.push(`/iot-devices/${encodeURIComponent(deviceId)}`)
}

async function handleDetach(row) {
  await ElMessageBox.confirm(
    tp('确认解除该子设备与所属主设备的绑定关系吗？'),
    tp('解绑确认'),
    { type: 'warning' }
  )
  await detachIotSubDevice(row.deviceId)
  invalidateSubDeviceIndex()
  ElMessage.success(tp('已解绑'))
  await Promise.all([loadTree(), loadMeta()])
}

function onSubDevicesChanged() {
  invalidateSubDeviceIndex()
  void Promise.all([loadTree(), loadMeta()])
}

async function handleDelete(row) {
  await ElMessageBox.confirm(
    tp('确认删除该设备吗？若仍存在下挂子设备将被安全拦截。'),
    tp('删除确认'),
    { type: 'warning' }
  )
  try {
    await deleteIotDevice(row.deviceId)
    invalidateSubDeviceIndex()
    ElMessage.success(tp('设备已删除'))
    await Promise.all([loadTree(), loadMeta()])
  } catch (err) {
    ElMessage.error(err?.response?.data?.msg || err?.message || tp('删除失败'))
  }
}

onMounted(async () => {
  await Promise.all([loadMeta(), loadTree()])
})
</script>

<style scoped>
.other-devices-page {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.kpi-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  flex-wrap: wrap;
}

.kpi-brand {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.kpi-icon-badge {
  width: 42px;
  height: 42px;
  border-radius: 12px;
  background: linear-gradient(135deg, #2563eb 0%, #38bdf8 100%);
  color: #fff;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.kpi-title {
  font-size: 16px;
  font-weight: 700;
  color: var(--pro-text-main, #0f172a);
}

.kpi-subtitle {
  margin-top: 2px;
  font-size: 12px;
  color: var(--pro-text-sub, #64748b);
}

.kpi-metrics {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.kpi-stat {
  min-width: 84px;
  padding: 8px 14px;
  border-radius: 10px;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
}

.kpi-stat.is-green {
  background: #f0fdf4;
  border-color: #bbf7d0;
}

.kpi-stat.is-blue {
  background: #eff6ff;
  border-color: #bfdbfe;
}

.kpi-stat.is-amber {
  background: #fffbeb;
  border-color: #fde68a;
}

.kpi-val {
  font-size: 18px;
  font-weight: 700;
  color: #0f172a;
  line-height: 1.2;
}

.kpi-lbl {
  font-size: 11px;
  color: #64748b;
  margin-top: 2px;
}

.device-cell {
  display: inline-flex;
  flex-direction: column;
  gap: 2px;
  vertical-align: middle;
}

.device-title-line {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.device-name-link {
  padding: 0;
  height: auto;
  font-weight: 600;
}

.depth-tag {
  font-size: 10px;
  font-weight: 700;
  padding: 1px 6px;
  border-radius: 999px;
  background: #eef2ff;
  color: #4338ca;
}

.muted-dash {
  color: #94a3b8;
}

.muted-parent {
  color: #64748b;
  font-size: 12px;
}

.row-actions-inline {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  flex-wrap: nowrap;
}
</style>
