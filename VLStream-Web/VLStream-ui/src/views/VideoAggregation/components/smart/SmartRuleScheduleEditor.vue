<template>
  <div class="srs-root">
    <div class="srs-top">
      <div class="pro-pill-group">
        <button
          v-for="freq in FREQUENCIES"
          :key="freq"
          type="button"
          class="pro-pill-item"
          :class="{ 'is-active': schedule.frequency === freq }"
          :disabled="disabled"
          @click="switchFrequency(freq)"
        >
          {{ freq }}
        </button>
      </div>

      <div class="srs-presets">
        <el-button size="small" :disabled="disabled" @click="applyFullDay">全天 00:00–24:00</el-button>
        <el-button size="small" :disabled="disabled" @click="applyWorkHours">日间 08:00–18:00</el-button>
        <el-button size="small" :disabled="disabled" @click="clearPeriods">清空计划</el-button>
      </div>
    </div>

    <div class="srs-meta-row">
      <label class="srs-field">
        <span>基准日期</span>
        <el-date-picker
          :model-value="schedule.anchor_date"
          type="date"
          value-format="YYYY-MM-DD"
          size="small"
          :clearable="false"
          :disabled="disabled"
          style="width: 150px"
          @update:model-value="val => patch({ anchor_date: val || '2026-12-23' })"
        />
      </label>

      <label v-if="schedule.frequency === '隔天'" class="srs-field">
        <span>间隔天数</span>
        <el-input-number
          :model-value="intervalValue"
          :min="1"
          :max="365"
          :precision="0"
          size="small"
          :disabled="disabled"
          @update:model-value="updateInterval"
        />
      </label>

      <span class="srs-hint">每行最多 8 段，支持结束时间为 24:00，同日时段不可重叠；按设备本地时间布防。</span>
    </div>

    <!-- Daily / Every-N-Days Mode -->
    <div v-if="schedule.frequency === '每天' || schedule.frequency === '隔天'" class="srs-card">
      <div class="srs-timeline">
        <div class="srs-scale">
          <span v-for="h in [0, 4, 8, 12, 16, 20, 24]" :key="h">{{ String(h).padStart(2, '0') }}:00</span>
        </div>
        <div class="srs-track">
          <div
            v-for="(seg, idx) in flatSegments"
            :key="idx"
            class="srs-bar"
            :style="barStyle(seg)"
            :title="`${seg.start} – ${seg.end}`"
          />
        </div>
      </div>

      <div class="srs-seg-list">
        <div v-for="(seg, idx) in flatSegments" :key="idx" class="srs-seg-row">
          <span class="srs-seg-idx">时段 {{ idx + 1 }}</span>
          <el-input
            :model-value="seg.start"
            size="small"
            placeholder="00:00"
            :disabled="disabled"
            style="width: 96px"
            @update:model-value="val => updateFlatSeg(idx, 'start', val)"
          />
          <span class="srs-tilde">至</span>
          <el-input
            :model-value="seg.end"
            size="small"
            placeholder="24:00"
            :disabled="disabled"
            style="width: 96px"
            @update:model-value="val => updateFlatSeg(idx, 'end', val)"
          />
          <el-button link type="danger" size="small" :disabled="disabled" @click="removeFlatSeg(idx)">删除</el-button>
        </div>
        <div class="srs-add-row">
          <el-button size="small" plain type="primary" :disabled="disabled || flatSegments.length >= 8" @click="addFlatSeg">
            + 添加时段 ({{ flatSegments.length }}/8)
          </el-button>
        </div>
      </div>
    </div>

    <!-- Weekly / Monthly Mode -->
    <div v-else class="srs-rows-wrap">
      <div class="srs-row-toolbar">
        <el-button
          v-if="schedule.frequency === '每周'"
          size="small"
          plain
          type="primary"
          :disabled="disabled || rowEntries.length >= 7"
          @click="addRowEntry"
        >
          + 添加星期行
        </el-button>
        <el-button
          v-else
          size="small"
          plain
          type="primary"
          :disabled="disabled || rowEntries.length >= 31"
          @click="addRowEntry"
        >
          + 添加日期行
        </el-button>
      </div>

      <el-empty v-if="!rowEntries.length" :image-size="56" description="暂无布防行（空计划表示不布防）" />

      <div v-for="(entry, rIdx) in rowEntries" :key="rIdx" class="srs-card">
        <div class="srs-row-head">
          <el-select
            :model-value="entry.selector"
            size="small"
            :disabled="disabled"
            style="width: 118px"
            @update:model-value="val => updateRowSelector(rIdx, val)"
          >
            <el-option
              v-for="opt in selectorOptions"
              :key="opt.value"
              :label="opt.label"
              :value="opt.value"
              :disabled="opt.value !== entry.selector && rowEntries.some(e => e.selector === opt.value)"
            />
          </el-select>
          <div class="srs-track is-inline">
            <div v-for="(seg, sIdx) in entry.segments" :key="sIdx" class="srs-bar" :style="barStyle(seg)" />
          </div>
          <el-button link type="danger" size="small" :disabled="disabled" @click="removeRowEntry(rIdx)">移除该日</el-button>
        </div>

        <div class="srs-seg-list is-compact">
          <div v-for="(seg, sIdx) in entry.segments" :key="sIdx" class="srs-seg-row">
            <el-input
              :model-value="seg.start"
              size="small"
              placeholder="00:00"
              :disabled="disabled"
              style="width: 90px"
              @update:model-value="val => updateRowSeg(rIdx, sIdx, 'start', val)"
            />
            <span class="srs-tilde">至</span>
            <el-input
              :model-value="seg.end"
              size="small"
              placeholder="24:00"
              :disabled="disabled"
              style="width: 90px"
              @update:model-value="val => updateRowSeg(rIdx, sIdx, 'end', val)"
            />
            <el-button link type="danger" size="small" :disabled="disabled" @click="removeRowSeg(rIdx, sIdx)">删</el-button>
          </div>
          <el-button link type="primary" size="small" :disabled="disabled || entry.segments.length >= 8" @click="addRowSeg(rIdx)">
            + 时段
          </el-button>
        </div>
      </div>
    </div>

    <p v-if="validationError" class="srs-error" role="alert">{{ validationError }}</p>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { validateSmartSchedule } from '@/utils/smartRuleProtocol.mjs'

