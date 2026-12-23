<!--
  SPDX-FileCopyrightText: 2026 OortCloud (https://vls.oortcloudsmart.com/en/)
  SPDX-License-Identifier: MIT
  Created by: ChaoQun Lei
  Updated by: ChaoQun Lei
-->

<template>
  <div class="workspace">
    <div class="main-content">
      <section class="ws-banner">
        <div class="ws-banner-greet">
          <h1 class="ws-banner-title">{{ greetingLine }}</h1>
          <p class="ws-banner-meta">
            <img class="ws-weather-icon" src="@/assets/img/workbench/weather.png" alt="" />
            <span class="ws-weather-temp">{{ weatherTemp }}</span>
            <span>{{ currentDate }}</span>
            <span>{{ currentDay }}</span>
          </p>
        </div>

        <div v-loading="approvalLoading" class="ws-banner-stats">
          <div v-for="stat in approvalStats" :key="stat.label" class="ws-stat">
            <div class="ws-stat-label">{{ tp(stat.label) }}</div>
            <div class="ws-stat-number">{{ stat.value }}</div>
            <div class="ws-stat-change">
              {{ tp('相较昨日') }}
              <em :class="stat.delta >= 0 ? 'up' : 'down'">{{ formatDelta(stat.delta) }}</em>
            </div>
          </div>
        </div>

        <div class="ws-banner-guide">
          <img class="ws-guide-illustration" src="@/assets/img/workbench/guide_illustration.png" alt="" />
          <a class="ws-guide-link" :href="guideUrl" target="_blank" rel="noopener noreferrer">{{ tp('查看引导手册') }}</a>
        </div>
      </section>

      <!-- in can -->
      <div class="content-section">
        <div class="functions-panel">
          <div class="panel-header">
            <h3>{{ tp('常用功能') }}</h3>
          </div>
          <div class="functions-grid">
            <component :is="item.path ? 'router-link' : 'span'" v-for="item in functionList" :key="item.label" :to="item.path" class="function-card">
              <img class="function-icon" :src="item.icon" alt="" />
              <span class="function-text">{{ tp(item.label) }}</span>
            </component>
          </div>
        </div>

        <div class="devices-panel">
          <div class="panel-header">
            <h3>{{ tp('VLS 设备列表') }}</h3>
            <el-link type="primary" class="more-link" :href="vlstreamDeviceUrl">{{ tp('更多') }}</el-link>
          </div>
          <div v-loading="devicesLoading" class="devices-list">
            <el-empty v-if="!devicesLoading && !hotDevices.length" :description="tp(deviceLoadFailed ? '加载 VLS 设备列表失败' : '暂无 VLS 设备')" :image-size="40">
              <el-button v-if="deviceLoadFailed" link type="primary" @click="loadDevices">{{ tp('重试') }}</el-button>
            </el-empty>
            <div v-for="device in hotDevices" :key="device.id" class="device-item">
              <div class="device-info">
                <img class="device-cam" src="@/assets/img/workbench/device_cam.png" alt="device" />
                <span class="device-name" :title="device.deviceId">{{ device.deviceName }}<small class="vls-device-id">{{ device.deviceId }}</small></span>
              </div>
              <button class="play-btn" type="button" @click="handlePlay(device)">
                <img class="play-icon" src="@/assets/img/workbench/play_btn.png" alt="play" />
                <span>{{ tp('播放') }}</span>
              </button>
            </div>
          </div>
        </div>
      </div>

      <div class="approval-panel">
        <div class="panel-header">
          <h3>{{ tp('我的待审核') }}</h3>
          <el-button link type="primary" @click="loadApprovals">{{ tp('刷新') }}</el-button>
        </div>
        <div v-loading="approvalLoading" class="table-container">
          <el-empty v-if="!approvalLoading && !approvalData.length" :description="tp('暂无待审批记录')" :image-size="48" />
          <TableSelf
            v-else
            class="approval-table new_table"
            header-cell-class-name="approval_header_cell"
            :data="approvalData"
            current-row-key="id"
          >
            <el-table-column prop="deviceName" :label="tp('设备名称')" :width="clacPXToVW(150)" />
            <el-table-column prop="deviceId" :label="tp('设备ID')" :width="clacPXToVW(140)" />
            <el-table-column prop="deviceType" :label="tp('设备类型')" :width="clacPXToVW(110)" />
            <el-table-column prop="position" :label="tp('设备位置')" :width="clacPXToVW(160)" show-overflow-tooltip />
            <el-table-column prop="applyReason" :label="tp('申请原因')" show-overflow-tooltip />
            <el-table-column prop="applicant" :label="tp('申请人')" :width="clacPXToVW(110)" />
            <el-table-column :label="tp('操作')" fixed="right" align="right" :width="clacPXToVW(220)">
              <template #default="scope">
                <div class="operate-box flexRowAC">
                  <div class="new_table_svg_group" @click="handleDetail(scope.row)">
                    <oort-svg-icon width="14" height="14" name="detail_icon" class="new_table_svg_group_svg" />
                    <span>{{ tp('详情') }}</span>
                  </div>
                  <el-button link type="success" size="small" @click="handleApprove(scope.row)">{{ tp('通过') }}</el-button>
                  <el-button link type="danger" size="small" @click="handleReject(scope.row)">{{ tp('驳回') }}</el-button>
                </div>
              </template>
            </el-table-column>
          </TableSelf>
        </div>
      </div>

      <el-dialog v-model="approvalDetailVisible" :title="tp('申请详情')" width="520px" append-to-body>
        <el-descriptions v-if="selectedApproval" :column="1" border>
          <el-descriptions-item :label="tp('设备名称')">{{ selectedApproval.deviceName }}</el-descriptions-item>
          <el-descriptions-item :label="tp('设备ID')">{{ selectedApproval.deviceId }}</el-descriptions-item>
          <el-descriptions-item :label="tp('设备类型')">{{ selectedApproval.deviceType }}</el-descriptions-item>
          <el-descriptions-item :label="tp('设备位置')">{{ selectedApproval.position }}</el-descriptions-item>
          <el-descriptions-item :label="tp('申请人')">{{ selectedApproval.applicant }}</el-descriptions-item>
          <el-descriptions-item :label="tp('申请原因')">{{ selectedApproval.applyReason || '-' }}</el-descriptions-item>
          <el-descriptions-item :label="tp('申请备注')">{{ selectedApproval.applyRemark || '-' }}</el-descriptions-item>
        </el-descriptions>
        <template #footer>
          <el-button @click="approvalDetailVisible = false">{{ tp('关闭') }}</el-button>
          <el-button v-if="selectedApproval" type="danger" plain @click="handleReject(selectedApproval)">{{ tp('驳回') }}</el-button>
          <el-button v-if="selectedApproval" type="primary" @click="handleApprove(selectedApproval)">{{ tp('通过') }}</el-button>
        </template>
      </el-dialog>
    </div>
  </div>

  <!-- device dialog -->
  <el-dialog
    v-model="showPlayer"
    class="workspace-player-dialog"
    top="10vh"
    width="900px"
    draggable
    :title="playerDialogTitle"
    append-to-body
    @close="handlePlayerClose"
  >
    <template #header="{ titleId, titleClass }">
      <div class="workspace-player-header">
        <span :id="titleId" :class="titleClass">
          {{ playerDialogTitle }}
        </span>
        <el-icon class="workspace-fullscreen-button" :title="tp('全屏')" @click="toggleFullscreen">
          <FullScreen />
        </el-icon>
      </div>
    </template>
    <div ref="workspacePlayerRef" class="workspace-player">
      <VlsDevicePlayer v-if="showPlayer && currentPlayDevice" :device="currentPlayDevice" />
    </div>
  </el-dialog>
</template>

<script setup>
import { computed, defineAsyncComponent, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { FullScreen } from '@element-plus/icons-vue'
import { getVlsDeviceCatalog } from '@/api/vlsDeviceCatalog'
import {
  approveWorkspaceRequest,
  getWorkspaceApprovalSummary,
  getWorkspacePendingApprovals,
  rejectWorkspaceRequest
} from '@/api/proMall'
import { ElMessage, ElMessageBox } from 'element-plus'
import { clacPXToVW } from '@/utils/index'
import { canAccessPage } from '@/utils/menuAccess.mjs'
import { menuPermissions, navigationUser } from '@/utils/menuAccessState'
import { currentLocale, translatePhrase } from '@/i18n'

import iconAlgoTunnel from '@/assets/img/workbench/algo_tunnel.png'
import iconOperationLog from '@/assets/img/workbench/operation_log.png'
import iconVideoPlaza from '@/assets/img/workbench/video_plaza.png'
import iconSceneGovernance from '@/assets/img/workbench/scene_governance.png'
import iconEventManagement from '@/assets/img/workbench/event_management.png'
import iconAlgoMarket from '@/assets/img/workbench/algo_market.png'
import iconDeviceManagement from '@/assets/img/workbench/device_management.png'
import iconVideoPlayback from '@/assets/img/workbench/video_playback.png'
import iconAlgoTraining from '@/assets/img/workbench/algo_training.png'
import iconAlgoOrchestration from '@/assets/img/workbench/algo_orchestration.png'

defineOptions({ name: 'WorkspaceHome' })

const router = useRouter()
const tp = source => translatePhrase(source)

const VlsDevicePlayer = defineAsyncComponent(() => import('@/components/VlsDevicePlayer.vue'))
const userName = computed(() => navigationUser.value?.userName || tp('用户'))
const now = ref(new Date())
const weatherTemp = ref('--\u00b0C')
let clockTimer = null
let weatherTimer = null

const currentDate = computed(() => {
  return new Intl.DateTimeFormat(currentLocale.value, {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit'
  }).format(now.value)
})
const currentDay = computed(() => new Intl.DateTimeFormat(currentLocale.value, { weekday: 'long' }).format(now.value))

const greetingText = computed(() => {
  const hour = now.value.getHours()
  if (hour >= 5 && hour < 12) return tp('早上好')
  if (hour >= 12 && hour < 14) return tp('中午好')
  if (hour >= 14 && hour < 18) return tp('下午好')
  if (hour >= 18 && hour < 23) return tp('晚上好')
  return tp('夜深了')
})

const greetingLine = computed(() => currentLocale.value === 'zh-CN'
  ? `${userName.value}，${greetingText.value}！`
  : `${greetingText.value}, ${userName.value}!`)

const functionListSource = [
  { label: '视频广场', path: '/video-square', icon: iconVideoPlaza },
  { label: '场景治理', path: '/scene-governance', icon: iconSceneGovernance },
  { label: '事件管理', path: '/event-management', icon: iconEventManagement },
  { label: '算法超市', path: '/algorithm-management', icon: iconAlgoMarket },
  { label: '算法隧道', icon: iconAlgoTunnel },
  { label: '设备管理', path: '/vlstream/device', icon: iconDeviceManagement },
  { label: '视频回放', path: '/video-playback', icon: iconVideoPlayback },
  { label: '操作日志', icon: iconOperationLog },
  { label: '算法自主训练', path: '/algorithm-training', icon: iconAlgoTraining },
  { label: '算法编排', path: '/algorithm-task', icon: iconAlgoOrchestration }
]
const functionList = computed(() => functionListSource.filter(item => !item.path || canAccessPage(item.path, menuPermissions.value)))
const vlstreamDeviceUrl = router.resolve('/vlstream/device').href
const guideUrl = computed(() => currentLocale.value === 'zh-CN'
  ? 'https://github.com/OortCloudGroup/VLStream-Cloud/blob/main/README.zh-CN.md'
  : 'https://github.com/OortCloudGroup/VLStream-Cloud#readme')

const playerDialogTitle = computed(() => {
  const preview = tp('摄像头预览')
  return currentPlayDevice.value?.deviceName ? `${currentPlayDevice.value.deviceName} - ${preview}` : preview
})

const updateNow = () => {
  now.value = new Date()
}

const getCurrentPosition = () => new Promise((resolve, reject) => {
  if (!navigator.geolocation) {
    reject(new Error('Geolocation not supported'))
    return
  }
  navigator.geolocation.getCurrentPosition(
    position => resolve(position.coords),
    error => reject(error),
    { enableHighAccuracy: false, timeout: 5000, maximumAge: 600000 }
  )
})

const fetchWeather = async () => {
  try {
    let coords = null
    try {
      coords = await getCurrentPosition()
    } catch (error) {
      coords = null
    }

    const latitude = coords?.latitude ?? 39.9042
    const longitude = coords?.longitude ?? 116.4074
    const url = `https://api.open-meteo.com/v1/forecast?latitude=${latitude}&longitude=${longitude}&current=temperature_2m`
    const response = await fetch(url)
    if (!response.ok) {
      throw new Error(`Weather request failed (${response.status})`)
    }
    const data = await response.json()
    const temperature = data?.current?.temperature_2m
    if (typeof temperature === 'number') {
      weatherTemp.value = `${Math.round(temperature)}\u00b0C`
    }
  } catch (error) {
    console.warn('Weather fetch failed:', error)
  }
}

const startClock = () => {
  updateNow()
  if (clockTimer) clearInterval(clockTimer)
  clockTimer = setInterval(updateNow, 1000)
}

const startWeatherRefresh = () => {
  fetchWeather()
  if (weatherTimer) clearInterval(weatherTimer)
  weatherTimer = setInterval(fetchWeather, 30 * 60 * 1000)
}

const showPlayer = ref(false)
const currentPlayDevice = ref(null)
const workspacePlayerRef = ref(null)

const hotDevices = ref([])
const approvalData = ref([])
const approvalLoading = ref(false)
const approvalDetailVisible = ref(false)
const selectedApproval = ref(null)
const approvalSummary = ref({
  pendingCount: 0,
  approvedCount: 0,
  totalCount: 0,
  pendingDeltaYesterday: 0,
  approvedDeltaYesterday: 0,
  totalDeltaYesterday: 0
})
const devicesLoading = ref(true)
const deviceLoadFailed = ref(false)

/**
 * full .
 */
const toggleFullscreen = async () => {
  const playerElement = workspacePlayerRef.value
  if (!playerElement) return

  try {
    if (document.fullscreenElement) {
      await document.exitFullscreen()
    } else {
      await playerElement.requestFullscreen?.()
    }
  } catch (error) {
    console.error('切换播放器全屏失败:', error)
    ElMessage.error(tp('切换全屏失败'))
  }
}

/**
 * .
 */
const cleanupOPlayer = () => { currentPlayDevice.value = null }

const handlePlayerClose = () => {
  cleanupOPlayer()
  showPlayer.value = false
}

/**
 * Generate OPlayer parameter.
 */
const handlePlay = (device) => {
  currentPlayDevice.value = device
  showPlayer.value = true
}

const formatDelta = (delta) => {
  const num = Number(delta || 0)
  return num >= 0 ? `▲ ${num}` : `▼ ${Math.abs(num)}`
}

const approvalStats = computed(() => [
  { label: '待审批', value: approvalSummary.value.pendingCount, delta: Number(approvalSummary.value.pendingDeltaYesterday || 0) },
  { label: '已审批', value: approvalSummary.value.approvedCount, delta: Number(approvalSummary.value.approvedDeltaYesterday || 0) },
  { label: '所有申请', value: approvalSummary.value.totalCount, delta: Number(approvalSummary.value.totalDeltaYesterday || 0) }
])

const handleDetail = (row) => {
  selectedApproval.value = row
  approvalDetailVisible.value = true
}

const handleApprove = async (row) => {
  try {
    await ElMessageBox.confirm(tp('确认审批通过该设备申请吗？'), tp('审批确认'), {
      confirmButtonText: tp('通过'),
      cancelButtonText: tp('取消'),
      type: 'success'
    })
    await approveWorkspaceRequest(row.id, { comment: '工作台审批通过' })
    ElMessage.success(tp('已审批通过'))
    approvalDetailVisible.value = false
    await loadApprovals()
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') {
      ElMessage.error(error?.message || tp('审批操作失败'))
    }
  }
}

const handleReject = async (row) => {
  try {
    const { value } = await ElMessageBox.prompt(tp('请输入驳回原因（可选）'), tp('审批驳回'), {
      confirmButtonText: tp('驳回'),
      cancelButtonText: tp('取消'),
      inputPlaceholder: tp('原因说明')
    })
    await rejectWorkspaceRequest(row.id, { comment: value || '工作台驳回' })
    ElMessage.success(tp('已驳回申请'))
    approvalDetailVisible.value = false
    await loadApprovals()
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') {
      ElMessage.error(error?.message || tp('审批操作失败'))
    }
  }
}

