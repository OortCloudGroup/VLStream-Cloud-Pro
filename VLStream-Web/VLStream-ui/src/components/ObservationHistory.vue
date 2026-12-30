<template>
  <el-dialog :model-value="true" append-to-body width="min(960px, 94vw)" top="7vh"
    :title="$tp('历史记录') + ' · ' + device" @closed="$emit('close')">
    <div class="obs-history">
      <el-tabs v-model="kind" @tab-change="reset">
        <el-tab-pane v-if="flow" name="flow" :label="$tp('客流统计')" />
        <template v-if="audio">
          <el-tab-pane name="level" :label="$tp('声级趋势')" />
          <el-tab-pane name="doa" :label="$tp('声源方向')" />
          <el-tab-pane name="sound" :label="$tp('声音分类')" />
        </template>
      </el-tabs>
      <div class="filters">
        <el-date-picker v-model="range" type="datetimerange" value-format="x" :start-placeholder="$tp('开始时间')"
          :end-placeholder="$tp('结束时间')" :clearable="true" @change="reset" />
        <el-select v-if="kind === 'sound'" v-model="category" filterable clearable allow-create
          :placeholder="$tp('全部类别')" style="width:180px" @change="reset">
          <el-option v-for="[key, name] in types" :key="key" :label="name" :value="key" />
        </el-select>
        <el-select v-if="kind === 'flow'" v-model="rule" clearable :placeholder="$tp('全部规则')" style="width:180px" @change="reset">
          <el-option v-for="id in rules" :key="id" :value="id" />
        </el-select>
        <el-button type="primary" :loading="busy" @click="reset">{{ $tp('查询') }}</el-button>
      </div>
      <div v-loading="busy" class="history-body">
        <el-alert v-if="failed" type="error" :closable="false" :title="$tp('历史查询失败，请重试')" />
        <ObservationTrend v-else-if="kind === 'level'" :samples="rows" />
        <el-table v-else :data="rows" :max-height="360" size="small" :empty-text="$tp('暂无记录')">
          <el-table-column :label="$tp(kind === 'flow' ? '采集区间' : '采样时间')" :min-width="kind === 'flow' ? 234 : 158">
            <template #default="{ row }">
              <span v-if="kind === 'flow' && row.window_start">{{ format(Date.parse(row.window_start)) }} – </span>{{ format(row.sampledMs) }}
            </template>
          </el-table-column>
          <template v-if="kind === 'flow'">
            <el-table-column prop="rule_id" :label="$tp('规则编号')" min-width="100" />
            <el-table-column :label="$tp('进入人次')" min-width="80"><template #default="{row}">{{ row.enter_count ?? '—' }}</template></el-table-column>
            <el-table-column :label="$tp('离开人次')" min-width="80"><template #default="{row}">{{ row.leave_count ?? '—' }}</template></el-table-column>
            <el-table-column :label="$tp('状态')" min-width="108">
              <template #default="{row}">{{ $tp(row.observed ? (row.source === 'runtime' ? '快照差值' : '区间上报') : statuses[row.reason || 'no_sample']) }}</template>
            </el-table-column>
          </template>
          <template v-if="kind === 'doa'">
            <el-table-column :label="$tp('相对方向')" min-width="135">
              <template #default="{row}">{{ angleText(row) || $tp('无方向') }}</template>
            </el-table-column>
            <el-table-column :label="$tp('原始方向')" min-width="135">
              <template #default="{row}">{{ row.sector ? row.sector.name + ' · ' + row.sector.start + '°–' + row.sector.end + '°' : row.doa_valid ? row.doa_angle + '°' : '—' }}</template>
            </el-table-column>
            <el-table-column :label="$tp('测向通道')" min-width="115"><template #default="{row}">{{ row.channels?.join(' · ') }}</template></el-table-column>
            <el-table-column prop="observation_id" :label="$tp('观测编号')" min-width="120" show-overflow-tooltip class-name="obs-id" />
          </template>
          <template v-if="kind === 'sound'">
            <el-table-column :label="$tp('业务类别')" min-width="102"><template #default="{row}">{{ title(row) }}</template></el-table-column>
            <el-table-column prop="raw_label" :label="$tp('原始标签')" min-width="92" />
            <el-table-column prop="model_version" :label="$tp('模型版本')" min-width="100" />
            <el-table-column :label="$tp('置信度')" min-width="83"><template #default="{row}">{{ (row.confidence * 100).toFixed(1) }}%</template></el-table-column>
            <el-table-column :label="$tp('关联方向')" min-width="92"><template #default="{row}">{{ angleText(row.direction) || '—' }}</template></el-table-column>
            <el-table-column :label="$tp('告警')" min-width="102">
              <template #default="{row}">
                <span :class="{ alarm: row.alarm }">{{ $tp(row.alarm ? '已告警' : row.cooling ? '冷却中' : row.low_confidence ? '低置信度' : row.sound_type === 'unknown' ? '未映射' : '未启用') }}</span>
              </template>
            </el-table-column>
          </template>
          <el-table-column prop="record_id" :label="$tp('记录编号')" min-width="115" show-overflow-tooltip class-name="obs-id" />
        </el-table>
      </div>
      <footer>
        <span>{{ currentLocale.startsWith('zh') ? '第 ' + (page + 1) + ' 页' : $tp('第') + ' ' + (page + 1) }} · {{ rows.length }} {{ $tp('条记录') }}</span>
        <el-button size="small" :disabled="busy || !page" @click="turn(-1)">{{ $tp('上一页') }}</el-button>
        <el-button size="small" :disabled="busy || !more" @click="turn(1)">{{ $tp('下一页') }}</el-button>
      </footer>
    </div>
  </el-dialog>