const FREQUENCIES = ['每天', '隔天', '每周', '每月']
const WEEKDAYS = ['周一', '周二', '周三', '周四', '周五', '周六', '周日']

const props = defineProps({
  modelValue: {
    type: Object,
    required: true
  },
  disabled: {
    type: Boolean,
    default: false
  }
})

const emit = defineEmits(['update:modelValue'])

const schedule = computed(() => props.modelValue || { frequency: '每天', anchor_date: '2026-12-23', time_periods: [] })

const intervalValue = computed(() => {
  const head = schedule.value.time_periods?.[0]
  return head && typeof head === 'object' && 'interval' in head ? Number(head.interval) || 1 : 1
})

const flatSegments = computed(() => {
  const periods = Array.isArray(schedule.value.time_periods) ? schedule.value.time_periods : []
  if (schedule.value.frequency === '隔天') {
    return periods.slice(1).filter(p => p && typeof p === 'object' && 'start' in p)
  }
  return periods.filter(p => p && typeof p === 'object' && 'start' in p)
})

const rowEntries = computed(() => {
  const key = schedule.value.frequency === '每周' ? 'weekday' : 'day'
  const periods = Array.isArray(schedule.value.time_periods) ? schedule.value.time_periods : []
  return periods.filter(Array.isArray).map(row => ({
    selector: Number(row[0]?.[key] || 1),
    segments: row.slice(1).filter(s => s && typeof s === 'object' && 'start' in s)
  }))
})

