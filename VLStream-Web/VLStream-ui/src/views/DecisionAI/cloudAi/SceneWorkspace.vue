<template>
  <main class="cloud-ai-page scene-governance-hub">
    <header class="cloud-ai-heading">
      <div>
        <span class="cloud-ai-eyebrow">{{ $tp("端云协同 / 智能调度") }}</span>
        <h1>{{ $tp("场景治理") }}</h1>
        <p>{{ $tp("统一控制各摄像头分时段运行什么算法识别哪些事件（边缘盒子走 MQTT，普通/ISUP/大华摄像头走云端 GPU）。") }}</p>
      </div>
      <div style="display: flex; gap: 8px; flex-wrap: wrap">
        <el-button @click="loadAll">刷新</el-button>
        <el-button type="primary" :icon="Plus" @click="openRuleDialog(null)">新增分时段规则</el-button>
      </div>
    </header>

    <el-tabs v-model="activeTab" class="scene-tabs">
      <!-- Tab 1: 按摄像头分时段排班（默认） -->
      <el-tab-pane label="按摄像头分时段排班" name="schedule">
        <div class="schedule-filter-bar">
          <el-input v-model="camFilter" placeholder="搜索摄像头名称或 ID" clearable style="width: 260px" />
          <el-button size="small" plain @click="activeTab = 'templates'">从场景模板批量套用</el-button>
          <span class="cloud-ai-count">共 {{ filteredCameras.length }} 路已排班摄像头</span>
        </div>

        <div v-loading="loadingSchedule" class="timeline-list">
          <CameraScheduleTimeline
            v-for="cam in filteredCameras"
            :key="cam.cameraKey"
            :camera="cam"
            :applying="applyingKey === cam.cameraKey"
            @add-rule="openRuleForSlot"
            @edit-rule="openRuleDialog"
            @apply-now="handleApplyNow"
            @preset="applyPreset"
          />
          <el-empty v-if="!loadingSchedule && !filteredCameras.length" description="暂无摄像头排班规则，点击右上角新增第一条分时段算法规则">
            <el-button type="primary" @click="openRuleDialog(null)">立即新增排班规则</el-button>
          </el-empty>
        </div>
      </el-tab-pane>

      <!-- Tab 2: 场景模板批量套用（保留原云端场景能力） -->
      <el-tab-pane label="场景模板" name="templates">
        <div class="cloud-ai-toolbar">
          <el-input v-model="search" :placeholder="$tp('搜索场景名称')" :prefix-icon="Search" clearable @keyup.enter="load(true)" @clear="load(true)" />
          <el-button @click="load(true)">{{ $tp("查询") }}</el-button>
          <el-button type="primary" :icon="Plus" @click="edit()">{{ $tp("新建场景模板") }}</el-button>
          <span class="cloud-ai-count">{{ $tp("共") }} {{ total }} {{ $tp("个场景") }}</span>
        </div>
        <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
        <el-table v-loading="loading" :data="rows" row-key="id">
          <el-table-column :label="$tp('场景')" min-width="220">
            <template #default="{ row }">
              <span class="cloud-ai-main-text">{{ row.name }}</span>
              <span class="cloud-ai-secondary">{{ row.description || '尚未填写场景说明' }}</span>
            </template>
          </el-table-column>
          <el-table-column :label="$tp('检测范围')" min-width="155">
            <template #default="{ row }">
              {{ row.config.cameras?.length || 0 }} {{ $tp("路摄像机 ·") }} {{ row.config.models?.length || 0 }} {{ $tp("个模型") }}
            </template>
          </el-table-column>
          <el-table-column :label="$tp('执行资源')" min-width="170">
            <template #default="{ row }">{{ row.config.nodeName || '待配置 GPU' }}</template>
          </el-table-column>
          <el-table-column :label="$tp('状态')" width="100">
            <template #default="{ row }"><el-tag :type="row.enabled ? 'success' : 'info'">{{ row.enabled ? '已启用' : '未启用' }}</el-tag></template>
          </el-table-column>
          <el-table-column :label="$tp('操作')" width="330" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" @click="edit(row)">{{ $tp("配置") }}</el-button>
              <el-button link type="primary" :disabled="!row.enabled" @click="router.push({ path: '/algorithm-task', query: { sceneId: row.id, create: '1' } })">{{ $tp("创建任务") }}</el-button>
              <LlmReviewScopeButton type="SCENE" :target-id="row.id" :label="row.name" />
              <el-dropdown trigger="click" @command="command => action(command, row)">
                <el-button link>{{ $tp("更多") }}</el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item command="toggle">{{ row.enabled ? '停用场景' : '启用场景' }}</el-dropdown-item>
                    <el-dropdown-item command="runs">{{ $tp("查看运行记录") }}</el-dropdown-item>
                    <el-dropdown-item command="delete" divided>{{ $tp("删除场景") }}</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
            </template>
          </el-table-column>
          <template #empty>
            <el-empty class="cloud-ai-empty" :description="$tp('还没有场景模板。')">
              <el-button type="primary" @click="edit()">{{ $tp("新建场景模板") }}</el-button>
            </el-empty>
          </template>
        </el-table>
        <div class="cloud-ai-footer">
          <el-pagination background layout="total, sizes, prev, pager, next" :page-sizes="[10, 20, 50]" :total="total"
            v-model:page-size="size" v-model:current-page="current" @size-change="load(true)" @current-change="load()" />
        </div>
      </el-tab-pane>

      <!-- Tab 3: 云端任务与运行日志 -->
      <el-tab-pane label="云端任务与日志" name="logs">
        <div class="logs-shortcut-card">
          <div style="display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 10px">
            <strong>最近云端 GPU 运行记录</strong>
            <div style="display: flex; gap: 8px; flex-wrap: wrap">
              <el-button size="small" :loading="runsLoading" @click="loadRecentRuns">刷新日志</el-button>
              <el-button size="small" type="primary" @click="router.push('/task-status')">打开任务状态监控</el-button>
              <el-button size="small" @click="router.push('/algorithm-task')">管理云端任务配置</el-button>
              <el-button size="small" @click="router.push('/event-management')">查看告警事件列表</el-button>
            </div>
          </div>
          <el-table v-loading="runsLoading" :data="recentRuns" stripe size="small" empty-text="暂无云端 GPU 运行记录">
            <el-table-column label="任务 / 场景" min-width="200">
              <template #default="{ row }">{{ row.snapshot?.taskName || row.snapshot?.sceneName || row.id }}</template>
            </el-table-column>
            <el-table-column prop="state" label="状态" width="120">
              <template #default="{ row }">
                <el-tag size="small" :type="row.state === 'RUNNING' ? 'success' : row.state === 'FAILED' ? 'danger' : 'info'">{{ row.state }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="message" label="说明" min-width="220" show-overflow-tooltip />
            <el-table-column prop="create_time" label="创建时间" width="170" />
          </el-table>
        </div>
      </el-tab-pane>
    </el-tabs>

    <!-- 新增/编辑分时段排班规则弹窗 -->
    <el-dialog v-model="ruleDialogVisible" :title="ruleForm.id ? '编辑排班规则' : '新增排班规则'" width="620px" destroy-on-close>
      <el-form :model="ruleForm" label-width="110px">
        <el-form-item label="规则名称">
          <el-input v-model="ruleForm.ruleName" placeholder="例如：白班安全帽巡检" maxlength="100" />
        </el-form-item>
        <el-form-item label="摄像头协议/ID">
          <div style="display: flex; gap: 8px; width: 100%">
            <el-select v-model="ruleForm.deviceProtocol" style="width: 120px">
              <el-option v-for="p in ['VLSTREAM', 'ISUP', 'DAHUA', 'RTSP', 'ONVIF', 'GB28181', 'CUSTOM']" :key="p" :label="p" :value="p" />
            </el-select>
            <el-input v-model="ruleForm.deviceRowId" placeholder="设备行ID" style="flex: 1" />
            <el-input v-model="ruleForm.channelId" placeholder="通道(1)" style="width: 90px" />
          </div>
        </el-form-item>
        <el-form-item label="设备名称/业务号">
          <div style="display: flex; gap: 8px; width: 100%">
            <el-input v-model="ruleForm.deviceName" placeholder="例如：东门球机" style="flex: 1" />
            <el-input v-model="ruleForm.deviceBusinessId" placeholder="边缘MQTT设备号(可选)" style="flex: 1" />
          </div>
        </el-form-item>
        <el-form-item label="识别算法/事件">
          <div style="display: flex; gap: 8px; width: 100%">
            <el-input v-model="ruleForm.algorithmName" placeholder="例如：安全帽检测" style="flex: 1" />
            <el-input v-model="ruleForm.eventType" placeholder="事件编码如 NO_HELMET" style="flex: 1" />
          </div>
        </el-form-item>
        <el-form-item label="执行模式">
          <el-radio-group v-model="ruleForm.executionMode">
            <el-radio value="AUTO">自动端云协同</el-radio>
            <el-radio value="EDGE">边缘盒子 MQTT</el-radio>
            <el-radio value="CLOUD">云端 GPU</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="执行时段(北京)">
          <div style="display: flex; gap: 8px; align-items: center; width: 100%; flex-wrap: wrap">
            <el-time-picker v-model="ruleForm.startTime" value-format="HH:mm" format="HH:mm" :clearable="false" style="width: 120px" />
            <span>至</span>
            <el-time-picker v-model="ruleForm.endTime" value-format="HH:mm" format="HH:mm" :clearable="false" style="width: 120px" />
            <el-select v-model="ruleForm.scheduleKind" style="width: 110px">
              <el-option label="每天" value="DAILY" />
              <el-option label="按周" value="WEEKLY" />
              <el-option label="单次" value="ONCE" />
            </el-select>
          </div>
        </el-form-item>
        <el-form-item v-if="ruleForm.scheduleKind === 'WEEKLY'" label="执行星期">
          <el-checkbox-group v-model="selectedWeekdays">
            <el-checkbox v-for="d in weekdayOptions" :key="d.value" :label="d.value" :value="d.value">{{ d.label }}</el-checkbox>
          </el-checkbox-group>
        </el-form-item>
        <el-form-item label="色块/告警等级">
          <div style="display: flex; gap: 12px; align-items: center">
            <el-color-picker v-model="ruleForm.color" />
            <el-select v-model="ruleForm.severity" style="width: 120px">
              <el-option label="P1 紧急" value="P1" />
              <el-option label="P2 重要" value="P2" />
              <el-option label="P3 一般" value="P3" />
            </el-select>
            <el-switch v-model="ruleForm.enabled" active-text="启用" inactive-text="停用" />
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button v-if="ruleForm.id" type="danger" plain style="float: left" @click="handleDeleteRule">删除规则</el-button>
        <el-button @click="ruleDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="savingRule" @click="submitRule">保存并同步</el-button>
      </template>
    </el-dialog>

    <!-- 保留原场景模板配置弹窗 -->
    <el-dialog v-model="opened" :title="editingId ? '配置场景模板' : '新建场景模板'" width="880px" class="cloud-ai-dialog" :close-on-click-modal="!saving" :close-on-press-escape="!saving" :show-close="!saving" destroy-on-close>
      <el-alert v-if="formError" :title="formError" type="error" :closable="false" show-icon />
      <el-form ref="formRef" :model="form" label-position="top" :rules="rules" v-loading="formLoading">
        <section class="cloud-ai-section">
          <h3>{{ $tp("01 · 场景与执行资源") }}</h3>
          <div class="cloud-ai-form-grid">
            <el-form-item :label="$tp('场景名称')" prop="name"><el-input v-model="form.name" maxlength="100" show-word-limit /></el-form-item>
            <el-form-item :label="$tp('自有 / 公司 GPU')" prop="nodeId">
              <el-select v-model="form.nodeId" :placeholder="$tp('选择免费 GPU')" @change="loadModels">
                <el-option v-for="node in nodeOptions" :key="node.id" :value="node.id" :label="`${node.name} · ${node.gpuModel || 'GPU'}`" :disabled="!node.enabled" />
              </el-select>
              <el-button link type="primary" :loading="checkingNode" :disabled="!form.nodeId" @click="checkNode">{{ $tp("检查连接与运行环境") }}</el-button>
            </el-form-item>
          </div>
          <el-form-item :label="$tp('场景说明')"><el-input v-model="form.description" type="textarea" :rows="2" maxlength="1000" /></el-form-item>
        </section>
        <section class="cloud-ai-section">
          <div class="cloud-ai-inline" style="justify-content:space-between">
            <h3>{{ $tp("02 · 摄像机") }} <span class="cloud-ai-help">{{ cameras.length }} {{ $tp("路") }}</span></h3>
            <el-button :icon="Plus" @click="cameraOpen = true">{{ $tp("添加摄像机") }}</el-button>
          </div>
          <div v-if="cameras.length" class="cloud-ai-selection">
            <div v-for="camera in cameras" :key="camera.grantId" class="cloud-ai-selection-row">
              <div><span class="cloud-ai-main-text">{{ camera.name }}</span><span class="cloud-ai-secondary">{{ camera.protocol }} · {{ camera.deviceId }}</span></div>
              <el-button link type="danger" @click="cameras = cameras.filter(item => item.grantId !== camera.grantId)">{{ $tp("移除") }}</el-button>
            </div>
          </div>
        </section>
        <section class="cloud-ai-section">
          <h3>{{ $tp("03 · 固定模型与告警规则") }}</h3>
          <el-select v-model="selectedModels" multiple filterable :placeholder="$tp('选择 PT 模型')" style="width:100%" :disabled="!form.nodeId" :loading="modelsLoading" @change="syncRules">
            <el-option v-for="model in modelOptions.filter(model => model.available)" :key="model.modelId" :value="model.modelId" :label="`${model.name} · v${model.version}`" />
          </el-select>
          <div v-for="rule in form.models" :key="rule.modelId" class="cloud-ai-model-rule">
            <strong>{{ modelFor(rule.modelId).name }} · v{{ modelFor(rule.modelId).version }}</strong>
            <el-form-item :label="$tp('告警类别')">
              <el-select v-model="rule.classes" multiple :placeholder="$tp('全部类别')" style="width:100%">
                <el-option v-for="(label, id) in modelFor(rule.modelId).labels" :key="id" :label="detectionClassLabel(label, currentLocale)" :value="Number(id)" />
              </el-select>
            </el-form-item>
            <div class="cloud-ai-form-grid">
              <el-form-item :label="$tp('置信度阈值')"><el-input-number v-model="rule.confidence" :min="0.01" :max="1" :step="0.05" :precision="2" /></el-form-item>
              <el-form-item :label="$tp('上报间隔（秒）')"><el-input-number v-model="rule.reportInterval" :min="1" :max="86400" :step="5" /></el-form-item>
            </div>
          </div>
        </section>
      </el-form>
      <template #footer>
        <el-button :disabled="saving" @click="opened = false">{{ $tp("取消") }}</el-button>
        <el-button type="primary" :loading="saving" :disabled="formLoading || modelsLoading" @click="save">{{ $tp("保存场景") }}</el-button>
      </template>
    </el-dialog>
    <CameraSelector v-model:open="cameraOpen" @select="addCamera" />
  </main>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Search } from '@element-plus/icons-vue'
