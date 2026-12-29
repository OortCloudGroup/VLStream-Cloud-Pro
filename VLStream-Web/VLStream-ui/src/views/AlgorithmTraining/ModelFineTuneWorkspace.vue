<template>
  <div class="finetune-page">
    <div class="vls-page-card ft-header">
      <div>
        <h2>一键微调工作台</h2>
        <p class="ft-sub">选择样本源与目标算法 → 审查并剔除异常样本 → 自动分层冻结划分并启动微调与入库转换</p>
      </div>
      <div class="ft-header-actions">
        <el-button @click="router.push('/algorithm-training')">返回训练列表</el-button>
        <el-button :loading="loadingSessions" @click="loadSessions">刷新会话</el-button>
      </div>
    </div>

    <div class="vls-page-card">
      <el-steps :active="step" finish-status="success" simple>
        <el-step title="1. 选择源与目标版本" />
        <el-step title="2. 审查样本与自动标注" />
        <el-step title="3. 一键冻结并启动微调" />
      </el-steps>

      <!-- Step 1 -->
      <div v-if="step === 0" class="ft-step-body">
        <el-form :model="form" label-width="120px" style="max-width: 700px">
          <el-form-item label="样本来源">
            <el-radio-group v-model="form.sourceType">
              <el-radio value="DATASET">已有标注数据集</el-radio>
              <el-radio value="LIVE">实时摄像头抽帧</el-radio>
              <el-radio value="RECORDING">历史录像抽帧</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item v-if="form.sourceType === 'DATASET'" label="工作数据集">
            <el-select v-model="form.sourceDatasetId" placeholder="选择包含样本的数据集" filterable style="width: 100%">
              <el-option v-for="ds in datasets" :key="ds.id" :label="`${ds.annotationName || ds.name} (#${ds.id})`" :value="String(ds.id)" />
            </el-select>
          </el-form-item>
          <template v-else>
            <el-form-item label="源摄像头信息">
              <div class="ft-row">
                <el-select v-model="form.protocol" style="width: 130px">
                  <el-option v-for="p in ['VLSTREAM', 'ISUP', 'DAHUA', 'RTSP', 'ONVIF', 'GB28181', 'CUSTOM']" :key="p" :label="p" :value="p" />
                </el-select>
                <el-input v-model="form.deviceRowId" placeholder="设备行ID" style="flex: 1" />
                <el-input v-model="form.channelId" placeholder="通道(默认1)" style="width: 110px" />
              </div>
            </el-form-item>
            <el-form-item label="目标数据集">
              <el-select v-model="form.sourceDatasetId" placeholder="可选：先关联存放抽帧样本的数据集" clearable filterable style="width: 100%">
                <el-option v-for="ds in datasets" :key="ds.id" :label="`${ds.annotationName || ds.name} (#${ds.id})`" :value="String(ds.id)" />
              </el-select>
              <div class="ft-inline-tip">当前版本暂不直接拉流后台抽帧；若未关联数据集，请在「数据管理 / 智能标注」导入帧图片并预标注后回来一键微调。</div>
            </el-form-item>
          </template>
          <el-form-item label="目标算法">
            <el-select v-model="form.algorithmId" placeholder="选择要微调的算法" filterable style="width: 100%" @change="fetchNextVersion">
              <el-option v-for="al in algorithms" :key="al.id" :label="al.name || al.algorithmName" :value="String(al.id)" />
            </el-select>
          </el-form-item>
          <el-form-item label="自动递增版本">
            <el-tag type="success" size="large">{{ nextVersionInfo.nextVersion || '选择算法后自动计算' }}</el-tag>
            <span class="ft-hint">（当前最新：{{ nextVersionInfo.currentVersion || '—' }}）</span>
          </el-form-item>
          <el-form-item label="自动标注引擎">
            <el-radio-group v-model="form.autoLabelMode">
              <el-radio value="LOCAL_VLM">本地 VLM {{ localCaps.localVlmAvailable ? `· ${localCaps.localVlmModel || 'VLM'} (在线)` : '(未配置)' }}</el-radio>
              <el-radio value="LOCAL_ONNX">本地 ONNX {{ localCaps.localOnnxAvailable ? '(在线)' : '(未配置)' }}</el-radio>
              <el-radio value="CLOUD_LLM">云端视觉大模型</el-radio>
              <el-radio value="NONE">跳过预标注</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="训练节点 GPU">
            <el-select v-model="form.nodeId" placeholder="选择可用算力节点" style="width: 100%">
              <el-option v-for="n in computeNodes" :key="n.id" :label="`${n.name} · ${n.gpuModel || 'GPU'}`" :value="String(n.id)" />
            </el-select>
          </el-form-item>
          <el-form-item label="训练参数">
            <div class="ft-row">
              <el-input-number v-model="form.epochs" :min="1" :max="300" controls-position="right" /> <span class="ft-unit">Epochs</span>
              <el-input-number v-model="form.batchSize" :min="1" :max="128" controls-position="right" /> <span class="ft-unit">Batch</span>
              <el-select v-model="form.imgSize" style="width: 110px">
                <el-option :value="416" label="416px" />
                <el-option :value="640" label="640px" />
                <el-option :value="960" label="960px" />
              </el-select>
            </div>
          </el-form-item>
          <el-form-item>
            <el-button type="primary" :loading="creating" @click="handleCreateSession">创建微调会话并进入审查</el-button>
          </el-form-item>
        </el-form>
      </div>

      <!-- Step 2 -->
      <div v-else-if="step === 1" class="ft-step-body">
        <div class="ft-session-bar">
          <div>
            <strong>{{ activeSession?.sessionName }}</strong>
            <el-tag size="small" type="success" style="margin-left: 8px">{{ activeSession?.targetVersion }}</el-tag>
            <span class="ft-hint">样本 {{ samples.length }} 张 · 已标注实例 {{ activeSession?.labeledCount || 0 }} 个</span>
          </div>
          <div class="ft-row">
            <el-button @click="step = 0">返回上一步</el-button>
            <el-button
              type="success"
              plain
              :loading="autoLabeling"
              :disabled="!activeSession?.sourceDatasetId"
              @click="handleOneClickAutoLabel"
            >
              一键大模型自动标注
            </el-button>
            <el-button type="primary" :disabled="!activeSession?.sourceDatasetId" @click="step = 2">下一步：冻结并启动</el-button>
          </div>
        </div>
        <div v-loading="loadingDetail" class="ft-sample-grid">
          <div v-for="img in samples" :key="img.id" class="ft-sample-card">
            <div class="ft-sample-meta">
              <span class="ft-sample-name" :title="img.imageName">{{ img.imageName }}</span>
              <el-tag size="small" :type="img.annotationCount > 0 ? 'success' : 'warning'">{{ img.annotationCount }} 框</el-tag>
            </div>
            <div class="ft-sample-path">{{ img.datasetSplit || '未划分' }}</div>
            <el-button type="danger" link size="small" @click="handleRemoveSample(img)">剔除样本</el-button>
          </div>
          <el-empty v-if="!loadingDetail && !samples.length" description="当前数据集暂无可预览样本，请先在数据管理中上传图片或标注" />
        </div>
      </div>

      <!-- Step 3 -->
      <div v-else class="ft-step-body">
        <el-result v-if="activeSession?.status === 'COMPLETED'" icon="success" title="微调训练已完成" :sub-title="`产出版本：${activeSession.targetVersion}，可前往模型库部署或绑定场景排班`">
          <template #extra>
            <el-button type="primary" @click="router.push('/algorithm-model')">前往模型库</el-button>
            <el-button @click="resetWizard">新建微调会话</el-button>
          </template>
        </el-result>
        <div v-else class="ft-launch-box">
          <div class="ft-launch-summary">
            <div><strong>会话名称：</strong>{{ activeSession?.sessionName }}</div>
            <div><strong>目标版本：</strong>{{ activeSession?.targetVersion }}</div>
            <div><strong>训练轮数：</strong>{{ form.epochs }} Epochs · Batch {{ form.batchSize }} · {{ form.imgSize }}px</div>
            <div><strong>当前状态：</strong><el-tag size="small">{{ activeSession?.status }}</el-tag></div>
          </div>
          <el-progress :percentage="activeSession?.progress || 0" :status="activeSession?.status === 'FAILED' ? 'exception' : undefined" />
          <div class="ft-row" style="margin-top: 14px">
            <el-button v-if="activeSession?.status === 'READY_FOR_REVIEW'" @click="step = 1">返回审查样本</el-button>
            <el-button v-if="activeSession?.status === 'READY_FOR_REVIEW'" type="primary" :loading="starting" @click="handleStartFineTune">
              一键分层冻结划分并启动微调
            </el-button>
            <el-button v-if="activeSession?.status === 'TRAINING'" :loading="loadingDetail" @click="refreshActiveDetail">刷新训练进度</el-button>
            <el-button @click="router.push('/algorithm-model')">前往模型库</el-button>
          </div>
          <div class="ft-logs">
            <div v-for="(line, idx) in sessionLogs" :key="idx" class="ft-log-line">{{ line }}</div>
          </div>
        </div>
      </div>
    </div>

    <div class="vls-page-card">
      <h3 style="margin: 0 0 12px">历史微调会话</h3>
      <el-table v-loading="loadingSessions" :data="sessions" stripe>
        <el-table-column prop="sessionName" label="会话名称" min-width="200" show-overflow-tooltip />
        <el-table-column prop="sourceType" label="来源" width="100" />
        <el-table-column prop="targetVersion" label="目标版本" width="110" />
        <el-table-column prop="progress" label="进度" width="120">
          <template #default="{ row }">{{ row.progress || 0 }}%</template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="150">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'COMPLETED' ? 'success' : row.status === 'FAILED' ? 'danger' : 'info'">{{ row.status }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="130">
          <template #default="{ row }">
            <el-button link type="primary" @click="openSession(row)">查看详情</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/utils/request'