const selectorOptions = computed(() => {
  if (schedule.value.frequency === '每周') {
    return WEEKDAYS.map((label, idx) => ({ value: idx + 1, label }))
  }
  return Array.from({ length: 31 }, (_, idx) => ({ value: idx + 1, label: `每月 ${idx + 1} 日` }))
})

const validationError = computed(() => {
  try {
    validateSmartSchedule(schedule.value)
    return ''
  } catch (err) {
    return err.message
  }
})

function patch(partial) {
  emit('update:modelValue', { ...schedule.value, ...partial })
}

function switchFrequency(freq) {
  if (freq === schedule.value.frequency) return
  if (freq === '每天') {
    patch({ frequency: freq, time_periods: [{ start: '00:00', end: '24:00' }] })
  } else if (freq === '隔天') {
    patch({ frequency: freq, time_periods: [{ interval: 2 }, { start: '00:00', end: '24:00' }] })
  } else if (freq === '每周') {
    patch({
      frequency: freq,
      time_periods: [1, 2, 3, 4, 5].map(w => [{ weekday: w }, { start: '00:00', end: '24:00' }])
    })
  } else {
    patch({ frequency: freq, time_periods: [[{ day: 1 }, { start: '00:00', end: '24:00' }]] })
  }
}

function applyPreset(segments) {
  const f = schedule.value.frequency
  if (f === '每天') {
    patch({ time_periods: segments.map(s => ({ ...s })) })
  } else if (f === '隔天') {
    patch({ time_periods: [{ interval: intervalValue.value }, ...segments.map(s => ({ ...s }))] })
  } else if (f === '每周') {
    const key = 'weekday'
    const targets = rowEntries.value.length ? rowEntries.value.map(r => r.selector) : [1, 2, 3, 4, 5, 6, 7]
    patch({ time_periods: targets.map(t => [{ [key]: t }, ...segments.map(s => ({ ...s }))]) })
  } else {
    const targets = rowEntries.value.length ? rowEntries.value.map(r => r.selector) : [1]
    patch({ time_periods: targets.map(t => [{ day: t }, ...segments.map(s => ({ ...s }))]) })
  }
}

const applyFullDay = () => applyPreset([{ start: '00:00', end: '24:00' }])
const applyWorkHours = () => applyPreset([{ start: '08:00', end: '18:00' }])
const clearPeriods = () => {
  if (schedule.value.frequency === '隔天') patch({ time_periods: [{ interval: intervalValue.value }] })
  else patch({ time_periods: [] })
}

function updateInterval(val) {
  const interval = Math.max(1, Math.min(365, Math.round(Number(val) || 1)))
  patch({ time_periods: [{ interval }, ...flatSegments.value.map(s => ({ ...s }))] })
}

function writeFlat(segs) {
  if (schedule.value.frequency === '隔天') {
    patch({ time_periods: [{ interval: intervalValue.value }, ...segs] })
  } else {
    patch({ time_periods: segs })
  }
}

function addFlatSeg() {
  const next = [...flatSegments.value.map(s => ({ ...s }))]
  next.push({ start: '08:00', end: '18:00' })
  writeFlat(next)
}

function updateFlatSeg(idx, key, val) {
  const next = flatSegments.value.map(s => ({ ...s }))
  next[idx] = { ...next[idx], [key]: String(val || '').trim() }
  writeFlat(next)
}

function removeFlatSeg(idx) {
  writeFlat(flatSegments.value.filter((_, i) => i !== idx).map(s => ({ ...s })))
}

function writeRows(rows) {
  const key = schedule.value.frequency === '每周' ? 'weekday' : 'day'
  patch({
    time_periods: rows.map(r => [{ [key]: r.selector }, ...r.segments.map(s => ({ ...s }))])
  })
}

function addRowEntry() {
  const max = schedule.value.frequency === '每周' ? 7 : 31
  const used = new Set(rowEntries.value.map(r => r.selector))
  let nextVal = 1
  while (nextVal <= max && used.has(nextVal)) nextVal++
  if (nextVal > max) return
  writeRows([...rowEntries.value, { selector: nextVal, segments: [{ start: '00:00', end: '24:00' }] }])
}

