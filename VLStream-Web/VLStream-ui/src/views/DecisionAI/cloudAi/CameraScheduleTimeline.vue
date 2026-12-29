<template>
  <div class="timeline-card">
    <div class="timeline-header">
      <div class="timeline-cam-meta">
        <strong>{{ camera.deviceName || camera.cameraKey }}</strong>
        <el-tag size="small" effect="plain">{{ camera.deviceProtocol }}</el-tag>
        <el-tag size="small" :type="syncTagType">{{ syncStatusText }}</el-tag>
        <span class="timeline-meta-text">通道 {{ camera.channelId || '1' }} · {{ camera.syncChannel }}</span>
      </div>
      <div class="timeline-actions">
        <el-button size="small" plain @click="$emit('preset', camera, 'workday')">工作日白班</el-button>
        <el-button size="small" plain @click="$emit('preset', camera, 'night')">夜间值守</el-button>
        <el-button size="small" type="primary" plain @click="$emit('add-rule', camera, '08:00', '18:00')">+ 新增时段</el-button>
        <el-button size="small" type="success" :loading="applying" @click="$emit('apply-now', camera.cameraKey)">立即生效</el-button>
      </div>
    </div>

    <div v-if="camera.conflicts?.length" class="timeline-conflict-bar">
      ⚠ 检测到 {{ camera.conflicts.length }} 处时段重叠：{{ camera.conflicts[0].message }}
    </div>

    <div class="timeline-track-wrap" @click="handleTrackClick">
      <div class="timeline-grid-lines">
        <span v-for="h in 24" :key="h" class="grid-tick">{{ String(h - 1).padStart(2, '0') }}</span>
      </div>
      <div class="timeline-bars">
        <button
          v-for="seg in renderedSegments"
          :key="seg.uid"
          type="button"
          class="timeline-rule-bar"
          :class="{ disabled: !seg.rule.enabled, conflict: seg.hasConflict }"
          :style="{ left: seg.left + '%', width: seg.width + '%', backgroundColor: seg.rule.color || '#3b82f6' }"
          :title="`${seg.rule.ruleName} · ${seg.rule.algorithmName} (${seg.rule.startTime}-${seg.rule.endTime})`"
          @click.stop="$emit('edit-rule', seg.rule)"
        >
          <span class="bar-label">{{ seg.rule.algorithmName }}</span>
        </button>
        <div class="timeline-now-line" :style="{ left: nowPercent + '%' }" :title="`当前北京时间 ${nowLabel}`">
          <span class="now-tag">{{ nowLabel }}</span>
        </div>
      </div>
    </div>

    <div class="timeline-footer">
      <span>当前生效：
        <template v-if="camera.activeAlgorithms?.length">
          <el-tag v-for="a in camera.activeAlgorithms" :key="a.ruleId" size="small" style="margin-right: 4px" :color="a.color" effect="dark">
            {{ a.algorithmName }}
          </el-tag>
        </template>
        <span v-else class="timeline-meta-text">当前时段空闲</span>
      </span>
      <span class="timeline-meta-text">
        下次切换：{{ nextSwitchText }}
        <template v-if="camera.syncMessage"> · {{ camera.syncMessage }}</template>
      </span>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'

const props = defineProps({
  camera: { type: Object, required: true },
  applying: { type: Boolean, default: false }
})
const emit = defineEmits(['add-rule', 'edit-rule', 'apply-now', 'preset'])

const parseMin = (hhmm) => {
  const m = String(hhmm || '00:00').match(/(\d{1,2}):(\d{2})/)
  return m ? Math.min(1440, Number(m[1]) * 60 + Number(m[2])) : 0
}

const conflictRuleIds = computed(() => {
  const set = new Set()
  for (const c of (props.camera.conflicts || [])) {
    if (c.ruleAId) set.add(String(c.ruleAId))
    if (c.ruleBId) set.add(String(c.ruleBId))
  }
  return set
})

const renderedSegments = computed(() => {
  const out = []
  for (const rule of (props.camera.rules || [])) {
    const s = parseMin(rule.startTime)
    const e = parseMin(rule.endTime)
    const hasConflict = conflictRuleIds.value.has(String(rule.id))
    if (s <= e) {
      out.push({ uid: `${rule.id}-a`, rule, hasConflict, left: (s / 1440) * 100, width: Math.max(1.5, ((e - s) / 1440) * 100) })
    } else {
      out.push({ uid: `${rule.id}-a`, rule, hasConflict, left: (s / 1440) * 100, width: Math.max(1.5, ((1440 - s) / 1440) * 100) })
      out.push({ uid: `${rule.id}-b`, rule, hasConflict, left: 0, width: Math.max(1.5, (e / 1440) * 100) })
    }
  }
  return out
})

