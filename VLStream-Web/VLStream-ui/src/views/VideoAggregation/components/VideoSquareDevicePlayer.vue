<template>
  <div ref="playerElement" class="square-device-player" :data-preview-device="thumbnail ? null : device.id"
    :data-preview-source="selectedKey" :class="{ 'is-recording': isRecording }">
    <!-- 左上角清晰状态胶囊 -->
    <div v-if="!thumbnail && selected && !inlinePlayback" class="player-status-badges" @click.stop>
      <span class="vls-status-pill" :class="videoSourceOnline(selected) ? 'is-live' : 'is-offline'">
        {{ videoSourceOnline(selected) ? `LIVE ${$tp('直播中')}` : $tp('离线') }} · {{ protocolLabel(selected.protocol) }}
      </span>
    </div>
    <!-- 右上角录制状态与当前 AI 算法标签 -->
    <div v-if="!thumbnail && (isRecording || activeAiLabel)" class="player-right-badges">
      <span v-if="isRecording" class="vls-status-pill is-rec" role="status">REC {{ $tp('录像中') }}</span>
      <span v-if="activeAiLabel" class="vls-status-pill is-ai" :title="activeAiTitle">AI · {{ activeAiLabel }}</span>
    </div>
    <PlatformRecordingActions v-if="recordingControls && selected" class="square-recording" :protocol="selected.protocol" :row-id="selected.rowId" :online="videoSourceOnline(selected)" />
    <el-select v-if="!thumbnail && !inlinePlayback && device.sources?.length > 1" v-model="selectedKey" size="small" class="source-selector"
      :aria-label="$tp('播放通道')" :teleported="false">
      <el-option v-for="source in device.sources" :key="sourceKey(source)" :value="sourceKey(source)"
        :label="sourceLabel(source)" />
    </el-select>
    <VideoSquareInlinePlayback v-if="!thumbnail && inlinePlayback && selected"
      :protocol="selected.protocol" :row-id="selected.rowId" @return-live="emit('return-live')" />
    <VlsDevicePlayer v-else-if="selected?.protocol === 'VLSTREAM'" :key="`vls:${selectedKey}`"
      :device="{ id: selected.rowId, online: videoSourceOnline(selected) }" square compact-status />
    <RtspDevicePlayer v-else-if="['RTSP', 'ONVIF'].includes(selected?.protocol) && (!selected.playType || selected.playType === '1')"
      :key="`rtsp:${selectedKey}`" :device-id="selected.rowId" :protocol="selected.protocol" compact-status />
    <SquareProtocolDevicePlayer v-else-if="['CUSTOM', 'ISUP', 'DAHUA'].includes(selected?.protocol) ||
      (selected?.protocol === 'ONVIF' && ['2', '3'].includes(selected.playType))"
      :key="`protocol:${selectedKey}`" :source="selected" :device-name="device.deviceName"
      :can-playback-fallback="!thumbnail" compact-status @open-playback="emit('open-playback')" />
    <div v-else class="protocol-preview-entry">
      <p role="status">{{ $tp(videoSourceOnline(selected) ? '无信号' : '设备离线') }}</p>
      <el-button v-if="!thumbnail && selected" size="small" type="primary" @click="emit('open-playback')">{{ $tp('查看回放') }}</el-button>
    </div>
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useDeviceRecording } from '@/composables/useDeviceRecording'
import VlsDevicePlayer from '@/components/VlsDevicePlayer.vue'
import PlatformRecordingActions from '@/components/PlatformRecordingActions.vue'
import RtspDevicePlayer from '@/components/RtspDevicePlayer.vue'
import SquareProtocolDevicePlayer from './SquareProtocolDevicePlayer.vue'
import VideoSquareInlinePlayback from './VideoSquareInlinePlayback.vue'
import { translatePhrase } from '@/i18n'
import { customStatusDetail } from '@/utils/customDeviceState'
import { VIDEO_PROTOCOLS, videoSourceKey, defaultVideoSource, canPreviewVideoSource, videoSourceOnline, videoSourceState } from '@/utils/videoSquareCatalog'
const props = defineProps({
  device: { type: Object, required: true },
  recordingControls: { type: Boolean, default: false },
  thumbnail: { type: Boolean, default: false },
  inlinePlayback: { type: Boolean, default: false },
  activeScheduleMap: { type: Object, default: () => ({}) }
})
const playerElement = ref(null)
watch(() => props.thumbnail, thumbnail => {
  const video = playerElement.value?.querySelector('video')
  if (!video) return
  if (thumbnail) video.muted = true
  if (video.paused && !video.ended && video.readyState >= HTMLMediaElement.HAVE_CURRENT_DATA) {
    video.play().catch(() => {})
  }
}, { flush: 'post' })
const isRecording = useDeviceRecording(() => props.device)
const emit = defineEmits(['source-change', 'return-live', 'open-playback'])
const selectedKey = ref('')
const sourceKey = videoSourceKey
const selected = computed(() => props.device.sources?.find(source => sourceKey(source) === selectedKey.value))
const activeScheduleEntry = computed(() => {
  if (!selected.value || !props.activeScheduleMap) return null
  const ch = selected.value.channel || '1'
  const key = `${selected.value.protocol}:${selected.value.rowId}:${ch}`
  return props.activeScheduleMap[key] || props.activeScheduleMap[`${selected.value.protocol}:${selected.value.rowId}:1`] || null
})
const activeAiLabel = computed(() => {
  const algos = activeScheduleEntry.value?.activeAlgorithms
  if (!Array.isArray(algos) || !algos.length) return ''
  const first = algos[0]?.algorithmName || ''
  return algos.length > 1 ? `${first} +${algos.length - 1}` : first
})
const activeAiTitle = computed(() => {
  const algos = activeScheduleEntry.value?.activeAlgorithms || []
  const names = algos.map(a => a.algorithmName).filter(Boolean).join(' / ')
  const next = activeScheduleEntry.value?.nextSwitchAt ? ` · 下次切换 ${activeScheduleEntry.value.nextSwitchAt}` : ''
  return names + next
})
watch(selected, source => emit('source-change', source || null), { immediate: true })
const protocolLabel = value => VIDEO_PROTOCOLS.find(protocol => protocol.value === value)?.label || value
const sourceLabel = source => [protocolLabel(source.protocol), source.deviceName || source.deviceId,
  source.channel ? `${translatePhrase('通道')} ${source.channel}` : null, source.rowId,
  translatePhrase({ ONLINE: '在线', OFFLINE: '离线', UNKNOWN: '未知状态', AUTH_ERROR: '认证异常', STREAM_ERROR: '视频流异常' }
    [source.protocol === 'CUSTOM' ? customStatusDetail(source) : videoSourceState(source)])].filter(Boolean).join(' · ')