async function loadApprovals() {
  approvalLoading.value = true
  try {
    const [sumRes, listRes] = await Promise.allSettled([
      getWorkspaceApprovalSummary(),
      getWorkspacePendingApprovals({ page: 1, size: 10 })
    ])
    if (sumRes.status === 'fulfilled' && sumRes.value?.data) {
      approvalSummary.value = { ...approvalSummary.value, ...sumRes.value.data }
    }
    if (listRes.status === 'fulfilled' && Array.isArray(listRes.value?.data?.records)) {
      approvalData.value = listRes.value.data.records
    } else {
      approvalData.value = []
    }
  } finally {
    approvalLoading.value = false
  }
}

async function loadDevices() {
  devicesLoading.value = true
  deviceLoadFailed.value = false
  try {
    hotDevices.value = await getVlsDeviceCatalog({ limit: 5 })
  } catch {
    deviceLoadFailed.value = true
  } finally {
    devicesLoading.value = false
  }
}

onMounted(() => {
  startClock()
  startWeatherRefresh()
  void loadDevices()
  void loadApprovals()
})

onBeforeUnmount(() => {
  if (clockTimer) {
    clearInterval(clockTimer)
    clockTimer = null
  }
  if (weatherTimer) {
    clearInterval(weatherTimer)
    weatherTimer = null
  }
  cleanupOPlayer()
})
</script>

