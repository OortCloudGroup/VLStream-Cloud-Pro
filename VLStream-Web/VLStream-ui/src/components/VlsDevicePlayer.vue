<template>
  <div ref="playerRoot" v-loading="loading" class="vls-device-player" :class="{ 'is-compact-status': compactStatus, 'is-fill-stage': hideControls }">
    <CameraRtcPlayer v-if="cameraConfig" :device-id="cameraConfig.cameraId" :socket-url="cameraConfig.socketUrl" :compact-status="compactStatus" :hide-controls="hideControls" @status-change="forwardStatus" @video-size="forwardVideoSize" />
    <RtcPlayer v-else-if="rtcUrl" :video-url="rtcUrl" :compact-status="compactStatus" :hide-controls="hideControls" @status-change="handleRtcStatus" @video-size="forwardVideoSize" />
    <el-empty v-else-if="!loading" :description="compactStatus ? $tp('无信号') : error || $tp('设备没有上报可用视频流')" />
    <div v-if="compactStatus && rtcUrl && rtcStatus === 'failed'" class="rtc-no-signal" role="status">{{ $tp('无信号') }}</div>
  </div>
</template>

<script setup>
import { onBeforeUnmount, ref, watch } from 'vue'
import { usePreviewReconnect } from '@/composables/usePreviewReconnect'
import CameraRtcPlayer from '@/components/CameraRtcPlayer.vue'
import RtcPlayer from '@/components/rtcPlayer/index.vue'
import { getMqttDeviceStreams, getMqttDeviceDetail, createMqttDevicePreview,
  getMqttSquareStatus, getMqttSquareStreams, createMqttSquarePreview } from '@/api/vlstreamMqttDevice'
import { monitorDevicePreview } from '@/utils/devicePreviewGuard'
import { CAMERA_RTC_SOCKET_URL, parseCameraRtcConfig } from '@/utils/oplayer'
import { squareCameraRtcConfig } from '@/utils/squareCameraRtc.mjs'

const props = defineProps({ device: { type: Object, required: true }, streamId: { type: [String, Number], default: null }, compactStatus: { type: Boolean, default: false }, hideControls: { type: Boolean, default: false }, square: { type: Boolean, default: false } })
const emit = defineEmits(['status-change', 'video-size'])
const loading = ref(false)
const playerRoot = ref(null)
const error = ref('')
const cameraConfig = ref(null)
const rtcUrl = ref('')
const rtcStatus = ref('')
const forwardStatus = status => emit('status-change', status)
const forwardVideoSize = size => emit('video-size', size)
const handleRtcStatus = status => {
  if (['playing', 'failed'].includes(status?.state)) rtcStatus.value = status.state
  emit('status-change', status)
}
let generation = 0
let stopMonitor = () => {}
const retryVersion = ref(0)
usePreviewReconnect({ enabled: () => props.compactStatus && !cameraConfig.value, failed: () => !!error.value || rtcStatus.value === 'failed',
  busy: () => loading.value, reconnect: () => { retryVersion.value++ }, media: () => playerRoot.value?.querySelector('video') })
watch([() => props.device.id, () => props.device.online, () => props.streamId, retryVersion], async ([id, online, streamId]) => {
  stopMonitor()
  const current = ++generation
  cameraConfig.value = null
  rtcUrl.value = ''
  rtcStatus.value = ''
  error.value = ''
  loading.value = true
  emit('status-change', { state: 'connecting', message: '正在获取视频流…' })
  try {
    if (online !== true && !props.square) {
      error.value = '设备离线，不允许播放'
      emit('status-change', { state: 'failed', message: error.value })
      return
    }
    const requestOptions = { silentError: props.compactStatus }
    const getStatus = () => props.square ? getMqttSquareStatus(id) : getMqttDeviceDetail(id, requestOptions)
    const device = (await getStatus())?.data?.device
    if (current !== generation) return
    if (device?.online !== true) {
      error.value = '设备离线，不允许播放'
      emit('status-change', { state: 'failed', message: error.value })
      return
    }
    const streams = (await (props.square ? getMqttSquareStreams(id) : getMqttDeviceStreams(id, requestOptions)))?.data || []
    if (current !== generation) return
    const preferred = streamId == null
      ? streams.find(stream => stream.defaultStream) || streams[0]
      : streams.find(stream => String(stream.id) === String(streamId))
    if (!preferred) {
      error.value = '设备没有上报可用视频流'
      emit('status-change', { state: 'failed', message: error.value })
      return
    }
    const preview = (await (props.square ? createMqttSquarePreview(id, preferred.id) : createMqttDevicePreview(id, preferred.id, requestOptions)))?.data || {}
    if (current !== generation) return
    if (preview.playMode === 'cameraRTC' && (preview.cameraId || preview.url)) {
      cameraConfig.value = preview.cameraId ? squareCameraRtcConfig(preview.cameraId, CAMERA_RTC_SOCKET_URL) : parseCameraRtcConfig(preview.url)
    } else {
      rtcUrl.value = location.protocol === 'https:' ? (preview.rtcs || preview.webrtcUrl) : (preview.rtc || preview.webrtcUrl)
      if (!rtcUrl.value) {
        error.value = 'WVP 未返回可用播放地址'
        emit('status-change', { state: 'failed', message: error.value })
        return
      }
    }
    stopMonitor = monitorDevicePreview(async () => (await getStatus())?.data?.device, () => {
      generation += 1
      cameraConfig.value = null
      rtcUrl.value = ''
      rtcStatus.value = ''
      loading.value = false
      error.value = '设备离线或状态无法确认，已停止播放'
      emit('status-change', { state: 'failed', message: error.value })
    })
  } catch (cause) {
    if (current === generation) {
      error.value = cause?.response?.data?.msg || cause?.message || '创建预览失败'
      emit('status-change', { state: 'failed', message: error.value })
    }
  } finally {
    if (current === generation) loading.value = false
  }
}, { immediate: true })
onBeforeUnmount(() => { generation += 1; stopMonitor() })
defineExpose({ reconnect: () => { retryVersion.value++ } })
</script>

<style scoped>
.vls-device-player { width: 100%; height: 100%; min-height: 180px; background: #000; }
.vls-device-player.is-compact-status { position: relative; min-height: 0; }
.vls-device-player.is-fill-stage { position: relative; min-height: 0; }
.vls-device-player.is-fill-stage :deep(#rtcPlayer) { width: 100%; height: 100%; }
.vls-device-player.is-fill-stage :deep(#webRtcPlayerBox) { width: 100%; height: 100%; max-height: none; object-fit: contain; }
.vls-device-player.is-fill-stage :deep(.el-empty) { height: 100%; box-sizing: border-box; }
.vls-device-player.is-fill-stage :deep(.el-empty__description p) { color: #cbd5e1; }
.is-compact-status :deep(.el-empty) { height: 100%; box-sizing: border-box; }
.is-compact-status :deep(.el-empty__image) { display: none; }
.rtc-no-signal { position: absolute; inset: 0; display: grid; place-items: center; background: #000; color: #fff; pointer-events: none; }
</style>
