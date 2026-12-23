<template>
  <div v-loading="loading" class="pro-page iot-detail-page-shell">
    <UnifiedDeviceDetailPanel
      mode="page"
      :loading="loading"
      :detaching="detaching"
      :is-video-surface="isVideoSurface"
      :back-label="backLabel"
      :device-id="deviceId"
      :wvp-device="null"
      :runtime-profile="runtimeProfile"
      :sub-devices="subDevices"
      :parent-device="parentDevice"
      :sibling-sub-devices="siblingSubDevices"
      :now="clockNow"
      :can-detach="Boolean(device.parentGatewayDeviceId || parentDevice?.deviceId)"
      :can-mount-sub-devices="canMountSub"
      :initial-tab="initialTab"
      :initial-target="initialTarget"
      :preferred-model-ids="preferredModelIds"
      @back="handleBack"
      @refresh="loadAll"
      @select-device="handleSelectDevice"
      @open-sub-manager="subManager.visible = true"
      @detach="handleDetachSelf"
      @model-bound="handleModelBound"
      @updated="loadAll"
    >
      <template v-if="hasVideoTrait || hasPtzTrait" #overview-video>
        <div class="idd-video-section">
          <div class="idd-video-head">
            <div class="pro-section-title">{{ $tp('实时视频与云台控制') }}</div>
            <span class="idd-meta-text">{{ $tp('音视频流经媒体服务实时传输，平台控制云台方向与通道状态') }}</span>
          </div>
          <div class="idd-video-grid" :class="{ 'has-ptz': hasPtzTrait }">
            <div class="idd-video-box">
              <VlsDevicePlayer v-if="wvpVideoRef" :device="wvpVideoRef" />
              <div v-else class="idd-video-placeholder">
                <strong>{{ $tp('已开通音视频流能力') }}</strong>
                <p>{{ $tp('主码流') }}: {{ shadow.reported?.main_stream_url || parsedAdapterRef?.streamUrl || $tp('待设备上报或视频接入绑定') }}</p>
                <p>{{ $tp('分辨率') }}: {{ shadow.reported?.resolution || '-' }} · {{ $tp('码率') }}: {{ shadow.reported?.bitrate_kbps || '-' }} kbps</p>
                <el-button
                  v-if="parsedAdapterRef?.wvpProtocol && parsedAdapterRef.wvpProtocol !== 'VLSTREAM'"
                  type="primary"
                  link
                  @click="router.push('/video-square')"
                >
                  {{ $tp('前往视频广场查看实时画面') }} →
                </el-button>
              </div>
            </div>
            <div v-if="hasPtzTrait && canControlPtz" class="idd-ptz-box">
              <h4>{{ $tp('云台控制') }}</h4>
              <div class="idd-ptz-pad">
                <el-button size="small" :loading="ptzBusy" @click="invokePtz('UP')">▲</el-button>
                <div class="idd-ptz-mid">
                  <el-button size="small" :loading="ptzBusy" @click="invokePtz('LEFT')">◀</el-button>
                  <el-button v-if="hasPtzStopService" size="small" type="danger" plain :loading="ptzBusy" @click="invokeSimpleService('ptz_stop')">■</el-button>
                  <el-button size="small" :loading="ptzBusy" @click="invokePtz('RIGHT')">▶</el-button>
                </div>
                <el-button size="small" :loading="ptzBusy" @click="invokePtz('DOWN')">▼</el-button>
              </div>
              <div class="idd-ptz-meta">
                <span>{{ $tp('水平角') }}: {{ shadow.reported?.pan_angle ?? '-' }}°</span>
                <span>{{ $tp('俯仰角') }}: {{ shadow.reported?.tilt_angle ?? '-' }}°</span>
              </div>
            </div>
          </div>
        </div>
      </template>
    </UnifiedDeviceDetailPanel>

    <SubDeviceManagerDrawer
      v-model="subManager.visible"
      :parent-device="subManagerParent"
      :preferred-product-ids="preferredModelIds"
      @changed="loadAll"
    />
  </div>
</template>

<script setup>
import '@/assets/style/pro-design.scss'
import { computed, defineAsyncComponent, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  detachIotSubDevice,
  getIotDeviceRuntimeProfile,
  invokeIotDeviceService
} from '@/api/proIot'
import { getMqttDeviceDetail } from '@/api/vlstreamMqttDevice'
import { mapLegacyDetailSectionToTab } from '@/utils/deviceRuntimeDetail.mjs'
import { invalidateSubDeviceIndex } from '@/utils/subDeviceIndexStore'
import { translatePhrase as tp } from '@/i18n'
import UnifiedDeviceDetailPanel from '@/components/UnifiedDeviceDetailPanel.vue'
import SubDeviceManagerDrawer from '@/components/SubDeviceManagerDrawer.vue'

