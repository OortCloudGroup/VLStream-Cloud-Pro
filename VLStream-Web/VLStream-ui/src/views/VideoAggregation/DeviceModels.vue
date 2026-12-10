<template>
  <div class="pro-page">
    <div class="pro-surface">
      <div class="pro-toolbar">
        <div class="pro-toolbar-left">
          <el-button class="pro-btn-primary" @click="openCreateDialog">
            <el-icon><Plus /></el-icon>
            <span>{{ $tp('新建模型') }}</span>
          </el-button>

          <el-button class="pro-btn-soft" :loading="syncingCameras" @click="syncCameras">
            <el-icon><VideoCamera /></el-icon>
            <span>{{ $tp('一键同步 WVP 摄像机') }}</span>
          </el-button>
          <div class="pro-pill-group">
            <button type="button" class="pro-pill-item" @click="openTemplateDialog">
              <el-icon><Grid /></el-icon>
              <span>{{ $tp('元件库') }}</span>
            </button>
            <span class="pro-pill-divider" />
            <button
              type="button"
              class="pro-pill-item"
              :disabled="!selectedRows.length"
              @click="handleBatchDelete"
            >
              <el-icon><Delete /></el-icon>
              <span>{{ $tp('删除') }}</span>
            </button>
          </div>

          <el-select
            v-model="nodeTypeFilter"
            clearable
            :placeholder="$tp('节点类型')"
            style="width: 140px"
            @change="handleFilterChange"
          >
            <el-option :label="$tp('直连设备')" value="DIRECT" />
            <el-option :label="$tp('网关设备')" value="GATEWAY" />
            <el-option :label="$tp('子设备')" value="SUB_DEVICE" />
          </el-select>
        </div>

        <div class="pro-toolbar-right">
          <el-tooltip
            v-if="telemetryStore"
            placement="bottom"
            :content="`${$tp('存储模式')}: ${telemetryStore.activeMode || 'mysql'} · ${$tp('数据库')}: ${telemetryStore.database || 'MySQL'}${telemetryStore.lastError ? ' · ' + telemetryStore.lastError : ''}`"
          >
            <span class="pro-status-pill" :class="telemetryStore.tdengineHealthy ? 'is-green' : 'is-blue'">
              <span class="engine-dot" :class="{ 'is-live': telemetryStore.tdengineHealthy }" />
              {{ telemetryStore.tdengineHealthy
                ? `${$tp('TDengine 双写')} ${telemetryStore.tdengineVersion ? 'v' + telemetryStore.tdengineVersion : ''}`.trim()
                : $tp('MySQL 轻量时序') }}
            </span>
          </el-tooltip>
          <el-input
            v-model="keyword"
            class="pro-search-pill"
            clearable
            :placeholder="$tp('搜索模型名称 / ProductKey')"
            @keyup.enter="handleFilterChange"
            @clear="handleFilterChange"
          >
            <template #prefix>
              <el-icon><Search /></el-icon>
            </template>
          </el-input>
          <el-button class="pro-icon-btn" :title="$tp('刷新')" @click="loadProducts">
            <el-icon><RefreshRight /></el-icon>
          </el-button>
        </div>
      </div>

      <el-table
        v-loading="loading"
        :data="pagedProducts"
        class="pro-table"
        @selection-change="onSelectionChange"
      >
        <el-table-column type="selection" width="46" />
        <el-table-column type="index" :label="$tp('序号')" width="68" :index="rowIndex" />
        <el-table-column :label="$tp('模型图标')" width="96" align="center">
          <template #default="{ row }">
            <div class="pro-circular-icon">
              <img
                v-if="isImageUrl(row.product?.iconUrl)"
                :src="row.product.iconUrl"
                :alt="row.product?.name || 'model'"
              />
              <el-icon v-else :size="18">
                <component :is="resolveModelIcon(row.product)" />
              </el-icon>
            </div>
          </template>
        </el-table-column>

        <el-table-column :label="$tp('设备模型名称')" min-width="240">
          <template #default="{ row }">
            <div class="pro-two-line">
              <div class="model-name-row">
                <el-button link type="primary" class="model-link-btn" @click="goEditor(row.product.id)">
                  {{ row.product.name }}
                </el-button>
                <span class="pro-status-pill" :class="row.product.publishedVersion > 0 ? 'is-green' : 'is-gray'">
                  {{ row.product.publishedVersion > 0 ? `v${row.product.publishedVersion}` : $tp('草稿') }}
                </span>
              </div>
              <span class="pro-sub-text" :title="row.product.productKey">
                {{ $tp(formatNodeType(row.product.nodeType)) }} · {{ $tp(formatProtocol(row.product.protocolType)) }}
              </span>
            </div>
          </template>
        </el-table-column>

        <el-table-column :label="$tp('设备数')" width="110" align="center">
          <template #default="{ row }">
            <el-button link type="primary" class="count-link-btn" @click="openDeviceDrawer(row.product)">
              {{ row.deviceCount || 0 }}
            </el-button>
          </template>
        </el-table-column>

        <el-table-column :label="$tp('备注')" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ row.product.description || '-' }}</template>
        </el-table-column>

        <el-table-column :label="$tp('创作者')" width="120">
          <template #default="{ row }">{{ row.product.createBy || 'system' }}</template>
        </el-table-column>

        <el-table-column :label="$tp('创建时间')" width="160">
          <template #default="{ row }">{{ formatTime(row.product.createTime) }}</template>
        </el-table-column>

        <el-table-column :label="$tp('操作')" width="250" align="right" fixed="right">
          <template #default="{ row }">
            <div class="pro-row-actions">
              <el-button link type="primary" size="small" @click="handleSaveAsTemplate(row.product)">
                {{ $tp('另存为元件库元件') }}
              </el-button>
              <el-button link type="primary" :title="$tp('编辑')" @click="goEditor(row.product.id)">
                <el-icon><EditPen /></el-icon>
              </el-button>
              <el-button link type="primary" :title="$tp('设备台账')" @click="openDeviceDrawer(row.product)">
                <el-icon><Monitor /></el-icon>
              </el-button>
              <el-button link type="danger" :title="$tp('删除')" @click="handleDelete(row.product)">
                <el-icon><Delete /></el-icon>
              </el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <div class="pro-pagination">
        <span class="pro-pagination-total">{{ $tp('共') }} {{ products.length }} {{ $tp('条') }}</span>
        <el-pagination
          v-model:current-page="currentPage"
          v-model:page-size="pageSize"
          :page-sizes="[10, 20, 50]"
          :total="products.length"
          background
          layout="prev, pager, next, sizes"
        />
      </div>
    </div>

    <!-- Create Product Dialog (Option A: MasterGo Minimalist 2-field default + collapsible Advanced) -->
    <el-dialog
      v-model="createDialog.visible"
      :title="$tp('新建模型')"
      width="560px"
      class="pro-dialog"
      append-to-body
      destroy-on-close
    >
      <el-form label-width="110px">
        <el-form-item :label="$tp('模型名称')" required>
          <el-input v-model="createDialog.form.name" :placeholder="$tp('请输入设备模型名称')" />
        </el-form-item>
        <el-form-item :label="$tp('描述')">
          <div class="pro-ai-field-wrap">
            <div class="pro-ai-field-main">
              <el-input
                v-model="createDialog.form.description"
                type="textarea"
                :rows="5"
                maxlength="200"
                show-word-limit
                :placeholder="$tp('请输入模型描述')"
              />
            </div>
            <button
              type="button"
              class="pro-ai-btn"
              :disabled="createDialog.aiGenerating"
              :title="$tp('点击使用 OortCloud AI 一键生成描述')"
              @click="handleGenerateCreateDescription"
            >
              <el-icon v-if="createDialog.aiGenerating" class="is-loading"><Loading /></el-icon>
              <oort-svg-icon v-else width="14" height="14" name="ai" />
              <span>{{ createDialog.aiGenerating ? $tp('生成中') : 'AI' }}</span>
            </button>
          </div>
          <div class="pro-phrase-bar">
            <CommonExpressions :content="createDialog.form.description" @selectContent="onSelectCreatePhrase" />
          </div>
        </el-form-item>

        <button
          type="button"
          class="pro-advanced-toggle"
          @click="createDialog.showAdvanced = !createDialog.showAdvanced"
        >
          <el-icon><component :is="createDialog.showAdvanced ? ArrowDown : ArrowRight" /></el-icon>
          <span>{{ $tp('更多配置') }}</span>
          <span class="pro-advanced-summary">
            ({{ $tp(formatNodeType(createDialog.form.nodeType)) }} · {{ $tp(formatProtocol(createDialog.form.protocolType)) }} · {{ createDialog.selectedTraits.length }} {{ $tp('项预置能力') }})
          </span>
        </button>

        <div v-show="createDialog.showAdvanced" class="pro-advanced-box">
          <el-form-item :label="$tp('节点类型')">
            <el-select v-model="createDialog.form.nodeType" style="width: 100%" @change="changeNodeType">
              <el-option :label="$tp('直连设备')" value="DIRECT" />
              <el-option :label="$tp('网关设备')" value="GATEWAY" />
              <el-option :label="$tp('子设备')" value="SUB_DEVICE" />
            </el-select>
          </el-form-item>
          <el-alert :title="$tp(nodeGuidance[createDialog.form.nodeType])" type="info" :closable="false" />
          <el-form-item :label="$tp('接入协议')">
            <el-select v-model="createDialog.form.protocolType" style="width: 100%">
              <el-option
                v-for="opt in createProtocols"
                :key="opt.value"
                :label="$tp(opt.label)"
                :value="opt.value"
              />
            </el-select>
          </el-form-item>
          <el-form-item :label="$tp('预置能力模板')">
            <el-checkbox-group v-model="createDialog.selectedTraits">
              <el-checkbox v-for="t in traitOptions" :key="t.traitCode" :value="t.traitCode">
                {{ t.name }}
              </el-checkbox>
            </el-checkbox-group>
          </el-form-item>
        </div>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="createDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" :loading="createDialog.saving" @click="submitCreate">{{ $tp('确定') }}</el-button>
      </template>
    </el-dialog>

    <!-- Template Library Dialog -->
    <el-dialog
      v-model="templateDialog.visible"
      :title="$tp('官方与租户元件库')"
      width="780px"
      class="pro-dialog"
      append-to-body
    >
      <el-table v-loading="templateDialog.loading" :data="templateDialog.items" class="pro-table">
        <el-table-column prop="name" :label="$tp('模板名称')" min-width="180" />
        <el-table-column prop="nodeType" :label="$tp('节点类型')" width="120">
          <template #default="{ row }">{{ $tp(formatNodeType(row.nodeType)) }}</template>
        </el-table-column>
        <el-table-column prop="protocolType" :label="$tp('接入协议')" width="140">
          <template #default="{ row }">{{ $tp(formatProtocol(row.protocolType)) }}</template>
        </el-table-column>
        <el-table-column prop="description" :label="$tp('说明')" show-overflow-tooltip />
        <el-table-column :label="$tp('操作')" width="140" align="right">
          <template #default="{ row }">
            <el-button class="pro-btn-soft" size="small" @click="handleCloneTemplate(row)">
              {{ $tp('基于模板创建') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>

    <!-- Device Instance Ledger Drawer -->
    <el-drawer
      v-model="deviceDrawer.visible"
      :title="`${deviceDrawer.product?.name || ''} · ${$tp('统一设备台账')}`"
      size="68%"
      class="pro-drawer"
    >
      <div class="pro-toolbar">
        <div class="pro-toolbar-left">
          <el-button class="pro-btn-primary" @click="openRegisterDevice()">
            <el-icon><Plus /></el-icon>
            <span>{{ $tp('注册设备') }}</span>
          </el-button>
        </div>
        <div class="pro-toolbar-right">
          <el-button class="pro-icon-btn" :title="$tp('刷新')" @click="loadDrawerDevices">
            <el-icon><RefreshRight /></el-icon>
          </el-button>
        </div>
      </div>

      <el-table v-loading="deviceDrawer.loading" :data="deviceDrawer.devices" class="pro-table">
        <el-table-column prop="deviceName" :label="$tp('设备名称')" min-width="150" />
        <el-table-column prop="deviceId" :label="$tp('设备编号')" min-width="160" show-overflow-tooltip />
        <el-table-column prop="onlineStatus" :label="$tp('在线状态')" width="110">
          <template #default="{ row }">
            <span class="pro-status-pill" :class="row.onlineStatus === 'ONLINE' ? 'is-green' : 'is-gray'">
              {{ $tp(formatOnlineStatus(row.onlineStatus)) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="parentGatewayDeviceId" :label="$tp('所属网关')" width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ row.parentGatewayDeviceId || '-' }}</template>
        </el-table-column>
        <el-table-column :label="$tp('操作')" :width="deviceDrawer.product?.nodeType === 'GATEWAY' ? 245 : 170" align="right">
          <template #default="{ row }">
            <div class="pro-row-actions">
              <el-button v-if="deviceDrawer.product?.nodeType === 'GATEWAY'" link type="primary" @click="openRegisterDevice(row.deviceId)">{{ $tp('添加子设备') }}</el-button>
              <el-button link type="primary" size="small" @click="goDeviceDetail(row.deviceId)">
                {{ $tp('详情面板') }}
              </el-button>
              <el-button link type="danger" size="small" @click="handleDeleteDevice(row.deviceId)">
                {{ $tp('删除') }}
              </el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <el-dialog
        v-model="deviceDrawer.registerVisible"
        :title="$tp('注册统一设备')"
        width="480px"
        class="pro-dialog"
        append-to-body
      >
        <el-form label-width="115px">
          <el-form-item v-if="deviceDrawer.childMode" :label="$tp('子设备模型')" required>
            <el-select v-model="deviceDrawer.childProductId" filterable>
              <el-option v-for="item in deviceDrawer.childProducts" :key="item.id" :label="item.name" :value="item.id" />
            </el-select>
          </el-form-item>
          <el-form-item v-if="deviceDrawer.childMode" :label="$tp('所属网关')">{{ deviceDrawer.form.parentGatewayDeviceId }}</el-form-item>
          <el-form-item :label="$tp('设备名称')" required>
            <el-input v-model="deviceDrawer.form.deviceName" />
          </el-form-item>
          <el-form-item :label="$tp('设备ID (可选)')">
            <el-input v-model="deviceDrawer.form.deviceId" :placeholder="$tp('留空将自动生成唯一 deviceId')" />
          </el-form-item>
          <el-form-item v-if="deviceDrawer.product?.nodeType === 'SUB_DEVICE'" :label="$tp('所属网关ID')">
            <el-select v-model="deviceDrawer.form.parentGatewayDeviceId" clearable style="width: 100%">
              <el-option
                v-for="gw in gatewayOptions"
                :key="gw.deviceId"
                :label="`${gw.deviceName} (${gw.deviceId})`"
                :value="gw.deviceId"
              />
            </el-select>
          </el-form-item>
          <el-form-item :label="$tp('安装位置')">
            <el-input v-model="deviceDrawer.form.address" />
          </el-form-item>
        </el-form>
        <template #footer>
          <el-button class="pro-btn-cancel" @click="deviceDrawer.registerVisible = false">{{ $tp('取消') }}</el-button>
          <el-button class="pro-btn-confirm" :loading="deviceDrawer.saving" @click="submitRegisterDevice">{{ $tp('确认注册') }}</el-button>
        </template>
      </el-dialog>
    </el-drawer>
  </div>
</template>

<script setup>
import '@/assets/style/pro-design.scss'
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  ArrowDown,
  ArrowRight,
  Connection,
  Cpu,
  Delete,
  EditPen,
  Grid,
  Loading,
  Monitor,
  Plus,
  RefreshRight,
  Search,
  SwitchButton,
  VideoCamera
} from '@element-plus/icons-vue'
import {
  cloneIotTemplate,
  createIotProduct,
  deleteIotDevice,
  deleteIotProduct,
  generateIotModelDescriptionWithOortCloud,
  getTelemetryStoreStatus,
  listIotDevices,
  listIotProducts,
  listIotTemplates,
  listIotTraits,
  registerIotDevice,
  syncWvpCameras,
  saveIotProductAsTemplate
} from '@/api/proIot'
import {
  PROTOCOL_OPTIONS,
  formatNodeType,
  formatOnlineStatus,
  formatProtocol
} from '@/utils/proLabels'
import CommonExpressions from '@/components/commonExpressions.vue'
import { translatePhrase as tp } from '@/i18n'

defineOptions({ name: 'DeviceModelsCatalog' })

const router = useRouter()
const loading = ref(false)
const keyword = ref('')
const nodeTypeFilter = ref('')
const products = ref([])
const selectedRows = ref([])
const currentPage = ref(1)
const pageSize = ref(10)
const traitOptions = ref([])
const gatewayOptions = ref([])
const telemetryStore = ref(null)

const pagedProducts = computed(() => {
  const start = (currentPage.value - 1) * pageSize.value
  return products.value.slice(start, start + pageSize.value)
})

function rowIndex(idx) {
  return (currentPage.value - 1) * pageSize.value + idx + 1
}

function isImageUrl(val) {
  return typeof val === 'string' && (val.startsWith('http://') || val.startsWith('https://') || val.startsWith('data:image/') || val.startsWith('/'))
}

function resolveModelIcon(product) {
  const key = String(product?.iconUrl || '').toLowerCase()
  if (key.includes('camera') || key.includes('ipc') || key.includes('ptz')) return VideoCamera
  if (key.includes('gateway')) return Connection
  if (key.includes('switch')) return SwitchButton
  if (product?.nodeType === 'GATEWAY') return Connection
  if (product?.nodeType === 'SUB_DEVICE') return SwitchButton
  if (String(product?.protocolType || '').includes('GB') || String(product?.protocolType || '').includes('RTSP')) {
    return VideoCamera
  }
  return Cpu
}

const createDialog = reactive({
  visible: false,
  saving: false,
  showAdvanced: false,
  aiGenerating: false,
  selectedTraits: ['basic_hardware'],
  form: {
    name: '',
    nodeType: 'DIRECT',
    protocolType: 'VLS_MQTT_V3',
    description: ''
  }
})

const nodeGuidance = {
    DIRECT: '直连设备可直接通过 MQTT / 国标 / RTSP 等协议直连平台上报数据与音视频流。',
    GATEWAY: '网关设备作为边缘聚合节点直连云端，并可在设备台账/详情页中下挂并代理多个子设备。',
    SUB_DEVICE: '子设备不独立直连云端，需通过所属网关设备代理通信；创建具体子设备时必须绑定一台网关。'
}
const createProtocols = computed(() => createDialog.form.nodeType === 'DIRECT' ? PROTOCOL_OPTIONS :
  [...PROTOCOL_OPTIONS.filter(option => ['VLS_MQTT_V3', 'TCP_RAW', 'HTTP_JSON'].includes(option.value)), { value: 'MODBUS', label: 'Modbus' }])
function changeNodeType() {
  createDialog.showAdvanced = true
  if (!createProtocols.value.some(option => option.value === createDialog.form.protocolType)) createDialog.form.protocolType = 'VLS_MQTT_V3'
}
const syncingCameras = ref(false)
async function syncCameras() {
  syncingCameras.value = true
  try {
    const { data } = await syncWvpCameras()
    const created = data.created ?? data.createdCount
    const updated = data.updated ?? data.updatedCount
    const total = data.synced ?? data.syncedCount ?? (created != null && updated != null ? Number(created) + Number(updated) : '—')
    ElMessage.success(`${tp('已同步')}: ${total} · ${tp('新增')}: ${created ?? '—'} · ${tp('更新')}: ${updated ?? '—'}`)
    await loadProducts()
  } finally { syncingCameras.value = false }
}

const templateDialog = reactive({
  visible: false,
  loading: false,
  items: []
})

const deviceDrawer = reactive({
  visible: false,
  loading: false,
  saving: false,
  registerVisible: false,
  childMode: false, childProductId: null, childProducts: [],
  product: null,
  devices: [],
  form: {
    deviceName: '',
    deviceId: '',
    parentGatewayDeviceId: '',
    address: ''
  }
})

function formatTime(val) {
  return val ? String(val).replace('T', ' ').slice(0, 16) : '-'
}

function onSelectionChange(rows) {
  selectedRows.value = Array.isArray(rows) ? rows : []
}

function handleFilterChange() {
  currentPage.value = 1
  void loadProducts()
}

async function loadProducts() {
  loading.value = true
  try {
    const res = await listIotProducts({
      keyword: keyword.value || undefined,
      nodeType: nodeTypeFilter.value || undefined
    })
    products.value = Array.isArray(res?.data) ? res.data : []
    const maxPage = Math.max(1, Math.ceil(products.value.length / pageSize.value))
    if (currentPage.value > maxPage) currentPage.value = maxPage
  } finally {
    loading.value = false
  }
}

function openCreateDialog() {
  createDialog.form = { name: '', nodeType: 'DIRECT', protocolType: 'VLS_MQTT_V3', description: '' }
  createDialog.selectedTraits = ['basic_hardware']
  createDialog.showAdvanced = false
  createDialog.aiGenerating = false
  createDialog.visible = true
}

async function handleGenerateCreateDescription() {
  if (!createDialog.form.name.trim()) {
    ElMessage.warning(tp('请输入设备模型名称'))
    return
  }
  createDialog.aiGenerating = true
  try {
    const res = await generateIotModelDescriptionWithOortCloud({
      name: createDialog.form.name.trim(),
      nodeType: createDialog.form.nodeType,
      protocolType: createDialog.form.protocolType,
      traitCodes: createDialog.selectedTraits,
      existingText: createDialog.form.description,
      maxLength: 200,
      scene: 'CREATE_DESCRIPTION'
    })
    if (res?.data?.text) {
      createDialog.form.description = res.data.text
      ElMessage.success(tp('已通过 OortCloud 生成描述'))
    }
  } catch (err) {
    const msg = String(err?.message || '')
    ElMessage.warning(
      msg.includes('OortCloud')
        ? tp('请先点击右上角 OortCloud 完成登录授权，或在「大模型管理」中授权 OortCloud')
        : (msg || tp('生成描述失败'))
    )
  } finally {
    createDialog.aiGenerating = false
  }
}

async function submitCreate() {
  if (!createDialog.form.name.trim()) {
    ElMessage.warning(tp('请输入设备模型名称'))
    return
  }
  createDialog.saving = true
  try {
    const res = await createIotProduct({
      ...createDialog.form,
      traitCodesJson: JSON.stringify(createDialog.selectedTraits)
    })
    ElMessage.success(tp('设备模型创建成功'))
    createDialog.visible = false
    await loadProducts()
    if (res?.data?.id) {
      goEditor(res.data.id)
    }
  } finally {
    createDialog.saving = false
  }
}

async function openTemplateDialog() {
  templateDialog.visible = true
  templateDialog.loading = true
  try {
    const res = await listIotTemplates()
    templateDialog.items = Array.isArray(res?.data) ? res.data : []
  } finally {
    templateDialog.loading = false
  }
}

async function handleCloneTemplate(tpl) {
  const res = await cloneIotTemplate(tpl.id)
  ElMessage.success(tp('已从模板克隆创建设备模型'))
  templateDialog.visible = false
  await loadProducts()
  if (res?.data?.id) {
    goEditor(res.data.id)
  }
}

async function handleSaveAsTemplate(product) {
  await saveIotProductAsTemplate(product.id)
  ElMessage.success(tp('已另存为元件库模板'))
}

async function handleDelete(product) {
  await ElMessageBox.confirm(tp('确认删除该设备模型吗？'), tp('删除确认'), { type: 'warning' })
  await deleteIotProduct(product.id)
  ElMessage.success(tp('已删除'))
  await loadProducts()
}

async function handleBatchDelete() {
  if (!selectedRows.value.length) return
  await ElMessageBox.confirm(tp('确认删除选中的设备模型吗？'), tp('删除确认'), { type: 'warning' })
  for (const row of selectedRows.value) {
    if (row?.product?.id) {
      await deleteIotProduct(row.product.id)
    }
  }
  selectedRows.value = []
  ElMessage.success(tp('批量删除成功'))
  await loadProducts()
}

function goEditor(id) {
  router.push(`/device-models/${encodeURIComponent(id)}/edit`)
}

function goDeviceDetail(deviceId) {
  router.push(`/iot-devices/${encodeURIComponent(deviceId)}`)
}

async function openDeviceDrawer(product) {
  deviceDrawer.product = product
  deviceDrawer.visible = true
  await loadDrawerDevices()
}

async function loadDrawerDevices() {
  if (!deviceDrawer.product) return
  deviceDrawer.loading = true
  try {
    const res = await listIotDevices({ productId: deviceDrawer.product.id })
    deviceDrawer.devices = Array.isArray(res?.data) ? res.data : []
  } finally {
    deviceDrawer.loading = false
  }
}

async function openRegisterDevice(parentGatewayDeviceId = '') {
  deviceDrawer.childMode = Boolean(parentGatewayDeviceId)
  deviceDrawer.childProductId = null
  deviceDrawer.form = { deviceName: '', deviceId: '', parentGatewayDeviceId, address: '' }
  if (deviceDrawer.childMode) {
    const { data } = await listIotProducts({ nodeType: 'SUB_DEVICE' })
    deviceDrawer.childProducts = (data || []).map(item => item?.product || item).filter(item => item?.nodeType === 'SUB_DEVICE')
  }
  if (deviceDrawer.product?.nodeType === 'SUB_DEVICE') {
    const res = await listIotDevices({ nodeType: 'GATEWAY' })
    gatewayOptions.value = Array.isArray(res?.data) ? res.data : []
  }
  deviceDrawer.registerVisible = true
}

async function submitRegisterDevice() {
  if (!deviceDrawer.form.deviceName.trim()) {
    ElMessage.warning(tp('请输入设备名称'))
    return
  }
  if (deviceDrawer.childMode && !deviceDrawer.childProductId) return ElMessage.warning(tp('请选择子设备模型'))
  if (deviceDrawer.product.nodeType === 'SUB_DEVICE' && !deviceDrawer.form.parentGatewayDeviceId) return ElMessage.warning(tp('请选择所属网关'))
  deviceDrawer.saving = true
  try {
    await registerIotDevice({
      productId: deviceDrawer.childMode ? deviceDrawer.childProductId : deviceDrawer.product.id,
      nodeType: deviceDrawer.childMode ? 'SUB_DEVICE' : deviceDrawer.product.nodeType,
      ...deviceDrawer.form
    })
    ElMessage.success(tp('设备注册成功'))
    deviceDrawer.registerVisible = false
    await loadDrawerDevices()
    await loadProducts()
  } finally {
    deviceDrawer.saving = false
  }
}

function onSelectCreatePhrase(phrase) {
  const text = String(phrase || '').trim()
  if (!text) return
  createDialog.form.description = text.slice(0, 200)
}

async function handleDeleteDevice(deviceId) {
  await ElMessageBox.confirm(tp('确认删除该设备吗？'), tp('删除确认'), { type: 'warning' })
  await deleteIotDevice(deviceId)
  ElMessage.success(tp('设备已删除'))
  await loadDrawerDevices()
  await loadProducts()
}

onMounted(async () => {
  void loadProducts()
  try {
    const [traitsRes, storeRes] = await Promise.allSettled([listIotTraits(), getTelemetryStoreStatus()])
    traitOptions.value = traitsRes.status === 'fulfilled' && Array.isArray(traitsRes.value?.data) ? traitsRes.value.data : []
    telemetryStore.value = storeRes.status === 'fulfilled' ? (storeRes.value?.data || null) : null
  } catch {
    traitOptions.value = []
  }
})
</script>

<style scoped>
.model-name-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.model-link-btn {
  font-weight: 500;
  padding: 0;
  height: auto;
}

.count-link-btn {
  font-weight: 600;
  font-size: 14px;
}

.engine-dot {
  display: inline-block;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #2468f2;
  margin-right: 5px;
}

.engine-dot.is-live {
  background: #16a34a;
  box-shadow: 0 0 0 3px rgba(22, 163, 74, 0.18);
}

.pro-phrase-bar {
  margin-top: 8px;
  width: 100%;
}

.pro-phrase-bar :deep(.add_common_btn) {
  margin-top: 4px;
  background: #eef4ff;
  border-color: #dbeafe;
  color: #2468f2;
  font-weight: 500;
}

.pro-phrase-bar :deep(.add_common_btn.disabled) {
  background: #eef4ff;
  border-color: #dbeafe;
  color: #6096f6;
  opacity: 0.78;
}

.pro-phrase-bar :deep(.common_content) {
  background: #eef4ff;
  color: #2468f2;
  padding: 2px 10px;
}
</style>