<style scoped>
.vls-device-id { display: block; font-size: 11px; color: #909399; overflow: hidden; text-overflow: ellipsis; }
.workspace-player {
  width: 100%;
  aspect-ratio: 16 / 9;
  background: #000;
  overflow: hidden;
}

.oplayer-container {
  width: 100%;
  height: 100%;
  background: #000;
}

.workspace {
  padding: 20px 24px 28px;
  background-color: #ffffff;
  border-radius: var(--common-border-radius, 12px) var(--common-border-radius, 12px) 0 0;
  min-height: 100%;
  box-sizing: border-box;
}

.main-content {
  height: 100%;
  display: flex;
  flex-direction: column;
  width: 100%;
  max-width: none;
  margin: 0;
  box-sizing: border-box;
}

.ws-banner {
  position: relative;
  display: grid;
  grid-template-columns: minmax(220px, 0.9fr) minmax(0, 1.5fr) auto;
  align-items: center;
  gap: 24px clamp(24px, 3vw, 56px);
  min-height: 176px;
  margin-bottom: 32px;
  padding: 28px 8px 28px 36px;
  border-radius: 20px;
  background: #eef3fd;
  overflow: hidden;
}

.ws-banner-greet {
  min-width: 0;
}

.ws-banner-title {
  margin: 0;
  color: #0e2a5a;
  font-size: 24px;
  font-weight: 700;
  line-height: 1.3;
  letter-spacing: 0.5px;
}

.ws-banner-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px 14px;
  margin: 14px 0 0;
  color: #5f6f8a;
  font-size: 14px;
  line-height: 20px;
}

