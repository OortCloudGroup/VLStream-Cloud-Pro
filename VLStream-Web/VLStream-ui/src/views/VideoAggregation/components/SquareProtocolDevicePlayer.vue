<template>
  <div v-loading="loading" class="square-protocol-player" :class="{ 'is-compact-status': compactStatus }">
    <video v-show="!error && !directUrl" ref="video" autoplay muted playsinline :controls="!compactStatus" @playing="onPlaying" />
    <Hikvision v-if="directRtsp" :rtsp="directRtsp" />
    <CameraRtcPlayer v-if="directCamera" :device-id="directCamera.cameraId" :socket-url="directCamera.socketUrl" :compact-status="compactStatus" />
    <div v-show="directUrl && !directRtsp && !directCamera" ref="directContainer" class="direct-player" />
    <div v-if="error" class="preview-error" role="status">
      <p>{{ $tp(compactStatus ? '无信号' : error) }}</p>
      <div class="preview-error-actions">
        <el-button size="small" type="primary" @click.stop="connect">{{ $tp('重新连接') }}</el-button>
        <el-button v-if="canPlaybackFallback" size="small" @click.stop="emit('open-playback')">{{ $tp('查看回放') }}</el-button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { usePreviewReconnect } from '@/composables/usePreviewReconnect'
import request from '@/utils/wvpRequest'
import { openGatewayLive, stopGatewayLive } from '@/api/cameraGateway'
import { getCustomDevice } from '@/api/customDevice'
import { startPlay } from '@/api/wvp/push'
import { ZLMRTCClient } from '@/components/rtcPlayer/js/ZLMRTCClient'
import { resolveZlmPlaybackUrl } from '@/utils/zlmPlaybackUrl'
import { registerPreviewSession, schedulePreviewStart } from '@/utils/previewSessions'
import { ensureOPlayer, createOPlayerOptions, getCustomStreamType } from '@/utils/customPlayer'
import Hikvision from '@/components/Hikvision/index.vue'
import CameraRtcPlayer from '@/components/CameraRtcPlayer.vue'
import { parseCameraRtcConfig } from '@/utils/oplayer'

const props = defineProps({ source: { type: Object, required: true }, deviceName: { type: String, default: '' }, compactStatus: { type: Boolean, default: false }, canPlaybackFallback: { type: Boolean, default: false } })
const emit = defineEmits(['open-playback'])
const video = ref(null), directContainer = ref(null), directUrl = ref(''), directRtsp = ref('')
const directCamera = ref(null)
const loading = ref(false), error = ref('')
let generation = 0, player = null, lease = null, gatewayRowId = null, heartbeat = null, connectionTimeout = null, unregisterLease = null
const release = session => session ? request({ url: `/custom/device/${session.deviceId}/preview/${session.id}`, method: 'delete', silentError: true })
  .catch(() => { /* Expiry retries cleanup without stopping another viewer or recording. */ }) : Promise.resolve()

function disconnect() {
  clearInterval(heartbeat); clearTimeout(connectionTimeout)
  heartbeat = null
  if (player?.close) player.close()
  if (player?.compInstance?.$destroy) player.compInstance.$destroy()
  player = null
  if (video.value) video.value.srcObject = null
  if (directContainer.value) directContainer.value.innerHTML = ''
  directUrl.value = ''; directRtsp.value = ''; directCamera.value = null
  if (gatewayRowId) {
    const id = gatewayRowId
    gatewayRowId = null
    stopGatewayLive(id).catch(() => {})
  }
  const previous = lease; lease = null
  unregisterLease?.(); unregisterLease = null
  return release(previous)
}

function onPlaying() { clearTimeout(connectionTimeout); loading.value = false }

