<template>
  <section v-if="device" class="obs" :aria-busy="loading" :aria-label="$tp('设备观测')" v-loading="loading">
    <div v-if="error" class="obs-error" role="alert">
      {{ error }} <el-button link type="primary" @click="reload">{{ $tp('重试') }}</el-button>
    </div>
    <template v-else-if="current">
      <header>
        <strong class="pro-section-title">{{ $tp(audio ? '声学阵列' : '客流统计') }}</strong>
        <span class="obs-pill" :class="{ muted: !current.online }">
          {{ $tp(current.online ? '在线' : '离线') }}
        </span>
        <span v-if="profile.dataOnly" class="obs-note">{{ $tp('纯统计模式') }}</span>
        <div class="obs-actions">
          <el-button size="small" :icon="Clock" @click="historyOpen = true">{{ $tp('历史记录') }}</el-button>
          <el-button v-if="audio && current.editable" size="small" :icon="Setting" @click="settingsOpen = true">{{ $tp('阵列配置') }}</el-button>
        </div>
      </header>
      <div v-if="flow" class="obs-flows">
        <div v-for="rule in rules" :key="rule" class="obs-flow">
          <div>
            <b>{{ rule }}</b>
            <div class="obs-note">{{ flowRange(current.flows?.[rule]) }}</div>
          </div>
          <div v-for="key in ['enter', 'leave']" :key="key" class="obs-number" :class="key">
            <component :is="key === 'enter' ? ArrowDownLeft : ArrowUpRight" :size="17" />
            {{ $tp(key === 'enter' ? '进入' : '离开') }}
            <b>{{ flowState(rule) === 'ok' ? current.flows[rule][key + '_count'] : '—' }}</b>
            {{ $tp('人次') }}
          </div>
          <span :class="flowState(rule) === 'ok' ? 'obs-good' : 'obs-warn'">
            {{ $tp(flowState(rule) === 'ok' ? (current.snapshotOnly ? '快照差值' : '区间上报') : statuses[flowState(rule)]) }}
          </span>
        </div>
      </div>
      <template v-if="audio">
        <div class="obs-grid">
          <div class="obs-measure">
            <div class="obs-caption">
              <strong>{{ $tp('七路声级') }}</strong>
              <time>{{ format(current.level?.sampledMs) }}</time>
              <span v-if="current.level">{{ current.level.window_ms }} ms</span>
            </div>
            <table>
              <thead>
                <tr><th>{{ $tp('通道') }}</th><th>RMS · dBFS</th><th>LAeq · dB(A)</th><th>{{ $tp('状态') }}</th></tr>
              </thead>
              <tbody>
                <tr v-for="row in rows" :key="row.channel">
                  <td>MIC {{ row.channel }}</td><td>{{ row.dbfs ?? '—' }}</td><td>{{ row.dba ?? '—' }}</td>
                  <td :class="tone(row.status)"><i />{{ $tp(statuses[row.status]) }}</td>
                </tr>
              </tbody>
            </table>
          </div>
          <div class="obs-direction">
            <div class="obs-caption"><strong>{{ $tp('主声源方向') }}</strong><span>{{ $tp('六路联合测向') }}</span></div>
            <svg viewBox="-44 0 288 200" role="img" :aria-label="direction">
              <circle cx="100" cy="100" r="72" fill="#f3f8ff" stroke="#dce8f8" />
              <circle v-for="r in [24,48]" :key="r" cx="100" cy="100" :r="r" fill="none" stroke="#d4e3f6" />
              <path d="M100 27V173 M27 100H173" stroke="#c4d5eb" stroke-dasharray="3 3" />
              <g v-for="n in 36" :key="n" :transform="'rotate(' + n * 10 + ' 100 100)'">
                <path :d="n % 9 ? 'M100 28v4' : 'M100 28v9'" stroke="#9db6d5" />
              </g>
              <text x="100" y="16">{{ $tp('正前方') }}</text><text x="180" y="104" text-anchor="start">{{ $tp('右') }}</text>
              <text x="100" y="195">{{ $tp('正后方') }}</text><text x="20" y="104" text-anchor="end">{{ $tp('左') }}</text>
              <template v-if="doaState === 'ok'">
                <path v-if="current.doa.sector" :d="sectorPath(current.doa.relative_start, current.doa.relative_end)" fill="#8cc3ff" stroke="#266edd" />
                <g v-else :transform="'rotate(' + current.doa.relative_angle + ' 100 100)'">
                  <path d="M100 30L88 58L100 52L112 58Z" fill="#206cdb" />
                  <path d="M100 100V48" stroke="#206cdb" stroke-width="3" stroke-linecap="round" />
                </g>
              </template>
              <circle cx="100" cy="100" r="5" :fill="doaState === 'ok' ? '#206cdb' : '#a7b4c4'" />
            </svg>
            <b :class="doaState === 'ok' ? 'obs-angle' : 'obs-note'">{{ direction }}</b>
            <time>{{ format(current.doa?.sampledMs) }}</time>
          </div>
        </div>
        <div class="obs-sound">
          <AudioLines :size="17" />
          <strong>{{ $tp('最近识别') }}</strong>
          <template v-if="current.sound">
            <b>{{ label(current.sound) }}</b>
            <span>{{ percent(current.sound.confidence) }}</span>
            <span v-if="current.sound.low_confidence" class="obs-warn">{{ $tp('低置信度') }}</span>
            <span v-if="current.sound.alarm" class="obs-warn">{{ $tp('已告警') }}</span>
            <time>{{ format(current.sound.sampledMs) }}</time>
          </template>
          <span v-else class="obs-note">{{ $tp('暂无识别结果') }}</span>
        </div>
      </template>
      <ObservationHistory v-if="historyOpen" :device="device" :audio="audio" :flow="flow" :settings="current.settings"
        :rules="rules" @close="historyOpen = false" />
      <ObservationSettings v-if="settingsOpen" :device="device" :settings="current.settings"
        @close="settingsOpen = false" @saved="reload" />
    </template>
  </section>