</template>

<script setup>
import { ref, computed, onBeforeUnmount } from 'vue'
import { currentLocale, translatePhrase as tp } from '@/i18n'
import { resultHistory } from '@/api/observations'
import { angleText, statuses } from '@/utils/observationView.mjs'
import ObservationTrend from './ObservationTrend.vue'
const props = defineProps({ device: String, flow: Boolean, audio: Boolean, settings: Object, rules: Array })
defineEmits(['close'])
const kind = ref(props.flow ? 'flow' : 'level')
const busy = ref(false)
const range = ref([])
const rows = ref([])
const rule = ref('')
const category = ref('')
const failed = ref(false)
const more = ref(false)
const page = ref(0)
const title = data => currentLocale.value.startsWith('zh') ? data.zh : data.en
const types = computed(() => [...new Map([...props.settings.labels.map(r => [r.type, title(r)]), ['unknown', tp('未知')]])])
const format = ms => new Date(ms).toLocaleString(currentLocale.value, { hour12: false })
let controller
let upper
function reset() {
  page.value = 0
  upper = Number(range.value?.[1]) || Date.now() + 1
  load()
}
function turn(step) { page.value += step; load() }
async function load() {
  controller?.abort()
  const task = controller = new AbortController()
  rows.value = []
  failed.value = more.value = false
  busy.value = true
  const size = kind.value === 'level' ? 300 : 30
  try {
    const { data } = await resultHistory(props.device, {
      kind: kind.value, from: Number(range.value?.[0]) || 0, to: upper,
      rule: kind.value === 'flow' ? rule.value : undefined,
      category: kind.value === 'sound' ? category.value : undefined,
      offset: page.value * size, limit: size + 1
    }, task.signal)
    if (task.signal.aborted) return
    rows.value = data.slice(0, size)
    more.value = data.length > size
  } catch {
    if (!task.signal.aborted) failed.value = true
  } finally {
    if (!task.signal.aborted) busy.value = false
  }
}
reset()
onBeforeUnmount(() => controller?.abort())
</script>

<style scoped>
.obs-history { font-size:13px; font-variant-numeric:tabular-nums; }
.filters, footer { display:flex; align-items:center; gap:10px; flex-wrap:wrap; }
.filters :deep(.el-date-editor) { max-width:410px; flex:1 1 350px; }
.history-body :deep(td.obs-id .cell) { display:block; line-height:38px; max-width:100%; overflow:hidden; text-overflow:ellipsis; white-space:nowrap; }
.history-body { min-height:130px; margin:16px 0; }
footer { justify-content:flex-end; color:#617086; }
footer .el-button { margin:0; }
.alarm { color:#bf4937; font-weight:600; }
</style>