import {
  getNextModelVersion,
  listFineTuneSessions,
  createFineTuneSession,
  getFineTuneSession,
  removeFineTuneSample,
  startFineTuneSession,
  getLocalAutoLabelCapabilities
} from '@/api/fineTune'
import { createSmartTask } from '@/api/smartAnnotation'

const router = useRouter()
const step = ref(0)
const loadingSessions = ref(false)
const loadingDetail = ref(false)
const creating = ref(false)
const starting = ref(false)
const autoLabeling = ref(false)

const sessions = ref([])
const datasets = ref([])
const algorithms = ref([])
const computeNodes = ref([])
const localCaps = ref({ localVlmAvailable: false, localOnnxAvailable: false, localVlmModel: '' })
const nextVersionInfo = ref({ currentVersion: '', nextVersion: '' })

const activeSession = ref(null)
const samples = ref([])
const sessionLogs = ref([])

const form = ref({
  sourceType: 'DATASET',
  sourceDatasetId: '',
  protocol: 'VLSTREAM',
  deviceRowId: '',
  channelId: '1',
  algorithmId: '',
  nodeId: '',
  epochs: 30,
  batchSize: 16,
  imgSize: 640,
  autoLabelMode: 'LOCAL_VLM'
})

async function loadOptions() {
  try {
    const [dsRes, algRes, nodeRes, capRes] = await Promise.allSettled([
      request({ url: '/vlsAlgorithmAnnotation/list', method: 'get', params: { size: 100 }, silentError: true }),
      request({ url: '/vlsAlgorithm/list', method: 'get', params: { size: 100 }, silentError: true }),
      request({ url: '/cloud-ai/nodes', method: 'get', silentError: true }),
      getLocalAutoLabelCapabilities()
    ])
    const pickList = (res) => {
      if (res.status !== 'fulfilled') return []
      const d = res.value?.data
      if (Array.isArray(d)) return d
      return d?.records || d?.rows || []
    }
    datasets.value = pickList(dsRes)
    algorithms.value = pickList(algRes)
    computeNodes.value = pickList(nodeRes)
    if (capRes.status === 'fulfilled' && capRes.value?.data) {
      localCaps.value = capRes.value.data
      form.value.autoLabelMode = capRes.value.data.localVlmAvailable ? 'LOCAL_VLM' : 'CLOUD_LLM'
    }
  } catch { /* ignore partial option errors */ }
}

