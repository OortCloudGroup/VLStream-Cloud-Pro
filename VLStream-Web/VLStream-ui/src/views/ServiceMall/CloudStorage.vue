<template>
  <div class="pro-page">
    <!-- 4 MasterGo KPI Cards (with §3 fixed unit: 台 & real storage bytes) -->
    <div class="pro-kpi-grid cols-4">
      <div class="pro-kpi-card">
        <div class="pro-kpi-badge tone-blue"><el-icon><Monitor /></el-icon></div>
        <div>
          <div class="pro-kpi-label">{{ $tp('已开通设备') }}</div>
          <div class="pro-kpi-value-row">
            <span class="pro-kpi-value">{{ summary.activatedDeviceCount }}</span>
            <span class="pro-kpi-unit">{{ $tp('台') }}</span>
          </div>
        </div>
      </div>

      <div class="pro-kpi-card">
        <div class="pro-kpi-badge tone-green"><el-icon><CircleCheck /></el-icon></div>
        <div>
          <div class="pro-kpi-label">{{ $tp('服务中') }}</div>
          <div class="pro-kpi-value-row">
            <span class="pro-kpi-value">{{ summary.activeServiceCount }}</span>
            <span class="pro-kpi-unit">{{ $tp('台') }}</span>
          </div>
        </div>
      </div>

      <div class="pro-kpi-card">
        <div class="pro-kpi-badge tone-amber"><el-icon><Warning /></el-icon></div>
        <div>
          <div class="pro-kpi-label">{{ $tp('即将到期') }}</div>
          <div class="pro-kpi-value-row">
            <span class="pro-kpi-value">{{ summary.expiringSoonCount }}</span>
            <span class="pro-kpi-unit">{{ $tp('台') }}</span>
          </div>
        </div>
      </div>

      <div class="pro-kpi-card">
        <div class="pro-kpi-badge tone-purple"><el-icon><Cloudy /></el-icon></div>
        <div>
          <div class="pro-kpi-label">{{ $tp('录像存储量') }}</div>
          <div class="pro-kpi-value-row">
            <span class="pro-kpi-value">{{ formattedStorage.num }}</span>
            <span class="pro-kpi-unit">{{ formattedStorage.unit }}</span>
          </div>
        </div>
      </div>
    </div>

    <div class="pro-surface policy-strip">
      <el-switch :model-value="Number(policy?.enforceRecordingEntitlement || 0)" :active-value="1" :inactive-value="0" :active-text="$tp('录像权益强制门禁')" :disabled="!policy || policyBusy" @change="savePolicy('enforceRecordingEntitlement', $event)" />
      <el-switch :model-value="Number(policy?.enforceRetentionLimit || 0)" :active-value="1" :inactive-value="0" :active-text="$tp('录像保留天数上限校验')" :disabled="!policy || policyBusy" @change="savePolicy('enforceRetentionLimit', $event)" />
      <el-button v-if="!policy && !policyBusy" link @click="loadPolicy">{{ $tp('刷新') }}</el-button>
      <el-button @click="openArchive">{{ $tp('OSS 录像归档记录') }}</el-button>
    </div>
    <el-drawer v-model="archiveVisible" :title="$tp('OSS 录像归档记录')" size="min(920px, 95vw)" append-to-body>
      <div class="pro-toolbar"><el-button type="primary" :loading="archiveBusy" @click="archiveAction(true)">{{ $tp('扫描并归档 OSS') }}</el-button><el-button :disabled="archiveBusy" @click="archiveAction(false)">{{ $tp('刷新') }}</el-button></div>
      <el-table :data="archiveLogs" v-loading="archiveBusy" class="pro-table">
        <el-table-column prop="deviceId" :label="$tp('设备编号')" min-width="125" show-overflow-tooltip />
        <el-table-column prop="ossObjectKey" :label="$tp('OSS 对象键')" min-width="125" show-overflow-tooltip />
        <el-table-column prop="sizeBytes" :label="$tp('大小（字节）')" min-width="125" show-overflow-tooltip />
        <el-table-column :label="$tp('状态')" min-width="145"><template #default="{ row }">{{ $tp(formatArchiveStatus(row.status)) }}</template></el-table-column>
        <el-table-column prop="errorMessage" :label="$tp('错误信息')" min-width="140" show-overflow-tooltip />
        <el-table-column prop="archivedAt" :label="$tp('归档时间')" min-width="160" show-overflow-tooltip />
      </el-table>
    </el-drawer>
    <div class="pro-surface">
      <DeviceClassificationLayout
        protocol-type="VLSTREAM"
        :show-assignment="false"
        readonly
        @filter-change="onTreeFilterChange"
      >
        <div class="pro-toolbar">
          <div class="pro-toolbar-left">
            <el-button class="pro-btn-primary" @click="openSubscribeDialog">
              <el-icon><Plus /></el-icon>
              <span>{{ $tp('开通云存储') }}</span>
            </el-button>
            <el-select
              v-model="statusFilter"
              clearable
              :placeholder="$tp('状态筛选')"
              style="width: 140px"
              @change="handleFilterChange"
            >
              <el-option :label="$tp('服务中')" value="ACTIVE" />
              <el-option :label="$tp('试用中')" value="TRIAL" />
              <el-option :label="$tp('即将到期')" value="EXPIRING_SOON" />
              <el-option :label="$tp('已停用')" value="SUSPENDED" />
              <el-option :label="$tp('已过期')" value="EXPIRED" />
            </el-select>
          </div>

          <div class="pro-toolbar-right">
            <el-input
              v-model="keyword"
              class="pro-search-pill"
              clearable
              :placeholder="$tp('搜索设备名称 / License')"
              @keyup.enter="handleFilterChange"
              @clear="handleFilterChange"
            >
              <template #prefix><el-icon><Search /></el-icon></template>
            </el-input>
            <el-button class="pro-icon-btn" :title="$tp('刷新')" @click="loadAll">
              <el-icon><RefreshRight /></el-icon>
            </el-button>
          </div>
        </div>

        <el-table v-loading="loading" :data="pagedRows" class="pro-table">
          <el-table-column type="selection" width="46" />
          <el-table-column type="index" :label="$tp('序号')" width="68" :index="rowIndex" />
          <el-table-column :label="$tp('设备')" min-width="210">
            <template #default="{ row }">
              <div class="device-row-cell">
                <div class="pro-circular-icon">
                  <el-icon :size="16"><VideoCamera /></el-icon>
                </div>
                <div class="pro-two-line">
                  <span class="pro-primary-text">{{ row.deviceName || $tp('待绑定设备') }}</span>
                  <span class="pro-sub-text">{{ row.deviceId || '-' }}</span>
                </div>
              </div>
            </template>
          </el-table-column>

          <el-table-column prop="licenseCode" label="License" min-width="160" />

          <el-table-column prop="regionName" :label="$tp('所在区域')" min-width="120">
            <template #default="{ row }">{{ row.regionName || '-' }}</template>
          </el-table-column>

          <el-table-column :label="$tp('套餐类型')" min-width="170" show-overflow-tooltip>
            <template #default="{ row }">
              <div class="pro-two-line">
                <span class="pro-primary-text">{{ row.planLabel || '-' }}</span>
                <span class="pro-sub-text">{{ $tp('云端录像存储') }}</span>
              </div>
            </template>
          </el-table-column>

          <el-table-column :label="$tp('状态')" width="110">
            <template #default="{ row }">
              <span class="pro-status-pill" :class="statusPillClass(row.status)">
                {{ $tp(statusLabel(row.status)) }}
              </span>
            </template>
          </el-table-column>

          <el-table-column :label="$tp('生效日期')" width="120">
            <template #default="{ row }">{{ formatDate(row.effectiveAt) }}</template>
          </el-table-column>

          <el-table-column :label="$tp('到期时间')" width="120">
            <template #default="{ row }">{{ formatDate(row.expiresAt) }}</template>
          </el-table-column>

          <el-table-column :label="$tp('操作')" width="210" align="right" fixed="right">
            <template #default="{ row }">
              <div class="pro-row-actions">
                <el-button link type="primary" size="small" @click="openBindDialog(row)">
                  {{ $tp('绑定设备') }}
                </el-button>
                <el-button link type="primary" size="small" @click="handleRenew(row)">
                  {{ $tp('续费') }}
                </el-button>
                <el-button
                  v-if="row.status !== 'SUSPENDED' && row.status !== 'EXPIRED'"
                  link
                  type="danger"
                  size="small"
                  @click="handleToggleStatus(row, 'SUSPENDED')"
                >
                  {{ $tp('停用') }}
                </el-button>
                <el-button
                  v-else-if="row.status === 'SUSPENDED'"
                  link
                  type="success"
                  size="small"
                  @click="handleToggleStatus(row, 'ACTIVE')"
                >
                  {{ $tp('启用') }}
                </el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>

        <div class="pro-pagination">
          <span class="pro-pagination-total">{{ $tp('共') }} {{ rows.length }} {{ $tp('条') }}</span>
          <el-pagination
            v-model:current-page="currentPage"
            v-model:page-size="pageSize"
            :page-sizes="[10, 20, 50]"
            :total="rows.length"
            background
            layout="prev, pager, next, sizes"
          />
        </div>
      </DeviceClassificationLayout>
    </div>

    <el-dialog
      v-model="subscribeDialog.visible"
      :title="$tp('开通云存储套餐')"
      width="520px"
      class="pro-dialog"
      append-to-body
    >
      <el-form label-width="100px">
        <el-form-item :label="$tp('选择套餐')">
          <el-select v-model="subscribeDialog.skuCode" style="width: 100%">
            <el-option v-for="sku in catalog" :key="sku.skuCode" :label="sku.name" :value="sku.skuCode" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$tp('开通方式')">
          <el-radio-group v-model="subscribeDialog.grantMode">
            <el-radio value="FREE_TRIAL">{{ $tp('免费试用') }}</el-radio>
            <el-radio value="PAID_OORTCLOUD">{{ $tp('标准订购') }}</el-radio>
            <el-radio value="ADMIN_GRANT">{{ $tp('管理员授信') }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item :label="$tp('绑定设备')">
          <el-select v-model="subscribeDialog.deviceId" clearable filterable :placeholder="$tp('可选：立即绑定一台设备')" style="width: 100%">
            <el-option v-for="d in deviceOptions" :key="d.deviceId" :label="`${d.deviceName} (${d.deviceId})`" :value="d.deviceId" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$tp('开通数量')">
          <el-input-number v-model="subscribeDialog.quantity" :min="1" :max="50" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="subscribeDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" :loading="subscribeDialog.saving" @click="submitSubscribe">{{ $tp('确认开通') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="bindDialog.visible"
      :title="$tp('绑定云存储设备')"
      width="480px"
      class="pro-dialog"
      append-to-body
    >
      <el-form label-width="96px">
        <el-form-item :label="$tp('选择设备')">
          <el-select v-model="bindDialog.deviceId" filterable allow-create style="width: 100%" @change="onBindDeviceSelect">
            <el-option v-for="d in deviceOptions" :key="d.deviceId" :label="`${d.deviceName} (${d.deviceId})`" :value="d.deviceId" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$tp('设备名称')">
          <el-input v-model="bindDialog.deviceName" />
        </el-form-item>
        <el-form-item :label="$tp('所在区域')">
          <el-input v-model="bindDialog.regionName" :placeholder="$tp('如：深圳市/罗湖区')" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="bindDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" :loading="bindDialog.saving" @click="submitBind">{{ $tp('保存绑定') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import '@/assets/style/pro-design.scss'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { CircleCheck, Cloudy, Monitor, Plus, RefreshRight, Search, VideoCamera, Warning } from '@element-plus/icons-vue'
import DeviceClassificationLayout from '@/components/DeviceClassificationLayout/index.vue'
import {
  bindCloudStorageDevice,
  createMallOrder,
  getCloudStorageDevices,
  getCloudStorageSummary,
  getCloudStorageGatePolicy,
  updateCloudStorageGatePolicy,
  getCloudStorageArchiveLogs,
  runCloudStorageArchive,
  getMallCatalog,
  renewCloudStorageEntitlement,
  updateCloudStorageStatus
} from '@/api/proMall'
import { getVlsDeviceCatalog } from '@/api/vlsDeviceCatalog'
import { formatArchiveStatus } from '@/utils/proLabels'
import { translatePhrase as tp } from '@/i18n'

defineOptions({ name: 'ServiceMallCloudStorage' })

const loading = ref(false)
const keyword = ref('')
const statusFilter = ref('')
const regionFilter = ref('')
const rows = ref([])
const currentPage = ref(1)
const pageSize = ref(10)
const catalog = ref([])
const deviceOptions = ref([])

const summary = ref({
  activatedDeviceCount: 0,
  activeServiceCount: 0,
  expiringSoonCount: 0,
  totalStorageBytes: 0
})

const subscribeDialog = reactive({
  visible: false,
  saving: false,
  skuCode: 'CS-7D-1080P',
  grantMode: 'FREE_TRIAL',
  deviceId: '',
  quantity: 1
})

const bindDialog = reactive({
  visible: false,
  saving: false,
  entitlementId: '',
  deviceId: '',
  deviceName: '',
  regionName: ''
})

const pagedRows = computed(() => {
  const start = (currentPage.value - 1) * pageSize.value
  return rows.value.slice(start, start + pageSize.value)
})

const formattedStorage = computed(() => {
  const num = Number(summary.value.totalStorageBytes || 0)
  if (num >= 1024 ** 4) return { num: (num / (1024 ** 4)).toFixed(2), unit: 'TB' }
  if (num >= 1024 ** 3) return { num: (num / (1024 ** 3)).toFixed(2), unit: 'GB' }
  return { num: (num / (1024 ** 2)).toFixed(1), unit: 'MB' }
})

function rowIndex(idx) {
  return (currentPage.value - 1) * pageSize.value + idx + 1
}

function formatDate(val) {
  return val ? String(val).slice(0, 10) : '-'
}

function statusLabel(status) {
  return {
    ACTIVE: '服务中',
    TRIAL: '试用中',
    EXPIRING_SOON: '即将到期',
    GRACE_PERIOD: '宽限期',
    SUSPENDED: '已停用',
    EXPIRED: '已过期'
  }[status] || status
}

function statusPillClass(status) {
  return {
    ACTIVE: 'is-green',
    TRIAL: 'is-blue',
    EXPIRING_SOON: 'is-amber',
    GRACE_PERIOD: 'is-amber',
    SUSPENDED: 'is-gray',
    EXPIRED: 'is-red'
  }[status] || 'is-gray'
}

function onTreeFilterChange(filter) {
  regionFilter.value = filter?.categoryName && filter.categoryName !== '全部' ? filter.categoryName : ''
  handleFilterChange()
}

function handleFilterChange() {
  currentPage.value = 1
  void loadList()
}

async function loadSummary() {
  const res = await getCloudStorageSummary()
  if (res?.data) summary.value = { ...summary.value, ...res.data }
}

async function loadList() {
  loading.value = true
  try {
    const res = await getCloudStorageDevices({
      keyword: keyword.value || undefined,
      region: regionFilter.value || undefined,
      status: statusFilter.value || undefined
    })
    rows.value = Array.isArray(res?.data) ? res.data : []
    const maxPage = Math.max(1, Math.ceil(rows.value.length / pageSize.value))
    if (currentPage.value > maxPage) currentPage.value = maxPage
  } finally {
    loading.value = false
  }
}

async function loadAll() {
  await Promise.allSettled([loadSummary(), loadList()])
}

async function openSubscribeDialog() {
  if (!catalog.value.length) {
    const res = await getMallCatalog('CLOUD_STORAGE')
    catalog.value = Array.isArray(res?.data) ? res.data : []
    if (catalog.value.length) subscribeDialog.skuCode = catalog.value[0].skuCode
  }
  subscribeDialog.visible = true
}

async function submitSubscribe() {
  subscribeDialog.saving = true
  try {
    const dev = deviceOptions.value.find(d => d.deviceId === subscribeDialog.deviceId)
    await createMallOrder({
      skuCode: subscribeDialog.skuCode,
      grantMode: subscribeDialog.grantMode,
      quantity: subscribeDialog.quantity,
      deviceId: subscribeDialog.deviceId || undefined,
      deviceName: dev?.deviceName || undefined
    })
    ElMessage.success(tp('云存储套餐开通成功'))
    subscribeDialog.visible = false
    await loadAll()
  } finally {
    subscribeDialog.saving = false
  }
}

function openBindDialog(row) {
  bindDialog.entitlementId = row.id
  bindDialog.deviceId = row.deviceId || ''
  bindDialog.deviceName = row.deviceName || ''
  bindDialog.regionName = row.regionName || ''
  bindDialog.visible = true
}

function onBindDeviceSelect(val) {
  const found = deviceOptions.value.find(d => d.deviceId === val)
  if (found && !bindDialog.deviceName) {
    bindDialog.deviceName = found.deviceName
  }
}

async function submitBind() {
  bindDialog.saving = true
  try {
    await bindCloudStorageDevice(bindDialog.entitlementId, {
      deviceId: bindDialog.deviceId,
      deviceName: bindDialog.deviceName,
      regionName: bindDialog.regionName
    })
    ElMessage.success(tp('设备绑定成功'))
    bindDialog.visible = false
    await loadAll()
  } finally {
    bindDialog.saving = false
  }
}

async function handleRenew(row) {
  await renewCloudStorageEntitlement(row.id, 30)
  ElMessage.success(tp('已续费 30 天'))
  await loadAll()
}

async function handleToggleStatus(row, next) {
  await updateCloudStorageStatus(row.id, next)
  ElMessage.success(tp('状态已更新'))
  await loadAll()
}

const policy = ref(null)
const policyBusy = ref(false)
async function loadPolicy() {
  policyBusy.value = true
  try { policy.value = (await getCloudStorageGatePolicy()).data } finally { policyBusy.value = false }
}
const toFlag = (v) => (v === true || Number(v) === 1 ? 1 : 0)
async function savePolicy(key, value) {
  if (!policy.value || policyBusy.value) return
  policyBusy.value = true
  const next = {
    enforceRecordingEntitlement: toFlag(policy.value.enforceRecordingEntitlement),
    enforceRetentionLimit: toFlag(policy.value.enforceRetentionLimit),
    autoOssArchive: toFlag(policy.value.autoOssArchive),
    [key]: toFlag(value)
  }
  try {
    const res = await updateCloudStorageGatePolicy(next)
    policy.value = res?.data || next
  } finally { policyBusy.value = false }
}
const archiveVisible = ref(false)
const archiveBusy = ref(false)
const archiveLogs = ref([])
function openArchive() {
  archiveVisible.value = true
  void archiveAction(false)
}
async function archiveAction(run) {
  if (archiveBusy.value) return
  archiveBusy.value = true
  try {
    if (run) await runCloudStorageArchive()
    archiveLogs.value = (await getCloudStorageArchiveLogs()).data || []
  } finally { archiveBusy.value = false }
}

onMounted(async () => {
  void loadPolicy()
  void loadAll()
  try {
    deviceOptions.value = await getVlsDeviceCatalog({ limit: 50 })
  } catch {
    deviceOptions.value = []
  }
})
</script>

<style scoped>
.policy-strip { display: flex; flex-wrap: wrap; align-items: center; gap: 12px 24px; padding: 12px 18px; }
.policy-strip > .el-button:last-child { margin-inline-start: auto; }
.device-row-cell {
  display: flex;
  align-items: center;
  gap: 10px;
}
</style>
