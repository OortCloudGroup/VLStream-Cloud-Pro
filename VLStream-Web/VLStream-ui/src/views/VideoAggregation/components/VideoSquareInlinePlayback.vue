<template>
  <div class="inline-playback" @click.stop @dblclick.stop @pointerdown.stop>
    <div class="inline-playback-head">
      <span class="vls-status-pill is-playback">
        PLAYBACK {{ $tp('回放中') }} · {{ activeTimeLabel }}
      </span>
      <div class="inline-playback-actions">
        <el-button size="small" :type="selectedDate === todayStr ? 'primary' : 'default'" @click="pickOffset(0)">{{ $tp('今天') }}</el-button>
        <el-button size="small" :type="selectedDate === yesterdayStr ? 'primary' : 'default'" @click="pickOffset(-1)">{{ $tp('昨天') }}</el-button>
        <el-date-picker v-model="selectedDate" type="date" value-format="YYYY-MM-DD" size="small" :clearable="false"
          style="width: 122px" @change="loadSegments" />
        <el-select v-model="playbackRate" size="small" style="width: 72px" @change="applyRate">
          <el-option v-for="r in [0.5, 1, 2, 4]" :key="r" :label="`${r}×`" :value="r" />
        </el-select>
        <el-button v-if="activeSegment" size="small" :loading="downloading" @click="downloadActive">{{ $tp('下载') }}</el-button>
        <el-button size="small" type="success" @click="$emit('return-live')">{{ $tp('返回直播') }}</el-button>
      </div>
    </div>

    <div v-loading="loading" class="inline-playback-stage">
      <video v-if="videoUrl" ref="videoEl" :src="videoUrl" controls autoplay playsinline class="inline-video"
        @loadedmetadata="applyRate" @timeupdate="onTimeUpdate" @ended="playNext" />
      <div v-else class="inline-empty">
        <p>{{ error || (segments.length ? $tp('请选择时间轴上的录像片段') : $tp('当日暂无平台录像')) }}</p>
        <el-button size="small" type="primary" @click="$emit('return-live')">{{ $tp('返回直播') }}</el-button>
      </div>
    </div>

    <div class="inline-timeline" :title="$tp('点击绿色录像片段跳转播放')">
      <div class="timeline-track">
        <button v-for="seg in timelineBlocks" :key="seg.id" type="button" class="timeline-block"
          :class="{ active: activeSegment?.id === seg.id }"
          :style="{ left: seg.left + '%', width: seg.width + '%' }"
          :title="seg.label" @click="playSegment(seg.raw)" />
      </div>
      <div class="timeline-ticks">
        <span>00:00</span><span>06:00</span><span>12:00</span><span>18:00</span><span>24:00</span>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { platformRecording, recordingError } from '@/api/platformRecording'

const props = defineProps({
  protocol: { type: String, required: true },
  rowId: { type: [String, Number], required: true }
})
const emit = defineEmits(['return-live', 'time-change'])

function formatDate(offsetDays = 0) {
  const d = new Date(Date.now() + offsetDays * 86400000)
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit' }).format(d)
}

const todayStr = formatDate(0)
const yesterdayStr = formatDate(-1)
const selectedDate = ref(todayStr)
const playbackRate = ref(1)
const loading = ref(false)
const downloading = ref(false)
const error = ref('')
const sourceId = ref('')
const segments = ref([])
const activeSegment = ref(null)
const videoUrl = ref('')
const videoEl = ref(null)
const currentSecLabel = ref('')
let abortCtrl = null

function segmentStartMs(seg) {
  const raw = seg?.start_ms ?? seg?.startMs
  if (raw != null && Number.isFinite(Number(raw))) return Number(raw)
  return null
}

function segmentEndMs(seg) {
  const raw = seg?.end_ms ?? seg?.endMs
  if (raw != null && Number.isFinite(Number(raw))) return Number(raw)
  return null
}

function formatClockBj(ms) {
  const d = new Date(ms)
  const parts = new Intl.DateTimeFormat('en-GB', {
    timeZone: 'Asia/Shanghai', hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false
  }).formatToParts(d)
  const get = t => parts.find(p => p.type === t)?.value || '00'
  return `${get('hour')}:${get('minute')}:${get('second')}`
}

function segmentClock(seg) {
  const sMs = segmentStartMs(seg)
  if (sMs !== null) return formatClockBj(sMs)
  return String(seg?.start_time || seg?.startTime || '').slice(11, 19)
}

const activeTimeLabel = computed(() => currentSecLabel.value || segmentClock(activeSegment.value) || selectedDate.value)

function toMinutes(seg) {
  const sMs = segmentStartMs(seg)
  if (sMs !== null) {
    const [hh, mm, ss] = formatClockBj(sMs).split(':').map(Number)
    return (hh || 0) * 60 + (mm || 0) + (ss || 0) / 60
  }
  const str = seg?.start_time || seg?.startTime
  if (!str) return 0
  const m = String(str).match(/(\d{2}):(\d{2})(?::(\d{2}))?/)
  if (!m) return 0
  return Number(m[1]) * 60 + Number(m[2]) + Number(m[3] || 0) / 60
}

function durationMinutes(seg) {
  const sMs = segmentStartMs(seg)
  const eMs = segmentEndMs(seg)
  if (sMs !== null && eMs !== null && eMs > sMs) return Math.max(1 / 60, (eMs - sMs) / 60000)
  return Math.max(1, Number(seg?.duration_sec || seg?.durationSec || 60) / 60)
}

