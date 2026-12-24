<template>
  <section class="srf-root">
    <header class="srf-head">
      <div class="srf-title-group">
        <h4>人脸抓拍历史与识别名单</h4>
        <span class="srf-quota">最多 16 条未命名 + 32 条已命名（设备内部持久化）</span>
      </div>
      <el-button
        v-if="saved"
        size="small"
        class="pro-btn-soft"
        :loading="loading"
        :disabled="oversizeBlocked"
        @click="loadFaces"
      >
        刷新抓拍
      </el-button>
    </header>

    <el-alert
      v-if="!saved"
      type="info"
      :closable="false"
      show-icon
      title="请先保存该人脸检测规则至设备后，再查询与标记人脸历史抓拍。"
    />
    <el-alert
      v-else-if="oversizeBlocked"
      type="warning"
      :closable="false"
      show-icon
    >
      <template #title>
        <div class="srf-oversize-row">
          <span>{{ errorMessage }}</span>
          <el-button
            v-if="remoteTunnelReady"
            size="small"
            type="primary"
            link
            @click="emit('open-remote-management')"
          >
            打开原厂管理后台查看
          </el-button>
        </div>
      </template>
    </el-alert>
    <el-alert v-else-if="errorMessage" type="warning" :closable="false" show-icon :title="errorMessage" />

    <div v-if="saved && !oversizeBlocked" v-loading="loading" class="srf-body">
      <el-empty v-if="!loading && !rows.length && !errorMessage" :image-size="52" description="该规则暂无设备端人脸抓拍记录" />

      <div v-else class="srf-list">
        <article v-for="row in rows" :key="row.id" class="srf-card">
          <img
            v-if="row.thumbnail"
            :src="`data:image/jpeg;base64,${row.thumbnail}`"
            class="srf-thumb"
            alt="人脸抓拍缩略图"
          >
          <div v-else class="srf-thumb is-empty">无图</div>

          <div class="srf-info">
            <div class="srf-meta">
              <time>{{ formatCaptureTime(row.time_ms) }}</time>
              <span class="pro-status-pill" :class="statePillClass(row.state)">
                {{ row.enrolled ? '已入库样本' : formatFaceState(row.state) }}
              </span>
              <span v-if="row.similarity !== undefined && row.similarity !== null" class="srf-sim">
                相似度 {{ (Number(row.similarity) * 100).toFixed(1) }}%
              </span>
            </div>

            <div class="srf-controls">
              <el-input
                v-model="row.draftName"
                size="small"
                maxlength="48"
                clearable
                placeholder="输入姓名（留空保存即清除）"
                :disabled="savingId === row.id"
                style="max-width: 210px"
                @input="onNameChange(row)"
              />
              <el-checkbox
                v-if="row.sample_supported"
                v-model="row.draftEnroll"
                :disabled="savingId === row.id || !row.draftName.trim()"
              >
                用作识别样本
              </el-checkbox>
              <el-button
                size="small"
                class="pro-btn-primary"
                :loading="savingId === row.id"
                :disabled="!isRowDirty(row) || Boolean(savingId)"
                @click="saveRow(row)"
              >
                保存
              </el-button>
            </div>
          </div>
        </article>
      </div>
    </div>

    <p v-if="statusNotice" class="srf-notice" role="status">{{ statusNotice }}</p>
  </section>
</template>

<script setup>
import { onBeforeUnmount, ref, watch } from 'vue'
import { labelSmartRuleFace, listSmartRuleFaces, parseSmartRuleError } from '@/api/smartRules'

const props = defineProps({
  deviceId: { type: String, required: true },
  ruleId: { type: String, required: true },
  saved: { type: Boolean, default: false },
  lastTriggerAt: { type: Number, default: 0 },
  remoteTunnelReady: { type: Boolean, default: false }
})

const emit = defineEmits(['open-remote-management'])

const FACE_STATE_MAP = {
  unknown: { text: '未识别', tone: 'is-gray' },
  manual: { text: '人工命名', tone: 'is-blue' },
  auto: { text: '自动识别', tone: 'is-green' },
  review: { text: '待复核', tone: 'is-amber' },
  quality: { text: '质量不佳', tone: 'is-red' },
  unavailable: { text: '模型不可用', tone: 'is-gray' }
}

const rows = ref([])
const loading = ref(false)
const savingId = ref('')
const errorMessage = ref('')
const oversizeBlocked = ref(false)
const statusNotice = ref('')
let requestSeq = 0
let refreshTimer = null

function formatFaceState(state) {
  return FACE_STATE_MAP[state]?.text || state || '未识别'
}

function statePillClass(state) {
  return FACE_STATE_MAP[state]?.tone || 'is-gray'
}