</template>

<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { ArrowDownLeft, ArrowUpRight, AudioLines, Clock } from 'lucide-vue-next'
import { Setting } from '@element-plus/icons-vue'
import { translatePhrase as tp, currentLocale } from '@/i18n'
import { authManager } from '@/utils/auth'
import { latestResults } from '@/api/observations'
import { angleText, levels, sampleState, sectorPath, statuses } from '@/utils/observationView.mjs'
import ObservationHistory from './ObservationHistory.vue'
import ObservationSettings from './ObservationSettings.vue'

const emit = defineEmits(['connectivity'])
const props = defineProps({ profile: { type: Object, required: true } })
const device = computed(() => props.profile?.deviceId)
const current = ref(null)
const loading = ref(false)
const error = ref('')
const historyOpen = ref(false)
const settingsOpen = ref(false)
const now = ref(0)
const identity = authManager.getIdentitySnapshot()
let controller
let poll
let offset = 0
const clock = setInterval(() => { now.value = Date.now() + offset }, 250)
const audio = computed(() => props.profile?.tsl?.properties?.some(p => p.identifier === 'doa_valid' || p.identifier === 'mic1_status')
  || props.profile?.tsl?.events?.some(p => p.identifier === 'sound_classification'))
const rules = computed(() => current.value?.flowRules || Object.keys(current.value?.flows || {}))
const flow = computed(() => rules.value.length > 0 || !audio.value)
const state = (sample, timeout = current.value.settings.timeoutSeconds) =>
  sampleState(sample, current.value.online, now.value, timeout)
const flowState = rule => state(current.value.flows?.[rule], current.value.flowTimeoutSeconds)
const doaState = computed(() => state(current.value.doa))
const direction = computed(() => doaState.value === 'ok' ? angleText(current.value.doa) : tp(statuses[doaState.value]))
const rows = computed(() => levels(current.value.level, state(current.value.level)))
const tone = status => status === 'ok' ? 'obs-good' : status === 'fault' ? 'obs-bad' : 'obs-warn'
const format = ms => Number.isFinite(ms) ? new Date(ms).toLocaleString(currentLocale.value, { hour12: false }) : '—'
const percent = n => (n * 100).toFixed(1) + '%'
const label = data => currentLocale.value.startsWith('zh') ? data.zh : data.en
const flowRange = data => data ? (data.window_start ? format(Date.parse(data.window_start)) + ' – ' : '') + format(data.sampledMs) : tp('等待上报')