import { currentLocale } from '@/i18n'
import { detectionClassLabel } from '@/i18n/detectionClasses'
import { cloudAi, cloudError } from '@/api/cloudAi'
import {
  listScheduleCameras,
  createScheduleRule,
  updateScheduleRule,
  deleteScheduleRule,
  checkScheduleConflicts,
  applyCameraScheduleNow
} from '@/api/sceneSchedule'
import LlmReviewScopeButton from '@/components/LlmReviewScopeButton.vue'
import CameraSelector from './CameraSelector.vue'
import CameraScheduleTimeline from './CameraScheduleTimeline.vue'
import './cloud-ai.css'

const route = useRoute()
const router = useRouter()
const activeTab = ref('schedule')

// ---- 分时段排班状态 ----
const loadingSchedule = ref(false)
const scheduleCameras = ref([])
const camFilter = ref('')
const applyingKey = ref('')
const ruleDialogVisible = ref(false)
const savingRule = ref(false)
const ruleForm = ref(emptyRule())
const weekdayOptions = [
  { value: 1, label: '周一' }, { value: 2, label: '周二' }, { value: 3, label: '周三' },
  { value: 4, label: '周四' }, { value: 5, label: '周五' }, { value: 6, label: '周六' }, { value: 7, label: '周日' }
]
const selectedWeekdays = computed({
  get() {
    try {
      const parsed = JSON.parse(ruleForm.value.weekdaysJson || '[]')
      return Array.isArray(parsed) ? parsed.map(Number).filter(n => n >= 1 && n <= 7) : []
    } catch {
      return []
    }
  },
  set(vals) {
    const clean = [...new Set((vals || []).map(Number).filter(n => n >= 1 && n <= 7))].sort((a, b) => a - b)
    ruleForm.value.weekdaysJson = JSON.stringify(clean)
  }
})