function formatCaptureTime(ms) {
  const n = Number(ms)
  return Number.isFinite(n) && n > 0 ? new Date(n).toLocaleString() : '-'
}

function isRowDirty(row) {
  return row.draftName.trim() !== row.name || (Boolean(row.sample_supported) && row.draftEnroll !== Boolean(row.enrolled))
}

function onNameChange(row) {
  if (!row.draftName.trim()) {
    row.draftEnroll = false
  }
}

async function loadFaces() {
  if (!props.saved || !props.deviceId || !props.ruleId) return
  const seq = ++requestSeq
  loading.value = true
  errorMessage.value = ''
  statusNotice.value = ''
  try {
    const res = await listSmartRuleFaces(props.deviceId, props.ruleId)
    if (seq !== requestSeq) return
    const list = Array.isArray(res?.data?.faces) ? res.data.faces : []
    rows.value = list.slice().reverse().map(item => ({
      ...item,
      name: String(item.name || ''),
      enrolled: Boolean(item.enrolled),
      draftName: String(item.name || ''),
      draftEnroll: Boolean(item.enrolled)
    }))
    oversizeBlocked.value = false
  } catch (err) {
    if (seq !== requestSeq) return
    const info = parseSmartRuleError(err, '读取人脸历史抓拍失败')
    if (info.isFaceOversize) {
      oversizeBlocked.value = true
    }
    errorMessage.value = info.message
  } finally {
    if (seq === requestSeq) loading.value = false
  }
}

async function saveRow(row) {
  if (savingId.value || !isRowDirty(row)) return
  const cleanName = row.draftName.trim()
  if (row.sample_supported && row.draftEnroll && !cleanName) {
    statusNotice.value = '勾选「用作识别样本」时姓名不能为空'
    return
  }
  savingId.value = row.id
  statusNotice.value = ''
  try {
    const payload = {
      rule_id: props.ruleId,
      id: row.id,
      previous: row.name,
      name: cleanName
    }
    if (row.sample_supported) {
      payload.enroll = Boolean(row.draftEnroll)
      payload.previous_enrolled = Boolean(row.enrolled)
    }
    await labelSmartRuleFace(props.deviceId, payload)
    row.name = cleanName
    row.draftName = cleanName
    if (row.sample_supported) {
      row.enrolled = Boolean(row.draftEnroll)
    }
    row.state = cleanName ? 'manual' : 'unknown'
    statusNotice.value = row.enrolled ? '姓名和识别样本已保存至设备' : cleanName ? '姓名已保存至设备' : '已清除该人脸姓名'
  } catch (err) {
    const info = parseSmartRuleError(err, '保存人脸标记失败')
    statusNotice.value = info.message
  } finally {
    savingId.value = ''
  }
}

watch(() => [props.deviceId, props.ruleId, props.saved], () => {
  clearTimeout(refreshTimer)
  requestSeq++
  rows.value = []
  errorMessage.value = ''
  oversizeBlocked.value = false
  statusNotice.value = ''
  if (props.saved) {
    void loadFaces()
  }
}, { immediate: true })

watch(() => props.lastTriggerAt, (next, prev) => {
  if (!props.saved || !next || next === prev || oversizeBlocked.value) return
  clearTimeout(refreshTimer)
  refreshTimer = setTimeout(() => {
    if (!savingId.value && !loading.value && !oversizeBlocked.value) {
      void loadFaces()
    }
  }, 1500)
})

onBeforeUnmount(() => {
  clearTimeout(refreshTimer)
  requestSeq++
})
</script>

<style scoped>
.srf-root {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 12px 14px;
  border-radius: 10px;
  border: 1px solid #e5ebf5;
  background: #f8fafc;
}

.srf-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
}

.srf-title-group {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 8px;
}

.srf-title-group h4 {
  margin: 0;
  font-size: 13.5px;
  font-weight: 600;
  color: #172b4d;
}

.srf-quota {
  font-size: 12px;
  color: #64748b;
}

.srf-oversize-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
}

.srf-list {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(340px, 1fr));
  gap: 10px;
}

.srf-card {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px;
  border-radius: 8px;
  border: 1px solid #e5ebf5;
  background: #ffffff;
}

.srf-thumb {
  width: 68px;
  height: 68px;
  border-radius: 8px;
  object-fit: cover;
  background: #eef2f7;
  flex-shrink: 0;
}

.srf-thumb.is-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  color: #94a3b8;
  font-size: 12px;
}

.srf-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.srf-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  font-size: 12px;
  color: #64748b;
}

.srf-sim {
  color: #1f7a4d;
  font-weight: 500;
}

.srf-controls {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.srf-notice {
  margin: 0;
  font-size: 12.5px;
  color: #2468f2;
}
</style>