defineOptions({ name: 'IotDeviceDetailView' })

const VlsDevicePlayer = defineAsyncComponent(() => import('@/components/VlsDevicePlayer.vue'))

const route = useRoute()
const router = useRouter()
const deviceId = computed(() => String(route.params.deviceId || ''))
const initialTab = computed(() => mapLegacyDetailSectionToTab(route.query.section))
const initialTarget = computed(() => String(route.query.target || '').trim())

const loading = ref(false)
const detaching = ref(false)
const ptzBusy = ref(false)
const runtimeProfile = ref(null)
const wvpDetailRow = ref(null)
const clockNow = ref(Date.now())
let clockTimer

const subManager = reactive({ visible: false })

const device = computed(() => runtimeProfile.value?.device || {})
const traitCodes = computed(() => (Array.isArray(runtimeProfile.value?.traitCodes) ? runtimeProfile.value.traitCodes : []))
const shadow = computed(() => runtimeProfile.value?.shadow || { reported: {}, desired: {}, delta: {} })
const subDevices = computed(() => (Array.isArray(runtimeProfile.value?.subDevices) ? runtimeProfile.value.subDevices : []))
const parentDevice = computed(() => runtimeProfile.value?.parentDevice || null)
const siblingSubDevices = computed(() => (Array.isArray(runtimeProfile.value?.siblingSubDevices) ? runtimeProfile.value.siblingSubDevices : []))
const preferredModelIds = computed(() => {
  const list = runtimeProfile.value?.blueprintSubModels
  if (!Array.isArray(list)) return []
  return list.map(item => item?.subProductId || item?.subProduct?.id).filter(Boolean)
})

const hasVideoTrait = computed(() => traitCodes.value.includes('video_stream'))
const hasPtzTrait = computed(() => traitCodes.value.includes('ptz_control'))
const tslServiceIds = computed(() => {
  const list = runtimeProfile.value?.tsl?.services
  return new Set(Array.isArray(list) ? list.map(s => s?.identifier).filter(Boolean) : [])
})
const hasPtzStopService = computed(() => tslServiceIds.value.has('ptz_stop'))
const canControlPtz = computed(() => tslServiceIds.value.has('ptz_move') || tslServiceIds.value.has('ptz_control') || hasPtzStopService.value)
const parsedAdapterRef = computed(() => {
  if (!device.value.externalAdapterRefJson) return null
  try {
    return typeof device.value.externalAdapterRefJson === 'string'
      ? JSON.parse(device.value.externalAdapterRefJson)
      : device.value.externalAdapterRefJson
  } catch {
    return null
  }
})
const isVideoSurface = computed(() => hasVideoTrait.value || Boolean(parsedAdapterRef.value?.wvpProtocol))

const backLabel = computed(() => (isVideoSurface.value ? tp('返回 VLStream 设备') : tp('返回其他设备')))
const canMountSub = computed(() => (
  device.value?.nodeType !== 'SUB_DEVICE' || Boolean(parentDevice.value?.deviceId)
))

const subManagerParent = computed(() => {
  const targetParent = parentDevice.value?.deviceId ? parentDevice.value : device.value
  return {
    deviceId: targetParent.deviceId || deviceId.value,
    deviceName: targetParent.deviceName || targetParent.deviceId || deviceId.value,
    protocol: '',
    ensured: true
  }
})

const wvpVideoRef = computed(() => {
  const refObj = parsedAdapterRef.value
  if (!refObj?.wvpRowId || String(refObj.wvpProtocol || '').toUpperCase() !== 'VLSTREAM') return null
  if (wvpDetailRow.value?.id) return wvpDetailRow.value
  return {
    id: refObj.wvpRowId,
    deviceId: device.value.deviceId,
    deviceName: device.value.deviceName,
    online: device.value.onlineStatus === 'ONLINE'
  }
})