.ws-weather-icon {
  width: 26px;
  height: 30px;
  object-fit: contain;
  margin-right: -6px;
}

.ws-weather-temp {
  color: #0e2a5a;
  font-weight: 600;
}

.ws-banner-stats {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px clamp(16px, 2vw, 40px);
  min-width: 0;
}

.ws-stat {
  min-width: 0;
}

.ws-stat-label {
  color: #5f6f8a;
  font-size: 14px;
  line-height: 20px;
}

.ws-stat-number {
  margin-top: 6px;
  color: #0e2a5a;
  font-family: "Bahnschrift", "DIN Alternate", "Segoe UI", var(--vls-locale-font, sans-serif);
  font-size: 40px;
  font-weight: 600;
  line-height: 1;
  font-variant-numeric: tabular-nums;
}

.ws-stat-change {
  margin-top: 8px;
  color: #8792a6;
  font-size: 12px;
  line-height: 18px;
  overflow-wrap: anywhere;
}

.ws-stat-change em {
  margin-left: 2px;
  font-style: normal;
  font-weight: 600;
}

.ws-stat-change .up {
  color: #e5484d;
}

.ws-stat-change .down {
  color: #16a34a;
}

.ws-banner-guide {
  position: relative;
  display: flex;
  align-items: flex-end;
  align-self: stretch;
  justify-content: flex-end;
  min-width: 0;
}