async function fetchNextVersion() {
  if (!form.value.algorithmId) return
  try {
    const res = await getNextModelVersion(form.value.algorithmId)
    if (res?.data) nextVersionInfo.value = res.data
  } catch { /* ignore */ }
}

async function loadSessions() {
  loadingSessions.value = true
  try {
    const res = await listFineTuneSessions()
    sessions.value = Array.isArray(res?.data) ? res.data : []
  } finally {
    loadingSessions.value = false
  }
}

async function handleCreateSession() {
  if (!form.value.algorithmId) return ElMessage.warning('请选择目标算法')
  if (form.value.sourceType === 'DATASET' && !form.value.sourceDatasetId) return ElMessage.warning('请选择工作数据集')
  creating.value = true
  try {
    const res = await createFineTuneSession({
      sourceType: form.value.sourceType,
      sourceDatasetId: form.value.sourceDatasetId || null,
      protocol: form.value.protocol,
      deviceRowId: form.value.deviceRowId || null,
      channelId: form.value.channelId || '1',
      algorithmId: form.value.algorithmId,
      nodeId: form.value.nodeId || null,
      epochs: form.value.epochs,
      batchSize: form.value.batchSize,
      imgSize: form.value.imgSize,
      autoLabelMode: form.value.autoLabelMode,
      targetVersion: nextVersionInfo.value.nextVersion || undefined
    })
    activeSession.value = res.data
    await refreshActiveDetail()
    await loadSessions()
    step.value = 1
    ElMessage.success('微调会话已创建')
  } catch (err) {
    ElMessage.error(err?.message || '创建会话失败')
  } finally {
    creating.value = false
  }
}

async function openSession(row) {
  activeSession.value = row
  await refreshActiveDetail()
  step.value = ['TRAINING', 'COMPLETED', 'FAILED'].includes(row.status) ? 2 : 1
}