const timelineBlocks = computed(() => segments.value.map(seg => {
  const start = toMinutes(seg)
  const dur = durationMinutes(seg)
  const left = Math.max(0, Math.min(99.5, (start / 1440) * 100))
  const width = Math.max(0.6, Math.min(100 - left, (dur / 1440) * 100))
  return {
    id: seg.id,
    left,
    width,
    label: `${segmentClock(seg)} (${Math.max(1, Math.round(dur))}m)`,
    raw: seg
  }
}))

function clearBlob() {
  if (videoUrl.value) {
    URL.revokeObjectURL(videoUrl.value)
    videoUrl.value = ''
  }
}

async function ensureSource() {
  const sources = await platformRecording.sources(props.protocol, props.rowId)
  if (!sources.length) {
    sourceId.value = ''
    return ''
  }
  sourceId.value = String(sources[0].id)
  return sourceId.value
}

async function loadSegments() {
  abortCtrl?.abort()
  abortCtrl = new AbortController()
  loading.value = true
  error.value = ''
  clearBlob()
  activeSegment.value = null
  segments.value = []
  try {
    const sid = sourceId.value || await ensureSource()
    if (!sid) {
      error.value = '该设备尚未开启平台录像'
      return
    }
    const rows = await platformRecording.segments(sid, selectedDate.value, abortCtrl.signal)
    segments.value = Array.isArray(rows) ? rows : []
    if (segments.value.length) {
      await playSegment(segments.value[0])
    }
  } catch (err) {
    if (err?.name !== 'CanceledError' && err?.code !== 'ERR_CANCELED') {
      error.value = recordingError(err)
    }
  } finally {
    loading.value = false
  }
}

async function playSegment(seg) {
  if (!seg?.id) return
  loading.value = true
  error.value = ''
  clearBlob()
  try {
    const blob = await platformRecording.file(seg.id, abortCtrl?.signal)
    activeSegment.value = seg
    videoUrl.value = URL.createObjectURL(blob)
    currentSecLabel.value = segmentClock(seg)
    emit('time-change', activeTimeLabel.value)
  } catch (err) {
    if (err?.name !== 'CanceledError' && err?.code !== 'ERR_CANCELED') {
      error.value = recordingError(err)
    }
  } finally {
    loading.value = false
  }
}

function playNext() {
  const idx = segments.value.findIndex(s => s.id === activeSegment.value?.id)
  if (idx >= 0 && idx + 1 < segments.value.length) {
    playSegment(segments.value[idx + 1])
  }
}

function applyRate() {
  if (videoEl.value) {
    videoEl.value.playbackRate = playbackRate.value
  }
}

function onTimeUpdate() {
  const sMs = segmentStartMs(activeSegment.value)
  if (sMs !== null && videoEl.value) {
    currentSecLabel.value = formatClockBj(sMs + Math.floor(videoEl.value.currentTime || 0) * 1000)
    emit('time-change', currentSecLabel.value)
    return
  }
  const base = segmentClock(activeSegment.value)
  if (base && videoEl.value) {
    const t = Math.floor(videoEl.value.currentTime || 0)
    currentSecLabel.value = `${base} +${t}s`
    emit('time-change', currentSecLabel.value)
  }
}

function pickOffset(days) {
  selectedDate.value = formatDate(days)
  loadSegments()
}

async function downloadActive() {
  if (!activeSegment.value?.id) return
  downloading.value = true
  try {
    const blob = await platformRecording.file(activeSegment.value.id)
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `recording-${props.protocol}-${props.rowId}-${selectedDate.value}-${activeSegment.value.id}.mp4`
    document.body.appendChild(a)
    a.click()
    a.remove()
    URL.revokeObjectURL(url)
    ElMessage.success('录像切片已开始下载')
  } catch (err) {
    ElMessage.error(recordingError(err))
  } finally {
    downloading.value = false
  }
}

watch(() => [props.protocol, props.rowId], () => {
  sourceId.value = ''
  loadSegments()
}, { immediate: true })

onBeforeUnmount(() => {
  abortCtrl?.abort()
  clearBlob()
})
</script>

<style scoped>
.inline-playback { display: flex; flex-direction: column; height: 100%; width: 100%; background: #0b1120; color: #f8fafc; overflow: hidden; }
.inline-playback-head { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 6px; padding: 6px 10px; background: rgba(15, 23, 42, 0.94); border-bottom: 1px solid rgba(148, 163, 184, 0.18); z-index: 6; }
.inline-playback-actions { display: inline-flex; align-items: center; gap: 4px; flex-wrap: wrap; }
.inline-playback-stage { flex: 1; min-height: 0; position: relative; display: flex; align-items: center; justify-content: center; background: #020617; }
.inline-video { width: 100%; height: 100%; object-fit: contain; background: #000; }
.inline-empty { text-align: center; color: #cbd5e1; padding: 16px; display: flex; flex-direction: column; align-items: center; gap: 10px; }
.inline-timeline { padding: 6px 10px 8px; background: rgba(15, 23, 42, 0.96); border-top: 1px solid rgba(148, 163, 184, 0.18); }
.timeline-track { position: relative; height: 12px; border-radius: 9999px; background: rgba(148, 163, 184, 0.22); overflow: hidden; }
.timeline-block { position: absolute; top: 0; bottom: 0; padding: 0; border: 0; background: #10b981; cursor: pointer; opacity: 0.85; transition: opacity 0.15s; }
.timeline-block:hover, .timeline-block.active { opacity: 1; background: #38bdf8; }
.timeline-ticks { display: flex; justify-content: space-between; font-size: 10px; color: #94a3b8; margin-top: 3px; font-variant-numeric: tabular-nums; }
</style>