watch(() => props.device, () => {
  const sources = props.device.preferredProtocols?.length ? props.device.sources?.filter(source =>
    props.device.preferredProtocols.includes(source.protocol)) : props.device.sources
  const source = sources?.find(item => sourceKey(item) === selectedKey.value) || defaultVideoSource(sources)
  selectedKey.value = source ? sourceKey(source) : ''
}, { immediate: true })
</script>

<style scoped>
.square-device-player { position: relative; height: 100%; width: 100%; display: flex; flex-direction: column; background: #151515; color: #eee; }
.square-device-player.is-recording::after { content: ''; position: absolute; inset: 0; border: 3px solid #24c76b; z-index: 8; pointer-events: none; }
.player-status-badges { position: absolute; top: 8px; left: 8px; z-index: 9; display: inline-flex; align-items: center; gap: 6px; pointer-events: none; }
.player-right-badges { position: absolute; top: 8px; right: 8px; z-index: 9; display: inline-flex; align-items: center; gap: 6px; pointer-events: none; max-width: 55%; flex-wrap: wrap; justify-content: flex-end; }
.square-recording { position: absolute; inset-inline-end: 10px; top: 38px; z-index: 4; opacity: 0; transition: opacity .15s; }
.square-device-player:hover .square-recording, .square-device-player:focus-within .square-recording { opacity: 1; }
.source-selector { width: 100%; z-index: 2; }
.square-device-player :deep(.vls-device-player), .square-device-player :deep(.rtsp-device-player),
.square-device-player :deep(.square-protocol-player) { flex: 1; min-height: 0; }
.protocol-preview-entry { margin: auto; padding: 20px; text-align: center; display: flex; flex-direction: column; align-items: center; gap: 10px; }
</style>