.ws-guide-illustration {
  width: clamp(150px, 14vw, 210px);
  height: auto;
  margin: -12px 0 -28px;
  object-fit: contain;
  mix-blend-mode: multiply;
}

.ws-guide-link {
  position: absolute;
  left: -8px;
  bottom: 0;
  display: inline-flex;
  align-items: center;
  height: 32px;
  padding: 0 16px;
  border-radius: 16px;
  background: #0e2a5a;
  color: #ffffff;
  font-size: 13px;
  font-weight: 600;
  text-decoration: none;
  white-space: nowrap;
  transition: background-color 0.18s ease;
}

.ws-guide-link:hover,
.ws-guide-link:focus-visible {
  background: var(--el-color-primary, #4086F5);
}

@media (max-width: 1180px) {
  .ws-banner {
    grid-template-columns: minmax(0, 1fr) minmax(0, 1.4fr);
    padding-right: 28px;
  }

  .ws-banner-guide {
    display: none;
  }

  .content-section {
    grid-template-columns: minmax(0, 1fr) minmax(260px, 30%);
  }
}

@media (max-width: 960px) {
  .ws-banner {
    grid-template-columns: 1fr;
    padding: 24px;
  }

  .content-section {
    grid-template-columns: 1fr;
  }
}


.content-section {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(320px, 32%);
  gap: 24px 32px;
  margin-bottom: 28px;
  min-height: 260px;
}

.functions-panel {
  flex: 1;
  min-width: 0;
  background: transparent;
  border-radius: 0;
  padding: 0;
  box-shadow: none;
}

.panel-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16px;
}

