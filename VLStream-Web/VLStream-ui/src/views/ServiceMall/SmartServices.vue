<template>
  <div class="pro-page">
    <div class="smart-topbar">
      <el-input
        v-model="keyword"
        class="pro-search-pill"
        style="width: 300px"
        clearable
        :placeholder="$tp('搜索智能服务名称或能力描述')"
        @keyup.enter="loadServices"
        @clear="loadServices"
      >
        <template #prefix><el-icon><Search /></el-icon></template>
      </el-input>
      <el-button class="pro-icon-btn" :title="$tp('刷新')" @click="loadServices">
        <el-icon><RefreshRight /></el-icon>
      </el-button>
    </div>

    <div v-loading="loading" class="pro-surface">
      <div class="smart-sec-head">
        <div class="pro-section-title">{{ $tp('服务类型') }}</div>
        <span class="smart-count">{{ activeServices.length }} {{ $tp('项服务') }}</span>
      </div>

      <div class="pro-smart-grid">
        <div v-for="(item, idx) in activeServices" :key="item.sku.skuCode" class="pro-smart-card">
          <div class="smart-card-top">
            <div class="smart-card-info">
              <h4 class="smart-card-title">{{ item.sku.name }}</h4>
              <p class="smart-card-desc">{{ item.sku.description }}</p>
              <div v-if="item.entitlement?.expiresAt" class="smart-card-expiry">
                {{ $tp('到期时间') }}: {{ String(item.entitlement.expiresAt).slice(0, 10) }} · {{ $tp('已绑定设备') }} {{ item.boundDeviceCount || 0 }}
              </div>
            </div>
            <div class="pro-smart-icon" :class="iconToneClass(idx)">
              <el-icon><MagicStick /></el-icon>
            </div>
          </div>

          <div class="smart-card-foot">
            <span v-if="item.subscribed" class="foot-status is-blue">{{ $tp('已开通') }}</span>
            <span v-else-if="item.sku.trialDays > 0" class="foot-status is-green">
              {{ $tp('免费试用') }} {{ item.sku.trialDays }} {{ $tp('天') }}
            </span>
            <span v-else class="foot-status is-muted">{{ $tp('未开通') }}</span>

            <div class="smart-card-actions">
              <el-button
                v-if="item.subscribed"
                class="pro-btn-soft"
                size="small"
                @click="openBindDrawer(item)"
              >
                {{ $tp('绑定设备 / ROI') }}
              </el-button>
              <button
                type="button"
                class="smart-pill-btn"
                :class="item.subscribed ? 'is-gray' : (item.sku.trialDays > 0 ? 'is-blue' : 'is-gray')"
                @click="openSubscribeDialog(item.sku)"
              >
                {{ item.subscribed ? $tp('续订服务') : (item.sku.trialDays > 0 ? $tp('免费开通') : $tp('开通服务')) }}
              </button>
            </div>
          </div>
        </div>
      </div>
    </div>

    <div class="pro-surface">
      <div class="smart-sec-head">
        <div class="pro-section-title">{{ $tp('近期上线服务') }}</div>
        <span class="smart-count">{{ comingSoonServices.length }} {{ $tp('项服务') }}</span>
      </div>

      <div class="pro-smart-grid">
        <div
          v-for="item in comingSoonServices"
          :key="item.sku.skuCode"
          class="pro-smart-card is-muted"
        >
          <div class="smart-card-top">
            <div class="smart-card-info">
              <h4 class="smart-card-title">{{ item.sku.name }}</h4>
              <p class="smart-card-desc">{{ item.sku.description }}</p>
            </div>
            <div class="pro-smart-icon tone-slate">
              <el-icon><MagicStick /></el-icon>
            </div>
          </div>
          <div class="smart-card-foot">
            <span class="foot-status is-muted">{{ $tp('敬请期待') }}</span>
          </div>
        </div>
      </div>
    </div>

    <el-dialog
      v-model="subscribeDialog.visible"
      :title="$tp('开通智能服务')"
      width="480px"
      class="pro-dialog"
      append-to-body
    >
      <el-form v-if="subscribeDialog.sku" label-width="96px">
        <el-form-item :label="$tp('服务名称')">
          <strong>{{ subscribeDialog.sku.name }}</strong>
        </el-form-item>
        <el-form-item :label="$tp('运行方式')">
          <span class="pro-status-pill is-blue">{{ $tp(formatSmartRouteMode(subscribeDialog.sku.routeMode)) }}</span>
        </el-form-item>
        <el-form-item :label="$tp('开通方式')">
          <el-radio-group v-model="subscribeDialog.grantMode">
            <el-radio v-if="subscribeDialog.sku.trialDays > 0" value="FREE_TRIAL">{{ $tp('免费试用') }}</el-radio>
            <el-radio value="PAID_OORTCLOUD">{{ $tp('标准订购') }}</el-radio>
            <el-radio value="ADMIN_GRANT">{{ $tp('管理员授信') }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item :label="$tp('有效期 (天)')">
          <el-input-number v-model="subscribeDialog.durationDays" :min="30" :max="1095" :step="30" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="subscribeDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" :loading="subscribeDialog.saving" @click="submitSubscribe">{{ $tp('确认开通') }}</el-button>
      </template>
    </el-dialog>

    <el-drawer
      v-model="bindDrawer.visible"
      :title="`${bindDrawer.sku?.name || ''} · ${$tp('设备绑定与 ROI 区域')}`"
      size="580px"
      class="pro-drawer"
    >
      <el-form label-width="96px">
        <el-form-item :label="$tp('选择设备')">
          <el-select v-model="bindDrawer.selectedDeviceIds" multiple filterable clearable style="width: 100%" :placeholder="$tp('选择需要启用的摄像机')">
            <el-option v-for="d in deviceOptions" :key="d.deviceId" :label="`${d.deviceName} (${d.deviceId})`" :value="d.deviceId" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$tp('绘制 ROI 区域')">
          <div class="roi-canvas-wrap">
            <div class="roi-stage" @click="addRoiPoint">
              <svg viewBox="0 0 100 100" preserveAspectRatio="none" class="roi-svg">
                <polygon v-if="bindDrawer.roiPoints.length >= 3" :points="svgPolygonPoints" class="roi-poly" />
                <circle v-for="(pt, idx) in bindDrawer.roiPoints" :key="idx" :cx="pt[0] * 100" :cy="pt[1] * 100" r="2.2" fill="#2468f2" />
              </svg>
              <div class="roi-hint">{{ $tp('点击画布添加归一化 ROI 多边形顶点') }} ({{ bindDrawer.roiPoints.length }})</div>
            </div>
            <div class="roi-actions">
              <el-button class="pro-btn-soft" size="small" @click="bindDrawer.roiPoints = [[0.1, 0.1], [0.9, 0.1], [0.9, 0.9], [0.1, 0.9]]">{{ $tp('默认全屏框') }}</el-button>
              <el-button size="small" @click="bindDrawer.roiPoints = []">{{ $tp('清空点位') }}</el-button>
            </div>
          </div>
        </el-form-item>
      </el-form>
      <el-button class="pro-btn-primary" :loading="bindDrawer.saving" @click="submitBindDevices">{{ $tp('下发绑定') }}</el-button>

      <el-divider />
      <div class="pro-section-title" style="margin-bottom: 12px">{{ $tp('已绑定设备清单') }}</div>
      <el-table :data="bindDrawer.bindings" class="pro-table">
        <el-table-column prop="deviceName" :label="$tp('设备名称')" />
        <el-table-column :label="$tp('执行引擎')" width="130">
          <template #default="{ row }">{{ $tp(formatSmartRouteMode(row.routeMode)) }}</template>
        </el-table-column>
        <el-table-column :label="$tp('下发状态')" width="110">
          <template #default="{ row }">
            <span class="pro-status-pill" :class="row.dispatchStatus === 'FAILED' ? 'is-red' : ['PROVISIONED', 'DISPATCHED', 'SUCCESS', 'ACTIVE', 'SYNCED', 'ACKED'].includes(row.dispatchStatus) ? 'is-green' : 'is-gray'">
              {{ $tp(formatDispatchStatus(row.dispatchStatus)) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="externalProvisionRef" :label="$tp('下发回执编号')" min-width="145" show-overflow-tooltip />
        <el-table-column prop="provisionDetail" :label="$tp('下发详情')" min-width="160" show-overflow-tooltip />
        <el-table-column :label="$tp('ROI 顶点数')" width="100"><template #default="{ row }">{{ roiVertexCount(row) }}</template></el-table-column>
        <el-table-column :label="$tp('操作')" width="80" align="right">
          <template #default="{ row }">
            <el-button link type="danger" size="small" @click="handleUnbind(row.id)">{{ $tp('解绑') }}</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>
  </div>
</template>

<script setup>
import '@/assets/style/pro-design.scss'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { MagicStick, RefreshRight, Search } from '@element-plus/icons-vue'
import {
  bindSmartServiceDevices,
  createMallOrder,
  getSmartServiceBindings,
  getSmartServices,
  unbindSmartServiceDevice
} from '@/api/proMall'
import { getVlsDeviceCatalog } from '@/api/vlsDeviceCatalog'
import { formatDispatchStatus, formatSmartRouteMode } from '@/utils/proLabels'
import { translatePhrase as tp } from '@/i18n'

defineOptions({ name: 'ServiceMallSmartServices' })

const loading = ref(false)
const keyword = ref('')
const activeServices = ref([])
const comingSoonServices = ref([])
const deviceOptions = ref([])

const subscribeDialog = reactive({
  visible: false,
  saving: false,
  sku: null,
  grantMode: 'PAID_OORTCLOUD',
  durationDays: 30
})

const bindDrawer = reactive({
  visible: false,
  saving: false,
  sku: null,
  selectedDeviceIds: [],
  roiPoints: [[0.15, 0.15], [0.85, 0.15], [0.85, 0.85], [0.15, 0.85]],
  bindings: []
})

function roiVertexCount(row) {
  const raw = row.roiPolygons ?? row.roiPolygonsJson
  try {
    const polygons = typeof raw === 'string' ? JSON.parse(raw) : raw
    return Array.isArray(polygons) ? polygons.reduce((sum, polygon) => sum + (Array.isArray(polygon) ? polygon.length : 0), 0) : 0
  } catch { return '—' }
}
const svgPolygonPoints = computed(() => bindDrawer.roiPoints.map(([x, y]) => `${(x * 100).toFixed(1)},${(y * 100).toFixed(1)}`).join(' '))

function iconToneClass(idx) {
  return ['tone-indigo', 'tone-amber', 'tone-emerald', 'tone-rose'][idx % 4]
}

async function loadServices() {
  loading.value = true
  try {
    const res = await getSmartServices(keyword.value || undefined)
    const data = res?.data || {}
    activeServices.value = Array.isArray(data.activeServices) ? data.activeServices : []
    comingSoonServices.value = Array.isArray(data.comingSoonServices) ? data.comingSoonServices : []
  } finally {
    loading.value = false
  }
}

function openSubscribeDialog(sku) {
  subscribeDialog.sku = sku
  subscribeDialog.grantMode = sku.trialDays > 0 ? 'FREE_TRIAL' : 'PAID_OORTCLOUD'
  subscribeDialog.durationDays = 30
  subscribeDialog.visible = true
}

async function submitSubscribe() {
  subscribeDialog.saving = true
  try {
    await createMallOrder({
      skuCode: subscribeDialog.sku.skuCode,
      grantMode: subscribeDialog.grantMode,
      durationDays: subscribeDialog.durationDays,
      quantity: 1
    })
    ElMessage.success(tp('智能服务开通成功'))
    subscribeDialog.visible = false
    await loadServices()
  } finally {
    subscribeDialog.saving = false
  }
}

async function openBindDrawer(item) {
  bindDrawer.sku = item.sku
  bindDrawer.selectedDeviceIds = []
  bindDrawer.visible = true
  const res = await getSmartServiceBindings(item.sku.skuCode)
  bindDrawer.bindings = Array.isArray(res?.data) ? res.data : []
}

function addRoiPoint(event) {
  const rect = event.currentTarget.getBoundingClientRect()
  const x = Math.max(0, Math.min(1, Number(((event.clientX - rect.left) / rect.width).toFixed(3))))
  const y = Math.max(0, Math.min(1, Number(((event.clientY - rect.top) / rect.height).toFixed(3))))
  bindDrawer.roiPoints = [...bindDrawer.roiPoints, [x, y]]
}

async function submitBindDevices() {
  if (!bindDrawer.selectedDeviceIds.length) {
    ElMessage.warning(tp('请至少选择一台设备'))
    return
  }
  bindDrawer.saving = true
  try {
    const payload = bindDrawer.selectedDeviceIds.map(id => {
      const dev = deviceOptions.value.find(d => d.deviceId === id)
      return {
        deviceId: id,
        deviceName: dev?.deviceName || id,
        roiPolygons: bindDrawer.roiPoints.length >= 3 ? [bindDrawer.roiPoints] : []
      }
    })
    await bindSmartServiceDevices(bindDrawer.sku.skuCode, payload)
    ElMessage.success(tp('设备绑定与策略下发已保存'))
    const res = await getSmartServiceBindings(bindDrawer.sku.skuCode)
    bindDrawer.bindings = Array.isArray(res?.data) ? res.data : []
    await loadServices()
  } finally {
    bindDrawer.saving = false
  }
}

async function handleUnbind(bindingId) {
  await unbindSmartServiceDevice(bindingId)
  ElMessage.success(tp('已解除绑定'))
  const res = await getSmartServiceBindings(bindDrawer.sku.skuCode)
  bindDrawer.bindings = Array.isArray(res?.data) ? res.data : []
  await loadServices()
}

onMounted(async () => {
  void loadServices()
  try {
    deviceOptions.value = await getVlsDeviceCatalog({ limit: 50 })
  } catch {
    deviceOptions.value = []
  }
})
</script>

<style scoped>
.smart-topbar {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  gap: 10px;
}

.smart-sec-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16px;
}

.smart-count {
  font-size: 13px;
  color: #94a3b8;
}

.smart-card-top {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
}

.smart-card-info {
  min-width: 0;
  flex: 1;
}

.smart-card-title {
  margin: 0 0 6px;
  font-size: 15px;
  font-weight: 600;
  color: #1e293b;
}

.smart-card-desc {
  margin: 0;
  font-size: 12px;
  color: #64748b;
  line-height: 1.5;
}

.smart-card-expiry {
  margin-top: 8px;
  font-size: 12px;
  color: #94a3b8;
}

.smart-card-foot {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
}

.foot-status {
  font-size: 12px;
  font-weight: 500;
}

.foot-status.is-blue {
  color: #2468f2;
}

.foot-status.is-green {
  color: #16a34a;
}

.foot-status.is-muted {
  color: #94a3b8;
}

.smart-card-actions {
  display: flex;
  align-items: center;
  gap: 6px;
}

.smart-pill-btn {
  border: none;
  border-radius: 16px;
  padding: 5px 14px;
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  transition: opacity 0.15s ease;
}

.smart-pill-btn:hover {
  opacity: 0.88;
}

.smart-pill-btn.is-blue {
  background: #e8f1ff;
  color: #2468f2;
}

.smart-pill-btn.is-gray {
  background: #eef2f7;
  color: #475569;
}

.roi-canvas-wrap {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.roi-stage {
  position: relative;
  width: 100%;
  height: 180px;
  background: #0f172a;
  border-radius: 8px;
  cursor: crosshair;
  overflow: hidden;
}

.roi-svg {
  width: 100%;
  height: 100%;
  display: block;
}

.roi-poly {
  fill: rgba(36, 104, 242, 0.25);
  stroke: #60a5fa;
  stroke-width: 1;
}

.roi-hint {
  position: absolute;
  bottom: 6px;
  left: 10px;
  font-size: 11px;
  color: #cbd5e1;
  pointer-events: none;
}

.roi-actions {
  display: flex;
  gap: 8px;
}
</style>