const filteredCameras = computed(() => {
  const q = camFilter.value.trim().toLowerCase()
  if (!q) return scheduleCameras.value
  return scheduleCameras.value.filter(c =>
    String(c.deviceName || '').toLowerCase().includes(q) ||
    String(c.cameraKey || '').toLowerCase().includes(q))
})

function emptyRule() {
  return {
    id: null,
    ruleName: '',
    executionMode: 'AUTO',
    deviceProtocol: 'VLSTREAM',
    deviceRowId: '',
    deviceBusinessId: '',
    deviceName: '',
    channelId: '1',
    algorithmName: '',
    eventType: '',
    scheduleKind: 'DAILY',
    weekdaysJson: '[1,2,3,4,5,6,7]',
    startTime: '08:00',
    endTime: '18:00',
    severity: 'P2',
    color: '#3b82f6',
    enabled: true
  }
}

async function loadScheduleCameras() {
  loadingSchedule.value = true
  try {
    const res = await listScheduleCameras()
    scheduleCameras.value = Array.isArray(res?.data) ? res.data : []
  } catch {
    scheduleCameras.value = []
  } finally {
    loadingSchedule.value = false
  }
}

function openRuleDialog(rule) {
  if (rule) {
    ruleForm.value = { ...emptyRule(), ...rule }
  } else {
    const preset = emptyRule()
    const camKey = String(route.query.cameraKey || '')
    if (camKey.includes(':')) {
      const [proto, rowId, ch] = camKey.split(':')
      preset.deviceProtocol = proto || 'VLSTREAM'
      preset.deviceRowId = rowId || ''
      preset.channelId = ch || '1'
    }
    ruleForm.value = preset
  }
  ruleDialogVisible.value = true
}

