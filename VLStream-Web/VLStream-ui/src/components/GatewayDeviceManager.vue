<template>
  <div class="gateway-device-page">
    <div class="vls-page-card gateway-health-bar">
      <div class="gateway-health-left">
        <span class="vls-status-pill" :class="gatewayHealth.reachable ? 'is-live' : 'is-offline'">
          {{ gatewayHealth.reachable ? 'GATEWAY 在线' : 'GATEWAY 未连接' }}
        </span>
        <strong>{{ protocolTitle }}</strong>
        <span class="gateway-meta">{{ gatewayHealth.baseUrl || '未配置网关地址' }}</span>
        <span v-if="adapterStatusLabel" class="gateway-meta">· 适配器：{{ adapterStatusLabel }}</span>
      </div>
      <div class="gateway-health-right">
        <el-button size="small" :loading="statusLoading" @click="loadStatus">刷新状态</el-button>
        <el-button size="small" type="warning" plain :disabled="!gatewayHealth.reachable" :loading="restarting" @click="handleRestartAdapter">
          重启 {{ adapterName }}
        </el-button>
        <el-button size="small" type="primary" @click="openForm(null)">新增{{ protocolShort }}设备</el-button>
      </div>
    </div>

    <div class="vls-page-card">
      <div class="gateway-toolbar">
        <el-input v-model="keyword" placeholder="搜索设备名称 / 设备ID / IP / 序列号" clearable style="width: 280px" @keyup.enter="loadList" @clear="loadList" />
        <el-select v-model="statusFilter" placeholder="全部状态" clearable style="width: 140px" @change="loadList">
          <el-option label="在线" value="ONLINE" />
          <el-option label="离线" value="OFFLINE" />
          <el-option label="未知" value="UNKNOWN" />
        </el-select>
        <el-button :loading="loading" @click="loadList">查询</el-button>
      </div>

      <el-table v-loading="loading" :data="devices" stripe style="width: 100%">
        <el-table-column prop="deviceName" label="设备名称" min-width="150" show-overflow-tooltip />
        <el-table-column prop="deviceId" label="设备ID" min-width="150" show-overflow-tooltip />
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 'ONLINE' ? 'success' : row.status === 'OFFLINE' ? 'danger' : 'info'" size="small">
              {{ row.status === 'ONLINE' ? '在线' : row.status === 'OFFLINE' ? '离线' : '未知' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="地址 / 端口" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ row.ipAddress || '—' }}<span v-if="row.port">:{{ row.port }}</span></template>
        </el-table-column>
        <el-table-column prop="channelNo" label="通道" width="70" />
        <el-table-column prop="address" label="安装位置" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">{{ row.address || (row.longitude && row.latitude ? `${row.longitude}, ${row.latitude}` : '未标定') }}</template>
        </el-table-column>
        <el-table-column label="操作" fixed="right" width="380">
          <template #default="{ row }">
            <div class="vls-table-actions">
              <el-button size="small" type="primary" link @click="openPreview(row)">预览</el-button>
              <el-button size="small" type="success" link :loading="snapLoadingId === row.id" @click="handleSnapshot(row)">抓拍</el-button>
              <el-button size="small" link @click="openLocation(row)">位置</el-button>
              <el-button size="small" link @click="openForm(row)">编辑</el-button>
              <el-button size="small" link @click="jumpPlayback(row)">录像</el-button>
              <el-button size="small" link @click="jumpScene(row)">排班</el-button>
              <SubDeviceActionButton v-if="isIsup" variant="table-group" :device-id="row.deviceId || `isup-${row.id}`" :device-name="row.deviceName || row.ipAddress || String(row.id)" protocol="ISUP" :row-id="row.id" />
              <el-button size="small" type="danger" link @click="handleDelete(row)">删除</el-button>
            </div>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :description="`暂无${protocolShort}设备，点击右上角新增设备接入独立协议网关`">
            <el-button type="primary" @click="openForm(null)">立即新增{{ protocolShort }}设备</el-button>
          </el-empty>
        </template>
      </el-table>
    </div>

    <!-- 新增 / 编辑设备弹窗 -->
    <el-dialog v-model="formVisible" :title="form.id ? `编辑${protocolShort}设备` : `新增${protocolShort}设备`" width="520px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
        <el-form-item label="设备名称" prop="deviceName">
          <el-input v-model="form.deviceName" placeholder="例如：东门球机" maxlength="100" />
        </el-form-item>
        <el-form-item label="设备ID" prop="deviceId">
          <el-input v-model="form.deviceId" :disabled="!!form.id" placeholder="ISUP 注册 ID 或大华唯一标识" maxlength="120" />
        </el-form-item>
        <el-form-item label="IP 地址" prop="ipAddress">
          <el-input v-model="form.ipAddress" placeholder="例如：192.168.1.108" />
        </el-form-item>
        <el-form-item label="端口 / 通道">
          <div style="display: flex; gap: 10px; width: 100%">
            <el-input-number v-model="form.port" :min="1" :max="65535" controls-position="right" style="flex: 1" />
            <el-input-number v-model="form.channelNo" :min="1" :max="256" controls-position="right" style="width: 110px" />
          </div>
        </el-form-item>
        <el-form-item label="用户名">
          <el-input v-model="form.username" placeholder="可选" autocomplete="off" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input v-model="form.password" type="password" show-password autocomplete="new-password"
            :placeholder="form.id ? '留空表示不修改已保存密码' : '输入设备登录密码（后端加密存储）'" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="300" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitForm">保存</el-button>
      </template>
    </el-dialog>

    <!-- 实时预览 + 云台 PTZ 弹窗 -->
    <el-dialog v-model="previewVisible" :title="`实时预览 · ${previewDevice?.deviceName || ''}`" width="840px" destroy-on-close @closed="closePreview">
      <div class="preview-shell">
        <div v-loading="previewLoading" class="preview-video-box">
          <video ref="previewVideo" autoplay muted playsinline controls class="preview-video" />
          <div v-if="previewError" class="preview-err">{{ previewError }}</div>
        </div>
        <div class="ptz-panel">
          <div class="ptz-title">云台控制 (PTZ)</div>
          <div class="ptz-grid">
            <el-button @mousedown="ptzCmd('upleft', false)" @mouseup="ptzCmd('upleft', true)">↖</el-button>
            <el-button @mousedown="ptzCmd('up', false)" @mouseup="ptzCmd('up', true)">↑</el-button>
            <el-button @mousedown="ptzCmd('upright', false)" @mouseup="ptzCmd('upright', true)">↗</el-button>
            <el-button @mousedown="ptzCmd('left', false)" @mouseup="ptzCmd('left', true)">←</el-button>
            <el-button @click="ptzCmd('stop', true)">■</el-button>
            <el-button @mousedown="ptzCmd('right', false)" @mouseup="ptzCmd('right', true)">→</el-button>
            <el-button @mousedown="ptzCmd('downleft', false)" @mouseup="ptzCmd('downleft', true)">↙</el-button>
            <el-button @mousedown="ptzCmd('down', false)" @mouseup="ptzCmd('down', true)">↓</el-button>
            <el-button @mousedown="ptzCmd('downright', false)" @mouseup="ptzCmd('downright', true)">↘</el-button>
          </div>
          <div class="ptz-zoom">
            <el-button size="small" @mousedown="ptzCmd('zoomin', false)" @mouseup="ptzCmd('zoomin', true)">变倍+</el-button>
            <el-button size="small" @mousedown="ptzCmd('zoomout', false)" @mouseup="ptzCmd('zoomout', true)">变倍-</el-button>
          </div>
          <el-button type="success" size="small" :loading="snapLoadingId === previewDevice?.id" @click="previewDevice && handleSnapshot(previewDevice)">立即抓拍</el-button>
        </div>
      </div>
    </el-dialog>

    <!-- 抓拍预览弹窗 -->
    <el-dialog v-model="snapVisible" title="实时抓拍预览" width="680px" destroy-on-close @closed="revokeSnap">
      <div style="text-align: center">
        <img v-if="snapUrl" :src="snapUrl" alt="抓拍图像" style="max-width: 100%; border-radius: 8px" />
      </div>
      <template #footer>
        <el-button @click="snapVisible = false">关闭</el-button>
        <el-button type="primary" :disabled="!snapUrl" @click="downloadSnap">下载抓拍</el-button>
      </template>
    </el-dialog>

    <!-- 地图选点弹窗 -->
    <el-dialog v-model="locationVisible" title="标注设备位置" width="720px" destroy-on-close>
      <MapLocation :position="locationInitial" :toponym="locationDevice?.address || ''" @update-value="saveLocation" />
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import Hls from 'hls.js'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  getGatewayStatus,
  restartGatewayAdapter,
  listGatewayDevices,
  createGatewayDevice,
  updateGatewayDevice,
  updateGatewayLocation,
  deleteGatewayDevice,
  openGatewayLive,
  stopGatewayLive,
  controlGatewayPtz,
  captureGatewaySnapshot
} from '@/api/cameraGateway'
import { ZLMRTCClient } from '@/components/rtcPlayer/js/ZLMRTCClient'
import { resolveZlmPlaybackUrl } from '@/utils/zlmPlaybackUrl'
import MapLocation from '@/components/MapLocation/index.vue'
import SubDeviceActionButton from '@/components/SubDeviceActionButton.vue'