async function connect() {
  const current = ++generation, source = props.source
  await disconnect()
  if (current !== generation) return
  loading.value = true; error.value = ''
  try {
    let response
    let fallbackDirectUrl = ''
    if (['ISUP', 'DAHUA'].includes(source.protocol)) {
      const liveRes = (await openGatewayLive(source.rowId, { silentError: props.compactStatus }))?.data || {}
      if (current !== generation) { stopGatewayLive(source.rowId).catch(() => {}); return }
      gatewayRowId = source.rowId
      const rtcUrl = liveRes.webrtcUrl || liveRes.webrtc || liveRes.rtcs || liveRes.rtc
      const directStream = liveRes.flvUrl || liveRes.flv || liveRes.hlsUrl || liveRes.hls || liveRes.url
      if (rtcUrl) {
        response = { streamInfo: { rtc: rtcUrl, rtcs: liveRes.rtcs || rtcUrl } }
        fallbackDirectUrl = directStream || ''
      } else if (directStream) {
        response = { playMode: 'DIRECT', url: directStream }
      } else {
        throw new Error('网关未返回可播放流地址')
      }
    } else if (source.protocol === 'CUSTOM') {
      try {
        const start = () => request({ url: `/custom/device/${source.rowId}/preview`, method: 'post',
          params: { lease: true }, timeout: 35000, silentError: props.compactStatus })
        // Thumbnails queue their starts so one page load cannot exhaust the camera's RTSP sessions.
        const started = props.compactStatus ? await schedulePreviewStart(start, () => current !== generation) : await start()
        if (!started) return
        response = started.data || {}
      } catch (cause) {
        // Older WVP returns only ZLM StreamContent. Direct HTTP sources used the
        // original query-authorized details in device management; keep that guard.
        if ((cause?.response?.data?.msg || cause?.message) !== '仅RTSP/RTMP流需要通过ZLM预览') throw cause
        if (current !== generation) return
        const device = (await getCustomDevice(source.rowId, { silentError: props.compactStatus })).data || {}
        const type = getCustomStreamType(device.streamUrl)
        if (!['cameraRTC', 'hls', 'flv', 'video', 'http'].includes(type)) throw cause
        response = { playMode: 'DIRECT', url: device.streamUrl }
      }
      const session = response.sessionId ? { deviceId: source.rowId, id: response.sessionId } : null
      if (current !== generation) { await release(session); return }
      lease = session
      if (session) unregisterLease = registerPreviewSession({ base: '/custom/device', deviceId: session.deviceId, id: session.id })
    } else {
      const options = { silentError: props.compactStatus }
      response = (await request({ url: `/onvif/device/${source.rowId}/square-playback`, method: 'post', ...options })).data || {}
      if (current !== generation) return
      if (response.playMode === 'PUSH') {
        response = (await startPlay(response.streamId, options)).data || {}
        if (current !== generation) return
      }
    }
    if (response.playMode === 'DIRECT') {
      if (!response.url) throw new Error('设备未配置可播放地址')
      directUrl.value = response.url
      const streamType = getCustomStreamType(response.url)
      if (streamType === 'cameraRTC') {
        directCamera.value = parseCameraRtcConfig(response.url); loading.value = false
      } else if (streamType === 'rtsp') {
        directRtsp.value = response.url; loading.value = false
      } else {
        await Promise.all([ensureOPlayer(), nextTick()])
        if (current !== generation) return
        const { playerConfig, playConfig } = createOPlayerOptions(response.url)
        player = new window.OToolBox.OPlayer(directContainer.value, playerConfig)
        player.play({ ...playConfig, name: props.deviceName })
        loading.value = false
      }
    } else {
      const info = response.streamInfo || response
      const url = location.protocol === 'https:' ? info.rtcs : info.rtc
      if (!url) throw new Error('WVP 未返回可用播放地址')
      player = new ZLMRTCClient.Endpoint({ element: video.value, debug: false,
        zlmsdpUrl: resolveZlmPlaybackUrl(url), useCamera: false, audioEnable: true, videoEnable: true,
        recvOnly: true, usedatachannel: false })
      const fail = async () => {
        if (current !== generation) return
        if (fallbackDirectUrl) {
          const urlToTry = fallbackDirectUrl
          fallbackDirectUrl = ''
          clearTimeout(connectionTimeout)
          if (player?.close) player.close()
          player = null
          if (video.value) video.value.srcObject = null
          try {
            directUrl.value = urlToTry
            await Promise.all([ensureOPlayer(), nextTick()])
            if (current !== generation) return
            const { playerConfig, playConfig } = createOPlayerOptions(urlToTry)
            player = new window.OToolBox.OPlayer(directContainer.value, playerConfig)
            player.play({ ...playConfig, name: props.deviceName })
            loading.value = false
            return
          } catch { /* fall through to error state */ }
        }
        error.value = 'WebRTC 连接失败'; loading.value = false; disconnect()
      }
      player.on(ZLMRTCClient.Events.WEBRTC_OFFER_ANWSER_EXCHANGE_FAILED, fail)
      player.on(ZLMRTCClient.Events.WEBRTC_ICE_CANDIDATE_ERROR, fail)
      connectionTimeout = setTimeout(fail, 15000)
    }
    if (lease) {
      const session = lease
      heartbeat = setInterval(async () => {
        try { await request({ url: `/custom/device/${session.deviceId}/preview/${session.id}`, method: 'put', silentError: props.compactStatus }) }
        catch { if (current === generation) { error.value = '预览会话已结束，请重新播放'; loading.value = false; disconnect() } }
      }, 30000)
    }
  } catch (cause) {
    if (current !== generation) return
    error.value = cause?.response?.data?.msg || cause?.message || '创建预览失败'
    loading.value = false; disconnect()
  }
}

watch(() => [props.source?.protocol, props.source?.rowId, props.source?.playType,
  props.source?.availability?.sourceRevision].join(':'), connect, { immediate: true, flush: 'post' })
onBeforeUnmount(() => { generation += 1; disconnect() })
usePreviewReconnect({ enabled: () => props.compactStatus && !directCamera.value, failed: () => !!error.value,
  busy: () => loading.value, reconnect: connect,
  media: () => directUrl.value ? directContainer.value?.querySelector('video') : video.value })
</script>

<style scoped>
.square-protocol-player { width: 100%; min-height: 240px; background: #000; }
video { display: block; width: 100%; max-height: 65vh; }
.direct-player { width: 100%; min-height: 240px; }
.preview-error { color: white; padding: 40px 16px; text-align: center; }
.preview-error-actions { display: inline-flex; align-items: center; gap: 8px; flex-wrap: wrap; justify-content: center; margin-top: 8px; }
.square-protocol-player.is-compact-status { position: relative; height: 100%; min-height: 0; }
.is-compact-status .preview-error { position: absolute; inset: 0; display: flex; flex-direction: column; align-items: center; justify-content: center; padding: 16px; }
</style>