let loadSeq = 0
async function loadAll() {
  const targetId = deviceId.value
  if (!targetId) return
  const seq = ++loadSeq
  loading.value = true
  wvpDetailRow.value = null
  try {
    const res = await getIotDeviceRuntimeProfile(targetId)
    if (seq !== loadSeq) return
    runtimeProfile.value = res?.data || { bound: false, deviceId: targetId }
    const refRaw = runtimeProfile.value?.device?.externalAdapterRefJson
    if (refRaw) {
      try {
        const parsed = typeof refRaw === 'string' ? JSON.parse(refRaw) : refRaw
        if (parsed?.wvpRowId && String(parsed.wvpProtocol || '').toUpperCase() === 'VLSTREAM') {
          const detailRes = await getMqttDeviceDetail(parsed.wvpRowId).catch(() => null)
          if (seq === loadSeq && detailRes?.data) {
            wvpDetailRow.value = detailRes.data
          }
        }
      } catch { /* ignore malformed ref json */ }
    }
  } catch (err) {
    if (seq !== loadSeq) return
    runtimeProfile.value = { bound: false, deviceId: targetId }
    ElMessage.error(err?.response?.data?.msg || err?.message || tp('加载设备详情失败'))
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

function handleBack() {
  if (isVideoSurface.value) {
    router.push('/vlstream/device')
    return
  }
  router.push('/other-devices')
}

function handleSelectDevice(targetId) {
  const cleanId = String(targetId || '').trim()
  if (!cleanId) {
    if (parentDevice.value?.deviceId) {
      router.push(`/iot-devices/${encodeURIComponent(parentDevice.value.deviceId)}`)
    }
    return
  }
  if (cleanId === deviceId.value) return
  router.push(`/iot-devices/${encodeURIComponent(cleanId)}`)
}

function handleModelBound(updatedProfile) {
  if (updatedProfile) runtimeProfile.value = updatedProfile
  void loadAll()
}

async function handleDetachSelf() {
  const targetId = deviceId.value
  if (!targetId || detaching.value) return
  try {
    await ElMessageBox.confirm(
      tp('确认解除该子设备与所属主设备的绑定关系吗？'),
      tp('解绑确认'),
      { type: 'warning' }
    )
  } catch { return }
  detaching.value = true
  try {
    const parentId = parentDevice.value?.deviceId || ''
    await detachIotSubDevice(targetId)
    invalidateSubDeviceIndex()
    ElMessage.success(tp('已解绑子设备'))
    if (parentId) {
      router.push(`/iot-devices/${encodeURIComponent(parentId)}`)
    } else {
      await loadAll()
    }
  } catch (err) {
    ElMessage.error(err?.response?.data?.msg || err?.message || tp('解绑失败'))
  } finally {
    detaching.value = false
  }
}

async function invokeSimpleService(identifier, params = {}) {
  if (ptzBusy.value) return
  ptzBusy.value = true
  try {
    const res = await invokeIotDeviceService(deviceId.value, identifier, params)
    const status = String(res?.data?.status || '').toUpperCase()
    if (status === 'PENDING') {
      ElMessage.warning(res?.data?.errorMessage || tp('设备当前离线，指令已暂存待同步'))
    } else {
      ElMessage.success(tp('服务指令已发送'))
    }
    await loadAll()
  } catch (err) {
    ElMessage.error(err?.response?.data?.msg || err?.message || tp('指令下发失败'))
  } finally {
    ptzBusy.value = false
  }
}

async function invokePtz(direction) {
  const svcId = tslServiceIds.value.has('ptz_move') ? 'ptz_move' : 'ptz_control'
  await invokeSimpleService(svcId, { direction, speed: 5 })
}

watch(deviceId, () => {
  subManager.visible = false
  void loadAll()
})

onMounted(() => {
  clockTimer = setInterval(() => { clockNow.value = Date.now() }, 1000)
  void loadAll()
})

onBeforeUnmount(() => {
  clearInterval(clockTimer)
})
</script>

<style scoped>
.iot-detail-page-shell {
  padding-bottom: 84px;
}

.idd-video-section {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.idd-video-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.idd-meta-text {
  font-size: 12px;
  color: #64748b;
}

.idd-video-grid {
  display: grid;
  grid-template-columns: 1fr;
  gap: 14px;
}

.idd-video-grid.has-ptz {
  grid-template-columns: 2fr 1fr;
}

.idd-video-box {
  background: #0f172a;
  border-radius: 10px;
  min-height: 220px;
  overflow: hidden;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #e2e8f0;
}

.idd-video-placeholder {
  padding: 24px;
  text-align: center;
  font-size: 13px;
}

.idd-ptz-box {
  background: #f8fafd;
  border: 1px solid #e6edf7;
  border-radius: 10px;
  padding: 16px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
}

.idd-ptz-box h4 {
  margin: 0;
  font-size: 14px;
}

.idd-ptz-pad {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
}

.idd-ptz-mid {
  display: flex;
  gap: 6px;
}

.idd-ptz-meta {
  display: flex;
  gap: 12px;
  font-size: 12px;
  color: #475569;
}

@media (max-width: 960px) {
  .idd-video-grid.has-ptz {
    grid-template-columns: 1fr;
  }
}
</style>
