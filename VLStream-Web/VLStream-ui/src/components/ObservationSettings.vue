<template>
  <el-dialog :model-value="true" width="min(1080px, 94vw)" top="6vh" append-to-body :title="$tp('阵列配置') + ' · ' + device"
    :close-on-click-modal="false" @closed="$emit('close')">
    <div class="obs-settings">
      <div class="obs-param">
        <label>{{ $tp('测向通道顺序') }}
          <el-input v-model="mapping" placeholder="1,2,3,4,5,6" style="width:153px" />
        </label>
        <label>{{ $tp('角度偏移') }} (°)
          <el-input-number v-model="draft.offset" :min="-360" :max="360" controls-position="right" />
        </label>
        <label>{{ $tp('原始角度方向') }}
          <el-select v-model="draft.clockwise" style="width:145px">
            <el-option :label="$tp('顺时针')" :value="true" /><el-option :label="$tp('逆时针')" :value="false" />
          </el-select>
        </label>
        <label>{{ $tp('采样超时') }} (s)
          <el-input-number v-model="draft.timeoutSeconds" :min="1" :max="86400" :precision="0" controls-position="right" />
        </label>
      </div>
      <p>{{ $tp('填写六个不同的通道号，用逗号分隔。以设备正前方为 0°，配置对新观测生效。') }}</p>
      <div class="obs-legend">
        <strong>{{ $tp('标签映射与告警') }}</strong>
        <el-button size="small" :disabled="draft.labels.length >= 100" @click="add">{{ $tp('添加映射') }}</el-button>
      </div>
      <el-table :data="draft.labels" size="small" :max-height="310">
        <el-table-column v-for="[key, label, width] in columns" :key="key" :min-width="width" :label="$tp(label)">
          <template #default="{ row }"><el-input v-model.trim="row[key]" :aria-label="$tp(label)" :maxlength="key === 'type' ? 64 : 128" /></template>
        </el-table-column>
        <el-table-column :label="$tp('置信度阈值')" min-width="107">
          <template #default="{row}"><el-input-number v-model="row.threshold" :min="0" :max="1" :step="0.01" controls-position="right" :aria-label="$tp('置信度阈值')" /></template>
        </el-table-column>
        <el-table-column :label="$tp('冷却') + ' (s)'" min-width="105">
          <template #default="{row}"><el-input-number v-model="row.cooldown" :min="0" :max="86400" :precision="0" controls-position="right" :aria-label="$tp('冷却')" /></template>
        </el-table-column>
        <el-table-column :label="$tp('告警')" min-width="65">
          <template #default="{row}"><el-switch v-model="row.enabled" :aria-label="$tp('告警') + ' ' + row.type" /></template>
        </el-table-column>
        <el-table-column width="64">
          <template #default="{ $index }"><el-button link type="danger" @click="draft.labels.splice($index,1)">{{ $tp('移除') }}</el-button></template>
        </el-table-column>
      </el-table>
      <p>{{ $tp('类别编码使用小写字母、数字和下划线，以字母开头。未映射标签不告警。启用后记录平台告警，不启用外发。') }}</p>
      <el-alert v-if="error" type="error" :title="error" :closable="false" />
    </div>
    <template #footer>
      <el-button :disabled="saving" @click="$emit('close')">{{ $tp('取消') }}</el-button>
      <el-button :loading="saving" type="primary" @click="save">{{ $tp('保存配置') }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { ref } from 'vue'
import { translatePhrase as tp } from '@/i18n'
import { authManager } from '@/utils/auth'
import { saveAudioSettings } from '@/api/observations'
const props = defineProps({ device: String, settings: Object })
const emit = defineEmits(['saved', 'close'])
const identity = authManager.getIdentitySnapshot()
const draft = ref(JSON.parse(JSON.stringify(props.settings)))
const mapping = ref(draft.value.channels.join(','))
const error = ref('')
const saving = ref(false)
const columns = [['model','模型版本',116], ['label','原始标签',103], ['type','类别编码',107], ['zh','中文名称',106], ['en','英文名称',132]]
function add() {
  draft.value.labels.push({ model: '', label: '', type: '', zh: '', en: '', enabled: false, threshold: 0.5, cooldown: 30 })
}
async function save() {
  if (saving.value || !authManager.isIdentityCurrent(identity)) return
  error.value = ''
  const channels = mapping.value.split(/[,，]/).map(Number)
  if (channels.length !== 6 || new Set(channels).size !== 6 || channels.some(c => !Number.isInteger(c) || c < 1 || c > 7)) {
    error.value = tp('请填写六个不同的通道号')
    return
  }
  saving.value = true
  try {
    await saveAudioSettings(props.device, { ...draft.value, channels })
    if (!authManager.isIdentityCurrent(identity)) return
    emit('saved')
    emit('close')
  } catch (err) {
    error.value = err?.message || tp('配置保存失败')
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.obs-settings { font-size:13px; max-height:65vh; overflow:auto; }
.obs-param, .obs-legend { display:flex; gap:20px; align-items:center; flex-wrap:wrap; }
.obs-legend { justify-content:space-between; margin:18px 0 10px; }
.obs-param label { display:flex; flex-direction:column; gap:6px; }
.obs-param .el-input-number { width:128px; }
.obs-settings :deep(td .el-input-number) { width:100%; }
.obs-settings p { color:#60728a; margin:10px 0; }
</style>