function removeRowEntry(rIdx) {
  writeRows(rowEntries.value.filter((_, i) => i !== rIdx))
}

function updateRowSelector(rIdx, val) {
  const rows = rowEntries.value.map(r => ({ ...r, segments: r.segments.map(s => ({ ...s })) }))
  rows[rIdx].selector = Number(val)
  writeRows(rows)
}

function addRowSeg(rIdx) {
  const rows = rowEntries.value.map(r => ({ ...r, segments: r.segments.map(s => ({ ...s })) }))
  rows[rIdx].segments.push({ start: '08:00', end: '18:00' })
  writeRows(rows)
}

function updateRowSeg(rIdx, sIdx, key, val) {
  const rows = rowEntries.value.map(r => ({ ...r, segments: r.segments.map(s => ({ ...s })) }))
  rows[rIdx].segments[sIdx][key] = String(val || '').trim()
  writeRows(rows)
}

function removeRowSeg(rIdx, sIdx) {
  const rows = rowEntries.value.map(r => ({ ...r, segments: r.segments.map(s => ({ ...s })) }))
  rows[rIdx].segments.splice(sIdx, 1)
  writeRows(rows)
}

function toMinutes(raw, isEnd) {
  let s = String(raw || '')
  if (/^\d{2}:\d{2}:00$/.test(s)) s = s.slice(0, 5)
  if (isEnd && s === '24:00') return 1440
  if (!/^(?:[01]\d|2[0-3]):[0-5]\d$/.test(s)) return null
  return Number(s.slice(0, 2)) * 60 + Number(s.slice(3, 5))
}

function barStyle(seg) {
  const a = toMinutes(seg.start, false)
  const b = toMinutes(seg.end, true)
  if (a === null || b === null || b <= a) return { display: 'none' }
  return {
    left: `${(a / 1440) * 100}%`,
    width: `${((b - a) / 1440) * 100}%`
  }
}
</script>

<style scoped>
.srs-root {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.srs-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px;
}

.pro-pill-group .pro-pill-item.is-active {
  background: #2468f2;
  color: #ffffff;
}

.pro-pill-group .pro-pill-item.is-active:hover:not(:disabled) {
  background: #1a53e6;
  color: #ffffff;
}

.srs-presets {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}

.srs-meta-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 14px;
}

.srs-field {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: #475569;
}

.srs-hint {
  font-size: 12px;
  color: #64748b;
}

.srs-card {
  border: 1px solid #e5ebf5;
  border-radius: 10px;
  padding: 12px 14px;
  background: #f8fafc;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.srs-timeline {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.srs-scale {
  display: flex;
  justify-content: space-between;
  font-size: 11px;
  color: #64748b;
  font-variant-numeric: tabular-nums;
}

.srs-track {
  position: relative;
  height: 16px;
  border-radius: 999px;
  background: #e2e8f0;
  overflow: hidden;
}

.srs-track.is-inline {
  flex: 1;
  min-width: 120px;
  height: 12px;
}

.srs-bar {
  position: absolute;
  top: 0;
  bottom: 0;
  background: linear-gradient(90deg, #2468f2, #3b82f6);
  border-radius: 999px;
}

.srs-seg-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.srs-seg-list.is-compact {
  flex-direction: row;
  flex-wrap: wrap;
  align-items: center;
}

.srs-seg-row {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.srs-seg-idx {
  font-size: 12.5px;
  color: #64748b;
  min-width: 48px;
}

.srs-tilde {
  font-size: 12.5px;
  color: #64748b;
}

.srs-rows-wrap {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.srs-row-head {
  display: flex;
  align-items: center;
  gap: 12px;
}

.srs-error {
  margin: 0;
  font-size: 12.5px;
  color: #dc2626;
}
</style>