const props = defineProps({
  protocol: { type: String, required: true }
})

const router = useRouter()
const isIsup = computed(() => props.protocol.toUpperCase() === 'ISUP')
const protocolShort = computed(() => isIsup.value ? 'ISUP' : '大华')
const protocolTitle = computed(() => isIsup.value ? '海康 ISUP 5.0 协议设备' : '大华 NetSDK 协议设备')
const adapterName = computed(() => isIsup.value ? 'HIK_ISUP' : 'DAHUA_NETSDK')

const gatewayHealth = ref({ reachable: false, baseUrl: '', status: null })
const statusLoading = ref(false)
const restarting = ref(false)
const loading = ref(false)
const saving = ref(false)
const devices = ref([])
const keyword = ref('')
const statusFilter = ref('')

const adapterStatusLabel = computed(() => {
  const adapters = gatewayHealth.value?.status?.adapters
  if (!adapters) return ''
  const item = Array.isArray(adapters) ? adapters.find(a => a.name === adapterName.value) : adapters[adapterName.value]
  if (!item) return ''
  const state = String(item.state || '').toUpperCase()
  if (state === 'UP') return `运行中（在线 ${item.onlineDevices ?? 0}）`
  if (state === 'DOWN') return '异常熔断'
  if (state === 'DISABLED') return '未启用'
  if (state === 'STARTING') return '启动中'
  return item.running || item.enabled ? '运行中' : '未启动'
})