async function refreshActiveDetail() {
  if (!activeSession.value?.id) return
  loadingDetail.value = true
  try {
    const res = await getFineTuneSession(activeSession.value.id)
    if (res?.data) {
      activeSession.value = res.data.session
      samples.value = res.data.samples || []
      sessionLogs.value = res.data.logs || []
    }
  } finally {
    loadingDetail.value = false
  }
}

async function handleRemoveSample(img) {
  try {
    await ElMessageBox.confirm(`剔除样本「${img.imageName}」？该操作将同步移除数据集中的对应样本与标注。`, '剔除确认', {
      type: 'warning', confirmButtonText: '剔除', cancelButtonText: '取消'
    })
  } catch { return }
  try {
    await removeFineTuneSample(activeSession.value.id, img.id)
    ElMessage.success('样本已剔除')
    await refreshActiveDetail()
  } catch (err) {
    ElMessage.error(err?.message || '剔除失败')
  }
}

async function handleOneClickAutoLabel() {
  const datasetId = activeSession.value?.sourceDatasetId
  if (!datasetId) return ElMessage.warning('请先关联包含样本的数据集')
  const effectiveMode = activeSession.value?.autoLabelMode || form.value.autoLabelMode
  if (effectiveMode === 'CLOUD_LLM' || !localCaps.value.localVlmAvailable) {
    await router.push({ path: '/llm-smart-annotation', query: { dataset: String(datasetId) } })
    return
  }
  autoLabeling.value = true
  try {
    const taskName = `${activeSession.value.sessionName || '微调样本'}-自动标注`.slice(0, 80)
    const rawThreshold = Number(localCaps.value.defaultAcceptThreshold ?? 0.75)
    const confidence = Math.min(0.95, Math.max(0.05, Number.isFinite(rawThreshold) ? rawThreshold : 0.75))
    const result = await createSmartTask({
      datasetId,
      taskName,
      mode: 'local_vlm',
      modelName: localCaps.value.localVlmModel || undefined,
      confidence
    })
    ElMessage.success('已创建自动标注任务，正在跳转进度与复核页面')
    await router.push({
      path: '/smart-annotation',
      query: { task: String(result.id), dataset: String(datasetId) }
    })
  } catch (err) {
    ElMessage.error(err?.message || '启动自动标注失败')
  } finally {
    autoLabeling.value = false
  }
}

async function handleStartFineTune() {
  if (!form.value.nodeId && !activeSession.value?.nodeId) return ElMessage.warning('请选择训练 GPU 节点')
  starting.value = true
  try {
    await startFineTuneSession(activeSession.value.id, {
      nodeId: form.value.nodeId || activeSession.value.nodeId,
      epochs: form.value.epochs
    })
    ElMessage.success('已自动冻结数据集并提交微调训练，完成后将自动归档入库')
    await refreshActiveDetail()
    await loadSessions()
  } catch (err) {
    ElMessage.error(err?.message || '启动微调失败')
  } finally {
    starting.value = false
  }
}

function resetWizard() {
  activeSession.value = null
  samples.value = []
  sessionLogs.value = []
  step.value = 0
}

onMounted(() => {
  loadOptions()
  loadSessions()
})
</script>

<style scoped>
.finetune-page { display: flex; flex-direction: column; gap: 14px; padding: 14px; }
.ft-header { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 10px; }
.ft-header h2 { margin: 0 0 4px; font-size: 18px; }
.ft-sub { margin: 0; font-size: 13px; color: #64748b; }
.ft-header-actions { display: flex; gap: 8px; }
.ft-step-body { padding: 20px 8px 6px; }
.ft-row { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.ft-unit { font-size: 12px; color: #64748b; margin-right: 8px; }
.ft-hint { font-size: 12px; color: #64748b; margin-left: 8px; }
.ft-inline-tip { font-size: 12px; color: #b45309; margin-top: 6px; line-height: 1.5; }
.ft-session-bar { display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 10px; margin-bottom: 14px; }
.ft-sample-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 10px; }
.ft-sample-card { border: 1px solid #e2e8f0; border-radius: 10px; padding: 10px 12px; background: #f8fafc; display: flex; flex-direction: column; gap: 6px; }
.ft-sample-meta { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.ft-sample-name { font-size: 13px; font-weight: 500; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.ft-sample-path { font-size: 11px; color: #64748b; }
.ft-launch-box { display: flex; flex-direction: column; gap: 12px; }
.ft-launch-summary { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 10px; padding: 12px; background: #f8fafc; border-radius: 10px; font-size: 13px; }
.ft-logs { margin-top: 8px; padding: 10px 12px; border-radius: 8px; background: #0f172a; color: #e2e8f0; font-family: monospace; font-size: 12px; max-height: 220px; overflow: auto; }
.ft-log-line { line-height: 1.6; }
</style>