const bjNow = () => {
  const d = new Date(new Date().toLocaleString('en-US', { timeZone: 'Asia/Shanghai' }))
  return d
}
const nowDate = ref(bjNow())
let clockTimer = null
onMounted(() => {
  clockTimer = setInterval(() => { nowDate.value = bjNow() }, 60000)
})
onBeforeUnmount(() => {
  if (clockTimer) clearInterval(clockTimer)
})
const nowPercent = computed(() => ((nowDate.value.getHours() * 60 + nowDate.value.getMinutes()) / 1440) * 100)
const nowLabel = computed(() => `${String(nowDate.value.getHours()).padStart(2, '0')}:${String(nowDate.value.getMinutes()).padStart(2, '0')}`)

const syncTagType = computed(() => ({
  SYNCED: 'success',
  MODEL_MISSING: 'warning',
  FAILED: 'danger',
  IDLE: 'info'
}[props.camera.syncStatus] || 'info'))

const syncStatusText = computed(() => ({
  SYNCED: '已同步',
  MODEL_MISSING: '缺少模型',
  FAILED: '同步失败',
  IDLE: '空闲'
}[props.camera.syncStatus] || '待同步'))

const nextSwitchText = computed(() => {
  const raw = props.camera.nextSwitchAt
  if (!raw) return '无后续切换'
  const parsed = typeof raw === 'number' || /^\d+$/.test(String(raw)) ? new Date(Number(raw)) : new Date(raw)
  if (Number.isNaN(parsed.getTime())) return String(raw).slice(0, 16).replace('T', ' ')
  return new Intl.DateTimeFormat('sv-SE', {
    timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hour12: false
  }).format(parsed)
})

function handleTrackClick(evt) {
  const rect = evt.currentTarget.getBoundingClientRect()
  const ratio = Math.max(0, Math.min(0.95, (evt.clientX - rect.left) / Math.max(1, rect.width)))
  const startHour = Math.floor(ratio * 24)
  const startStr = `${String(startHour).padStart(2, '0')}:00`
  const endStr = startHour >= 22 ? '23:59' : `${String(startHour + 2).padStart(2, '0')}:00`
  emit('add-rule', props.camera, startStr, endStr)
}
</script>

<style scoped>
.timeline-card { border: 1px solid #e2e8f0; border-radius: 12px; padding: 14px 16px; background: #fff; display: flex; flex-direction: column; gap: 10px; }
.timeline-header { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 10px; }
.timeline-cam-meta, .timeline-actions { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.timeline-meta-text { font-size: 12px; color: #64748b; }
.timeline-conflict-bar { font-size: 12px; color: #b45309; background: #fef3c7; border: 1px solid #fcd34d; padding: 5px 10px; border-radius: 8px; }
.timeline-track-wrap { position: relative; cursor: crosshair; background: #f1f5f9; border-radius: 8px; padding: 18px 0 8px; user-select: none; }
.timeline-grid-lines { display: grid; grid-template-columns: repeat(24, 1fr); font-size: 10px; color: #64748b; position: absolute; top: 2px; left: 0; right: 0; pointer-events: none; }
.grid-tick { text-align: center; font-variant-numeric: tabular-nums; }
.timeline-bars { position: relative; height: 34px; margin-top: 2px; }
.timeline-rule-bar { position: absolute; top: 3px; bottom: 3px; border: 0; border-radius: 6px; color: #fff; font-size: 11px; font-weight: 600; cursor: pointer; overflow: hidden; white-space: nowrap; text-overflow: ellipsis; padding: 0 6px; box-shadow: 0 1px 4px rgba(15, 23, 42, 0.2); }
.timeline-rule-bar.disabled { opacity: 0.4; }
.timeline-rule-bar.conflict { outline: 2px solid #ef4444; }
.timeline-now-line { position: absolute; top: -12px; bottom: -4px; width: 2px; background: #ef4444; pointer-events: none; z-index: 4; }
.now-tag { position: absolute; top: -12px; left: 4px; font-size: 10px; font-weight: 700; color: #ef4444; background: #fff; padding: 0 3px; border-radius: 3px; }
.timeline-footer { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 8px; font-size: 12px; }
</style>