const formVisible = ref(false)
const formRef = ref(null)
const form = ref(emptyForm())
const rules = {
  deviceName: [{ required: true, message: '请输入设备名称', trigger: 'blur' }],
  deviceId: [{ required: true, message: '请输入设备ID', trigger: 'blur' }]
}

function emptyForm() {
  return {
    id: null,
    protocol: props.protocol.toUpperCase(),
    deviceName: '',
    deviceId: '',
    ipAddress: '',
    port: isIsup.value ? 7660 : 37777,
    channelNo: 1,
    username: '',
    password: '',
    remark: ''
  }
}

async function loadStatus() {
  statusLoading.value = true
  try {
    const res = await getGatewayStatus()
    gatewayHealth.value = res?.data || { reachable: false }
  } catch {
    gatewayHealth.value = { reachable: false }
  } finally {
    statusLoading.value = false
  }
}

async function handleRestartAdapter() {
  restarting.value = true
  try {
    await restartGatewayAdapter(adapterName.value)
    ElMessage.success(`${adapterName.value} 适配器已触发重启`)
    await loadStatus()
  } catch (err) {
    ElMessage.error(err?.message || '重启适配器失败')
  } finally {
    restarting.value = false
  }
}

async function loadList() {
  loading.value = true
  try {
    const res = await listGatewayDevices({
      protocol: props.protocol.toUpperCase(),
      keyword: keyword.value || undefined,
      status: statusFilter.value || undefined
    })
    devices.value = Array.isArray(res?.data) ? res.data : []
  } catch (err) {
    ElMessage.error(err?.message || '加载设备列表失败')
  } finally {
    loading.value = false
  }
}

