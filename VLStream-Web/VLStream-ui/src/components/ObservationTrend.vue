<template>
  <div class="obs-trend">
    <div class="obs-trend-actions">
      <el-select v-model="channel" size="small" :aria-label="$tp('通道')" style="width:118px">
        <el-option v-for="n in channelIds" :key="n" :value="n" :label="mainLabel(n)" />
      </el-select>
      <el-radio-group v-model="metric" size="small">
        <el-radio-button value="dbfs">dBFS</el-radio-button>
        <el-radio-button value="dba">dB(A)</el-radio-button>
      </el-radio-group>
      <span>{{ $tp('缺测时曲线断开') }}</span>
    </div>
    <div v-if="all.length" class="obs-plot">
      <svg viewBox="0 0 780 174" role="img" :aria-label="mainLabel(channel) + ' ' + unit">
        <g v-for="n in [0, 1, 2, 3, 4]" :key="n">
          <line x1="54" x2="760" :y1="12 + n * 33" :y2="12 + n * 33" stroke="#e3eaf3" />
          <text x="46" :y="16 + n * 33" text-anchor="end">{{ (max - (max - min) * n / 4).toFixed(1) }}</text>
        </g>
        <polyline v-for="(line, i) in parts" :key="i" fill="none" stroke="#246cda" stroke-width="2"
          :points="line.map(p => x(p.x) + ',' + y(p.y)).join(' ')" />
        <circle v-for="(p, i) in all" :key="i" :cx="x(p.x)" :cy="y(p.y)" :r="all.length > 80 ? 1.8 : 3.2" fill="#246cda">
          <title>{{ format(p.x) }} · {{ p.y }} {{ unit }}</title>
        </circle>
        <text x="54" y="165">{{ format(first) }}</text>
        <text v-if="last !== first" x="760" y="165" text-anchor="end">{{ format(last) }}</text>
      </svg>
    </div>
    <el-empty v-else :image-size="48" :description="$tp('该时段无有效采样')" />
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'
import { translatePhrase as tp, currentLocale } from '@/i18n'
import { channelIds, trend } from '@/utils/observationView.mjs'

const props = defineProps({ samples: { type: Array, required: true } })
const channel = ref(1)
const metric = ref('dbfs')
const unit = computed(() => metric.value === 'dbfs' ? 'dBFS' : 'dB(A)')
const mainLabel = n => tp('通道') + ' ' + n
const format = value => new Date(value).toLocaleString(currentLocale.value, { hour12: false })
const parts = computed(() => trend(props.samples, channel.value, metric.value))
const all = computed(() => parts.value.flat())
const first = computed(() => Math.min(...props.samples.map(p => p.sampledMs)))
const last = computed(() => Math.max(...props.samples.map(p => p.sampledMs)))
const min = computed(() => Math.floor(Math.min(...all.value.map(p => p.y))) - 1)
const max = computed(() => Math.ceil(Math.max(...all.value.map(p => p.y))) + 1)
const x = time => first.value === last.value ? 407 : 54 + 706 * (time - first.value) / (last.value - first.value)
const y = value => 12 + 132 * (max.value - value) / (max.value - min.value)
</script>

<style scoped>
.obs-trend-actions { display:flex; align-items:center; gap:12px; flex-wrap:wrap; color:#64748b; font-size:12px; }
.obs-plot { margin:12px 0; overflow:auto; }
.obs-plot svg { display:block; width:100%; min-width:560px; }
.obs-plot text { fill:#52647b; font-size:12px; font-variant-numeric:tabular-nums; }
</style>