function openRuleForSlot(cam, startTime, endTime) {
  ruleForm.value = {
    ...emptyRule(),
    deviceProtocol: cam.deviceProtocol,
    deviceRowId: cam.deviceRowId,
    deviceBusinessId: cam.deviceBusinessId || '',
    deviceName: cam.deviceName || '',
    channelId: cam.channelId || '1',
    startTime,
    endTime
  }
  ruleDialogVisible.value = true
}

function applyPreset(cam, presetKey) {
  if (presetKey === 'workday') {
    ruleForm.value = {
      ...emptyRule(),
      ruleName: `${cam.deviceName || cam.deviceRowId}-工作日安全帽`,
      deviceProtocol: cam.deviceProtocol,
      deviceRowId: cam.deviceRowId,
      deviceBusinessId: cam.deviceBusinessId || '',
      deviceName: cam.deviceName || '',
      channelId: cam.channelId || '1',
      algorithmName: '安全帽识别',
      eventType: 'NO_HELMET',
      scheduleKind: 'WEEKLY',
      weekdaysJson: '[1,2,3,4,5]',
      startTime: '08:00',
      endTime: '18:00',
      color: '#10b981'
    }
  } else {
    ruleForm.value = {
      ...emptyRule(),
      ruleName: `${cam.deviceName || cam.deviceRowId}-夜间入侵值守`,
      deviceProtocol: cam.deviceProtocol,
      deviceRowId: cam.deviceRowId,
      deviceBusinessId: cam.deviceBusinessId || '',
      deviceName: cam.deviceName || '',
      channelId: cam.channelId || '1',
      algorithmName: '人员入侵检测',
      eventType: 'INTRUSION',
      scheduleKind: 'DAILY',
      startTime: '22:00',
      endTime: '06:00',
      severity: 'P1',
      color: '#6366f1'
    }
  }
  ruleDialogVisible.value = true
}