function openForm(row) {
  form.value = row ? {
    id: row.id,
    protocol: props.protocol.toUpperCase(),
    deviceName: row.deviceName || '',
    deviceId: row.deviceId || '',
    ipAddress: row.ipAddress || '',
    port: row.port || (isIsup.value ? 7660 : 37777),
    channelNo: row.channelNo || 1,
    username: row.username || '',
    password: '',
    remark: row.remark || ''
  } : emptyForm()
  formVisible.value = true
}

async function submitForm() {
  await formRef.value?.validate()
  saving.value = true
  try {
    const payload = { ...form.value }
    if (!payload.password) delete payload.password
    if (payload.id) {
      await updateGatewayDevice(payload.id, payload)
      ElMessage.success('设备信息已更新')
    } else {
      await createGatewayDevice(payload)
      ElMessage.success('设备已添加')
    }
    formVisible.value = false
    await loadList()
  } catch (err) {
    ElMessage.error(err?.message || '保存失败')
  } finally {
    saving.value = false
  }
}

async function handleDelete(row) {
  try {
    await ElMessageBox.confirm(`确认删除设备「${row.deviceName || row.deviceId}」？`, '删除确认', {
      type: 'warning',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await deleteGatewayDevice(row.id)
    ElMessage.success('设备已删除')
    await loadList()
  } catch (err) {
    ElMessage.error(err?.message || '删除失败')
  }
}

const previewVisible = ref(false)
const previewLoading = ref(false)
const previewDevice = ref(null)
const previewVideo = ref(null)
const previewError = ref('')
let rtcPlayer = null
let hlsPlayer = null

async function openPreview(row) {
  previewDevice.value = row
  previewVisible.value = true
  previewLoading.value = true
  previewError.value = ''
  await nextTick()
  try {
    const res = await openGatewayLive(row.id)
    const info = res?.data || {}
    const rtcUrl = info.webrtcUrl || info.webrtc || info.rtcs || info.rtc
    const hlsUrl = info.hlsUrl || info.hls
    const flvUrl = info.flvUrl || info.flv || info.url
    if (rtcUrl && previewVideo.value) {
      rtcPlayer = new ZLMRTCClient.Endpoint({
        element: previewVideo.value,
        debug: false,
        zlmsdpUrl: resolveZlmPlaybackUrl(rtcUrl),
        useCamera: false,
        audioEnable: true,
        videoEnable: true,
        recvOnly: true,
        usedatachannel: false
      })
    } else if (hlsUrl && previewVideo.value) {
      if (Hls.isSupported()) {
        hlsPlayer = new Hls({ lowLatencyMode: true })
        hlsPlayer.loadSource(hlsUrl)
        hlsPlayer.attachMedia(previewVideo.value)
      } else if (previewVideo.value.canPlayType('application/vnd.apple.mpegurl')) {
        previewVideo.value.src = hlsUrl
      } else {
        previewError.value = '当前浏览器不支持 HLS 播放，请检查 WebRTC 配置'
      }
    } else if (flvUrl) {
      previewError.value = '网关仅返回 FLV/RTSP 流，请在视频广场中预览或配置 ZLM WebRTC/HLS 地址'
    } else {
      previewError.value = '网关未返回可播放流地址，请确认设备在线及 ZLM 已连通'
    }
  } catch (err) {
    previewError.value = err?.message || '开启预览失败'
  } finally {
    previewLoading.value = false
  }
}

function closePreview() {
  if (rtcPlayer?.close) rtcPlayer.close()
  rtcPlayer = null
  if (hlsPlayer?.destroy) hlsPlayer.destroy()
  hlsPlayer = null
  if (previewVideo.value) {
    previewVideo.value.removeAttribute('src')
    previewVideo.value.srcObject = null
  }
  if (previewDevice.value?.id) {
    stopGatewayLive(previewDevice.value.id).catch(() => {})
  }
  previewDevice.value = null
}

async function ptzCmd(action, stop) {
  if (!previewDevice.value?.id) return
  try {
    await controlGatewayPtz(previewDevice.value.id, {
      channel: previewDevice.value.channelNo || 1,
      action,
      speed: 50,
      stop
    })
  } catch (err) {
    if (!stop) ElMessage.warning(err?.message || '云台指令发送失败')
  }
}

const snapVisible = ref(false)
const snapLoadingId = ref(null)
const snapUrl = ref('')

function revokeSnap() {
  if (snapUrl.value) {
    URL.revokeObjectURL(snapUrl.value)
    snapUrl.value = ''
  }
}

async function handleSnapshot(row) {
  snapLoadingId.value = row.id
  revokeSnap()
  try {
    const blob = await captureGatewaySnapshot(row.id, row.channelNo || 1)
    snapUrl.value = URL.createObjectURL(blob)
    snapVisible.value = true
  } catch (err) {
    ElMessage.error(err?.message || '抓拍失败，请确认设备在线')
  } finally {
    snapLoadingId.value = null
  }
}

function downloadSnap() {
  if (!snapUrl.value) return
  const a = document.createElement('a')
  a.href = snapUrl.value
  a.download = `snapshot-${props.protocol.toLowerCase()}-${Date.now()}.jpg`
  document.body.appendChild(a)
  a.click()
  a.remove()
}

const locationVisible = ref(false)
const locationDevice = ref(null)
const locationInitial = computed(() => {
  const d = locationDevice.value
  return d && d.longitude && d.latitude ? [Number(d.longitude), Number(d.latitude)] : null
})

function openLocation(row) {
  locationDevice.value = row
  locationVisible.value = true
}

async function saveLocation(val) {
  if (!locationDevice.value?.id) return
  try {
    await updateGatewayLocation(locationDevice.value.id, {
      longitude: val.lng,
      latitude: val.lat,
      address: val.address || ''
    })
    ElMessage.success('设备位置已保存')
    locationVisible.value = false
    await loadList()
  } catch (err) {
    ElMessage.error(err?.message || '保存位置失败')
  }
}

const jumpPlayback = (row) => router.push({ path: '/video-playback', query: { protocol: props.protocol.toUpperCase(), rowId: String(row.id) } })
const jumpScene = (row) => router.push({ path: '/scene-governance', query: { cameraKey: `${props.protocol.toUpperCase()}:${row.id}:${row.channelNo || 1}` } })

onMounted(() => {
  loadStatus()
  loadList()
})
onBeforeUnmount(() => {
  closePreview()
  revokeSnap()
})
</script>

<style scoped>
.gateway-device-page { display: flex; flex-direction: column; gap: 14px; padding: 14px; }
.gateway-health-bar { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 12px; }
.gateway-health-left, .gateway-health-right { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.gateway-meta { font-size: 12px; color: #64748b; }
.gateway-toolbar { display: flex; align-items: center; gap: 10px; margin-bottom: 14px; flex-wrap: wrap; }
.preview-shell { display: grid; grid-template-columns: minmax(0, 1fr) 190px; gap: 16px; }
.preview-video-box { position: relative; min-height: 360px; background: #0f172a; border-radius: 10px; overflow: hidden; display: flex; align-items: center; justify-content: center; }
.preview-video { width: 100%; height: 100%; max-height: 440px; object-fit: contain; }
.preview-err { position: absolute; color: #f8fafc; padding: 16px; text-align: center; }
.ptz-panel { display: flex; flex-direction: column; gap: 10px; background: #f8fafc; padding: 12px; border-radius: 10px; }
.ptz-title { font-size: 13px; font-weight: 600; color: #1e293b; text-align: center; }
.ptz-grid { display: grid; grid-template-columns: repeat(3, 1fr); gap: 6px; }
.ptz-grid .el-button { margin: 0; padding: 8px 0; }
.ptz-zoom { display: flex; justify-content: space-between; gap: 8px; }
.ptz-zoom .el-button { flex: 1; margin: 0; }
@media (max-width: 780px) { .preview-shell { grid-template-columns: 1fr; } }
</style>