.panel-header h3 {
  margin: 0;
  font-size: 17px;
  line-height: 24px;
  color: #1f2a3d;
  font-weight: 600;
}

.more-link {
  font-size: 13px;
  text-decoration: none;
}

.functions-grid {
  display: grid;
  grid-template-columns: repeat(6, 1fr);
}

.function-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 12px 8px;
  border-radius: 8px;
  cursor: pointer;
  text-decoration: none;
  transition: all 0.25s ease;
}

.function-card:hover {
  background-color: #f6f9ff;
  transform: translateY(-2px);
}

.function-icon {
  width: 40px;
  height: 40px;
  object-fit: contain;
  margin-bottom: 16px;
}

.function-text {
  font-size: 14px;
  font-weight: normal;
  line-height: normal;
  text-align: center;
  letter-spacing: 0.5px;
  color: #1f2a3d;
  white-space: nowrap;
}

.devices-panel {
  display: flex;
  flex-direction: column;
  width: auto;
  min-width: 0;
  height: 260px;
  background: transparent;
  border-radius: 0;
  padding: 0;
  box-shadow: none;
}

.devices-list {
  flex: 1;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.device-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 10px 8px;
  border-radius: 8px;
  border-bottom: none;
  transition: background-color 0.18s ease;
}

.device-item:hover {
  background-color: #f6f9ff;
}

.device-info {
  display: flex;
  align-items: center;
  gap: 10px;
  flex: 1;
  min-width: 0;
}

.device-cam {
  width: 20px;
  height: 20px;
  object-fit: contain;
  flex-shrink: 0;
}