async function submitRule() {
  if (!ruleForm.value.ruleName || !ruleForm.value.deviceRowId || !ruleForm.value.algorithmName || !ruleForm.value.eventType) {
    return ElMessage.warning('请完整填写规则名称、设备ID、识别算法和事件编码')
  }
  if (ruleForm.value.scheduleKind === 'WEEKLY' && !selectedWeekdays.value.length) {
    return ElMessage.warning('请至少选择一天执行星期')
  }
  savingRule.value = true
  try {
    const camKey = `${String(ruleForm.value.deviceProtocol || 'VLSTREAM').toUpperCase()}:${String(ruleForm.value.deviceRowId).trim()}:${String(ruleForm.value.channelId || '1').trim()}`
    const camEntry = scheduleCameras.value.find(c => c.cameraKey === camKey)
    const candidateList = [
      ...(camEntry?.rules || []).filter(r => String(r.id) !== String(ruleForm.value.id || '')),
      { ...ruleForm.value, id: ruleForm.value.id || null }
    ]
    const conflictRes = await checkScheduleConflicts(candidateList).catch(() => null)
    if (Array.isArray(conflictRes?.data) && conflictRes.data.length) {
      ElMessage.warning(conflictRes.data[0].message || '检测到时段重叠，保存后将按优先级生效')
    }
    if (ruleForm.value.id) {
      await updateScheduleRule(ruleForm.value.id, ruleForm.value)
      ElMessage.success('排班规则已更新并同步')
    } else {
      await createScheduleRule(ruleForm.value)
      ElMessage.success('排班规则已创建并同步')
    }
    ruleDialogVisible.value = false
    await loadScheduleCameras()
  } catch (err) {
    ElMessage.error(err?.message || '保存规则失败')
  } finally {
    savingRule.value = false
  }
}