function stop() {
  clearTimeout(poll)
  controller?.abort()
}
function checkIdentity() {
  if (authManager.isIdentityCurrent(identity)) return true
  stop()
  current.value = null
  loading.value = historyOpen.value = settingsOpen.value = false
  error.value = tp('登录账户或租户已变化，请刷新后重试')
  return false
}
window.addEventListener('vls-identity-changed', checkIdentity)
window.addEventListener('storage', checkIdentity)
async function reload() {
  if (!checkIdentity()) return
  stop()
  const task = controller = new AbortController()
  if (!device.value) return
  loading.value = !current.value
  try {
    const result = await latestResults(device.value, task.signal)
    if (task.signal.aborted || !checkIdentity()) return
    offset = result.data.serverMs - Date.now()
    now.value = result.data.serverMs
    current.value = result.data
    emit('connectivity', result.data.online)
    error.value = ''
    poll = setTimeout(reload, audio.value ? 1200 : 5000)
  } catch {
    if (!task.signal.aborted) {
      current.value = null
      error.value = tp('无法读取观测，请检查设备绑定和权限')
    }
  } finally {
    if (!task.signal.aborted) loading.value = false
  }
}
watch(device, () => {
  current.value = null
  historyOpen.value = settingsOpen.value = false
  reload()
}, { immediate: true })
onBeforeUnmount(() => {
  stop()
  clearInterval(clock)
  window.removeEventListener('vls-identity-changed', checkIdentity)
  window.removeEventListener('storage', checkIdentity)
})
</script>

<style scoped>
.obs { container-type:inline-size; min-width:0; font-size:13px; color:#25364b; font-variant-numeric:tabular-nums; text-align:left; }
.obs[aria-busy="true"] { min-height:112px; }
.obs header, .obs-caption, .obs-sound, .obs-number, .obs-error { display:flex; align-items:center; flex-wrap:wrap; gap:10px; }
.obs header { margin:0 0 12px; }
.obs header strong { margin:0; font-size:15px; }
.obs-actions { margin-left:auto; display:flex; }
.obs-actions .el-button + .el-button { margin-left:8px; }
.obs-note, time, .obs-caption { font-size:12px; color:#60728a; font-weight:400; }
.obs-caption strong { color:#26374e; font-size:13px; margin-right:auto; }
.obs-pill { color:#117b62; background:#e8f8f1; padding:2px 7px; border-radius:4px; font-size:12px; }
.obs-pill.muted { background:#eef2f7; color:#546579; }
.obs-grid, .obs-flows { display:grid; overflow:hidden; border:1px solid #dce4ef; border-radius:8px; }
.obs-grid { grid-template-columns:minmax(0, 1.7fr) minmax(238px,1fr); }
.obs-flow { display:grid; grid-template-columns: minmax(215px,1.55fr) repeat(2, minmax(122px,1fr)) minmax(76px,auto); gap:12px; padding:16px; align-items:center; }
.obs-flow + .obs-flow { border-top:1px solid #e5edf6; }
.obs-flow .obs-note { margin-top:5px; overflow-wrap:anywhere; }
.obs-number { gap:6px; color:#52637a; }
.obs-number b { font-size:24px; }
.enter b, .enter svg, .obs-angle, .obs-sound svg { color:#2165c6; }
.leave b, .leave svg { color:#087a73; }
.obs-measure { padding:14px 16px 11px; min-width:0; overflow:auto; }
.obs-measure table { margin-top:10px; width:100%; border-collapse:collapse; white-space:nowrap; }
.obs-measure :is(th,td) { padding:7px 10px; border-bottom:1px solid #edf1f6; text-align:right; font-size:13px; line-height:18px; }
.obs-measure :is(th,td):first-child, .obs-measure :is(th,td):last-child { text-align:left; }
.obs-measure :is(th,td):last-child { padding-left:7%; }
.obs-measure th { color:#52647a; background:#f5f8fc; font-weight:500; font-size:12px; }
.obs-measure tr:last-child td { border:0; }
.obs-measure td:last-child { font-size:12px; }
.obs-measure i { display:inline-block; width:6px; height:6px; background:currentColor; border-radius:50%; margin:0 6px 2px 0; }
.obs-good { color:#077760; }
.obs-warn { color:#996008; }
.obs-error, .obs-bad { color:#be4039; }
.obs-direction { display:flex; flex-direction:column; align-items:center; padding:14px 16px; border-left:1px solid #e5edf6; }
.obs-direction .obs-caption { width:100%; }
.obs-direction svg { direction:ltr; width:294px; max-width:100%; margin:auto; }
.obs-direction text:not([text-anchor]) { text-anchor:middle; }
.obs-direction text { font-size:11px; fill:#52647a; }
.obs-direction b { font-size:18px; overflow-wrap:anywhere; }
.obs-direction time { margin-top:3px; }
.obs-sound { margin:12px 0 0; padding:10px 14px; background:#f5f8fc; border-radius:6px; }
.obs-sound time { margin-left:auto; }
@container (max-width: 660px) {
  .obs-grid { grid-template-columns:1fr; }
  .obs-direction { border-left:0; border-top:1px solid #e5edf6; }
  .obs-flow { grid-template-columns: 1fr 1fr; }
  .obs-flow > :first-child { grid-column:1 / -1; }
}
</style>