.device-name {
  color: #1f2a3d;
  font-size: 14px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.play-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 28px;
  padding: 0 12px;
  border: none;
  border-radius: 14px;
  background: var(--el-color-primary, #4086F5);
  color: #fff;
  font-size: 13px;
  cursor: pointer;
  transition: all 0.2s;
  flex-shrink: 0;
}

.play-icon {
  width: 14px;
  height: 14px;
  object-fit: contain;
  filter: brightness(0) invert(1);
}

.play-btn:hover {
  background: var(--el-color-primary-dark-2, #336BC4);
}

.approval-panel {
  flex: 1;
  background: transparent;
  border-radius: 0;
  padding: 0;
  box-shadow: none;
}

.table-container {
  border-radius: 4px;
  overflow: hidden;
}

.tag-pill {
  display: inline-block;
  padding: 2px 10px;
  border-radius: 4px;
  font-size: 12px;
  color: #1a53ff;
  background: #edf3ff;
  border: 1px solid #b8d0ff;
  line-height: 20px;
}

.operate-box {
  display: flex;
  align-items: center;
  gap: 12px;
}

.operate-box .new_table_svg_group {
  color: var(--el-color-primary, #4086F5);
  cursor: pointer;
}

.operate-box .new_table_svg_group:last-child {
  color: #ff2525;
}

:deep(.approval-table) {
  --el-table-border-color: transparent;
  --el-table-header-bg-color: #ffffff;
  --el-table-row-hover-bg-color: #f6f9ff;
  font-size: 14px;
  color: #333;
  background: transparent;
  border-radius: 0;
}

/* Pure-white header with a single hairline; beats the global #F7F8FB !important rules. */
.approval-panel :deep(.approval-table .el-table__header .el-table__cell),
.approval-panel :deep(.approval-table th.is-right.el-table-fixed-column--right.el-table__cell) {
  background: #ffffff !important;
  background-color: #ffffff !important;
  color: #8a94a6 !important;
  font-weight: 500 !important;
  font-size: 13px !important;
  border-bottom: 1px solid #eef1f6 !important;
  border-right: none !important;
}

.approval-panel :deep(.approval-table .el-table__header .el-table__cell .cell) {
  background: transparent !important;
  color: #8a94a6 !important;
  font-weight: 500 !important;
}

.approval-panel :deep(.approval-table td.el-table__cell) {
  border-bottom: none !important;
  border-right: none !important;
}

.approval-panel :deep(.approval-table .el-table__body tr:hover > td.el-table__cell) {
  background-color: #f6f9ff !important;
}

:deep(.approval-table .el-table__body tr.current-row > td) {
  background-color: #eef5ff !important;
}

.approval-panel :deep(.approval-table::before),
.approval-panel :deep(.approval-table .el-table__inner-wrapper::before) {
  display: none !important;
}

@media (max-width: 1480px) {
  .workspace {
    padding: 18px 20px 24px;
  }

  .ws-banner {
    margin-bottom: 26px;
    padding: 24px 8px 24px 28px;
  }

  .ws-banner-title {
    font-size: 22px;
  }

  .ws-stat-number {
    font-size: 34px;
  }

  .content-section {
    gap: 20px 24px;
    margin-bottom: 24px;
  }
}

/* Repeated after the base .content-section rule so the narrower layouts actually win. */
@media (max-width: 1180px) {
  .content-section {
    grid-template-columns: minmax(0, 1fr) minmax(260px, 30%);
  }
}

@media (max-width: 960px) {
  .content-section {
    grid-template-columns: 1fr;
  }

  .devices-panel {
    height: auto;
    max-height: 320px;
  }
}
</style>

<style>
.el-dialog.workspace-player-dialog {
  margin: 0 auto !important;
  border: none !important;
  padding: 0 !important;
}

.el-dialog.workspace-player-dialog .el-dialog__body {
  padding: 0 !important;
}

.el-dialog.workspace-player-dialog .el-dialog__header {
  position: relative;
}

.el-dialog.workspace-player-dialog .workspace-player-header {
  display: flex;
  align-items: center;
  width: 100%;
  padding-right: 72px;
  box-sizing: border-box;
}

.el-dialog.workspace-player-dialog .workspace-fullscreen-button {
  position: absolute;
  top: 50%;
  right: 52px;
  margin: 0;
  transform: translateY(-50%);
  font-size: 18px;
  color: var(--el-color-info);
  cursor: pointer;
}

.el-dialog.workspace-player-dialog .workspace-fullscreen-button:hover {
  color: var(--el-color-primary);
}
</style>