async function handleDeleteRule() {
  if (!ruleForm.value.id) return
  try {
    await ElMessageBox.confirm('确定删除该排班规则？', '删除确认', { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' })
  } catch { return }
  try {
    await deleteScheduleRule(ruleForm.value.id)
    ElMessage.success('规则已删除')
    ruleDialogVisible.value = false
    await loadScheduleCameras()
  } catch (err) {
    ElMessage.error(err?.message || '删除失败')
  }
}

async function handleApplyNow(cameraKey) {
  applyingKey.value = cameraKey
  try {
    const res = await applyCameraScheduleNow(cameraKey)
    ElMessage.success(res?.data?.syncMessage || '已触发同步')
    await loadScheduleCameras()
  } catch (err) {
    ElMessage.error(err?.message || '同步失败')
  } finally {
    applyingKey.value = ''
  }
}

// ---- 原场景模板列表逻辑 ----
const rows = ref([]), total = ref(0), current = ref(1), size = ref(20), search = ref(''), loading = ref(false), error = ref('')
const opened = ref(false), editingId = ref(null), form = ref({}), formRef = ref(), formError = ref(''), saving = ref(false), formLoading = ref(false)
const nodeOptions = ref([]), modelOptions = ref([]), selectedModels = ref([]), modelsLoading = ref(false), cameras = ref([]), cameraOpen = ref(false)
const checkingNode = ref(false)
const rules = { name: [{ required: true, whitespace: true, message: '请填写场景名称', trigger: 'blur' }], nodeId: [{ required: true, message: '请选择 GPU', trigger: 'change' }] }
let listGeneration = 0, modelGeneration = 0, editGeneration = 0

async function load(reset = false) {
  if (reset) current.value = 1
  const generation = ++listGeneration; loading.value = true; error.value = ''
  try {
    const data = await cloudAi.list('scenes', { page: current.value, size: size.value, search: search.value })
    if (generation === listGeneration) { rows.value = data.records; total.value = Number(data.total) }
  } catch (failure) {
    if (generation === listGeneration) error.value = cloudError(failure)
  } finally {
    if (generation === listGeneration) loading.value = false
  }
}

async function edit(row) {
  const generation = ++editGeneration; editingId.value = row?.id || null; formError.value = ''; formLoading.value = true; opened.value = true
  form.value = { name: '', description: '', nodeId: null, enabled: true, preSeconds: 5, postSeconds: 10, sampleFps: 2, models: [] }
  cameras.value = []; selectedModels.value = []; modelOptions.value = []
  try {
    const [nodes, detail] = await Promise.all([cloudAi.nodes(), row ? cloudAi.get('scenes', row.id) : null])
    if (generation !== editGeneration) return
    nodeOptions.value = nodes
    if (detail) {
      form.value = { ...form.value, ...detail.config, name: detail.name, description: detail.description, enabled: !!detail.enabled, revision: detail.revision }
      cameras.value = detail.config.cameras || []
      selectedModels.value = form.value.models.map(model => String(model.modelId))
      modelOptions.value = form.value.models.map(model => ({ ...model, available: true }))
    }
    if (form.value.nodeId) await loadModels(false)
  } catch (failure) { formError.value = cloudError(failure) } finally { if (generation === editGeneration) formLoading.value = false }
}

async function loadModels(clear = true) {
  const generation = ++modelGeneration; modelsLoading.value = true
  if (clear !== false) { selectedModels.value = []; form.value.models = [] }
  try { const data = await cloudAi.models(form.value.nodeId); if (generation === modelGeneration) modelOptions.value = data }
  catch (failure) { if (generation === modelGeneration) formError.value = cloudError(failure) } finally { if (generation === modelGeneration) modelsLoading.value = false }
}

const modelFor = id => modelOptions.value.find(model => model.modelId === id) || form.value.models.find(model => model.modelId === id) || {}
async function checkNode() {
  const node = nodeOptions.value.find(item => item.id === form.value.nodeId)
  if (!node) return
  checkingNode.value = true; formError.value = ''
  try {
    const message = await cloudAi.checkNode(node)
    nodeOptions.value = await cloudAi.nodes()
    if (nodeOptions.value.find(item => item.id === node.id)?.state !== 'READY') formError.value = typeof message === 'string' ? message : 'GPU 检查未通过'
    else ElMessage.success('GPU 检查通过')
  } catch (failure) { formError.value = cloudError(failure) } finally { checkingNode.value = false }
}
function syncRules() { form.value.models = selectedModels.value.map(id => form.value.models.find(rule => rule.modelId === id) || { ...modelFor(id), modelId: id, confidence: 0.5, reportInterval: 30, classes: [] }) }
function addCamera(camera) { if (!cameras.value.some(item => item.protocol === camera.protocol && item.deviceRowId === camera.deviceRowId && item.streamId === camera.streamId)) cameras.value.push(camera) }
async function save() {
  if (saving.value || !await formRef.value.validate().catch(() => false)) return
  formError.value = ''
  if (!cameras.value.length || !form.value.models.length) { formError.value = '请至少选择一路摄像机和一个算法模型'; return }
  saving.value = true
  try {
    await cloudAi.save('scenes', editingId.value, { ...form.value, cameras: cameras.value.map(item => item.grantId), models: form.value.models.map(({ modelId, confidence, reportInterval, classes }) => ({ modelId, confidence, reportInterval, classes })) })
    ElMessage.success('场景已保存'); opened.value = false; await load()
  } catch (failure) { formError.value = cloudError(failure) } finally { saving.value = false }
}
async function action(command, row) {
  if (command === 'runs') { router.push({ path: '/task-status', query: { sceneId: row.id } }); return }
  try {
    if (command === 'delete') { await ElMessageBox.confirm(`删除“${row.name}”？`, '删除场景', { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }); await cloudAi.remove('scenes', row.id) }
    else { await cloudAi.enabled('scenes', row.id, !row.enabled) }
    await load()
  } catch (failure) { if (!['cancel', 'close'].includes(failure)) error.value = cloudError(failure) }
}

const recentRuns = ref([])
const runsLoading = ref(false)
async function loadRecentRuns() {
  runsLoading.value = true
  try {
    const data = await cloudAi.list('runs', { page: 1, size: 10 })
    recentRuns.value = Array.isArray(data?.records) ? data.records : []
  } catch {
    recentRuns.value = []
  } finally {
    runsLoading.value = false
  }
}

function loadAll() {
  loadScheduleCameras()
  load()
  loadRecentRuns()
}

onMounted(() => {
  loadAll()
  if (route.query.cameraKey) {
    camFilter.value = String(route.query.cameraKey)
  }
})
</script>

<style scoped>
.scene-tabs { background: #fff; border-radius: 12px; padding: 10px 18px 18px; border: 1px solid #e2e8f0; }
.schedule-filter-bar { display: flex; align-items: center; gap: 10px; margin-bottom: 14px; flex-wrap: wrap; }
.timeline-list { display: flex; flex-direction: column; gap: 12px; min-height: 160px; }
.logs-shortcut-card { padding: 24px; background: #f8fafc; border-radius: 10px; border: 1px dashed #cbd5e1; display: flex; flex-direction: column; gap: 12px; }
</style>
