<template>
  <div class="pro-page service-mall-page service-mall-smart-page">
    <header class="mall-hero">
      <div class="mall-hero-main">
        <h1 class="mall-hero-title">{{ $tp('智能服务') }}</h1>
        <p class="mall-hero-desc">{{ $tp('查看在线 VLS 摄像机的模型状态和实时画面。') }}</p>
      </div>
      <dl class="mall-metrics">
        <div class="mall-metric">
          <dt><i class="mall-dot tone-green" />{{ $tp('在线 AI 摄像机') }}</dt>
          <dd><span class="num">{{ summary?.onlineCount ?? '—' }}</span><span class="unit">{{ $tp('台') }}</span></dd>
        </div>
        <div class="mall-metric">
          <dt><i class="mall-dot" />{{ $tp('运行中的模型') }}</dt>
          <dd><span class="num">{{ summary?.runningModelCount ?? '—' }}</span><span class="unit">{{ $tp('个') }}</span></dd>
        </div>
        <div class="mall-metric">
          <dt><i class="mall-dot tone-slate" />{{ $tp('全部停用的模型') }}</dt>
          <dd><span class="num">{{ summary?.disabledModelCount ?? '—' }}</span><span class="unit">{{ $tp('个') }}</span></dd>
        </div>
        <div class="mall-metric">
          <dt><i class="mall-dot tone-purple" />{{ $tp('运行模型的摄像机') }}</dt>
          <dd><span class="num">{{ summary?.cameraCount ?? '—' }}</span><span class="unit">{{ $tp('台') }}</span></dd>
        </div>
      </dl>
    </header>

    <section class="mall-section">
      <div class="mall-section-head">
        <h2 class="mall-section-title">{{ $tp('摄像机模型') }}
          <span v-if="loading && summary" class="mall-section-note" role="status">{{ $tp('正在向摄像机核对运行状态…') }}</span>
        </h2>
        <div class="smart-topbar">
          <el-input v-model="keyword" class="pro-search-pill" clearable :placeholder="$tp('搜索模型名称或 ID')">
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <el-button class="pro-icon-btn" :title="$tp('刷新')" :aria-label="$tp('刷新')" :loading="loading" @click="loadModels">
            <el-icon v-if="!loading"><RefreshRight /></el-icon>
          </el-button>
        </div>
      </div>
      <el-alert v-if="!loading && !summary" type="error" show-icon :closable="false"
        :title="$tp('摄像机数据加载失败，请刷新重试。')" />
      <el-alert v-if="summary?.unconfirmed" type="warning" show-icon :closable="false"
        :title="$tp('部分摄像机未能实时核对，已采用最近心跳，可能遗漏内置模型。')" />
      <div v-if="summary || loading" v-loading="loading && !summary" class="model-list">
        <div v-if="models.length" class="pro-smart-grid">
          <button v-for="model in models" :key="model.id" type="button"
            class="pro-smart-card model-card" @click="openCameras(model)">
            <span class="model-head">
              <span class="pro-smart-icon" :class="model.runningCount ? 'tone-indigo' : 'tone-idle'">
                <el-icon><Cpu /></el-icon>
              </span>
              <el-tag round :type="model.runningCount ? 'success' : 'info'" effect="light">
                {{ model.runningCount ? $tp('运行中') : $tp('已停用') }}
              </el-tag>
            </span>
            <span class="model-info">
              <strong>{{ model.name || model.id }}</strong>
              <span v-if="model.name" class="model-id" dir="ltr">{{ model.id }}</span>
            </span>
            <span class="model-foot">
              <span>{{ $tp('运行中') }} <b>{{ model.runningCount }}</b></span>
              <span>{{ $tp('已停用') }} <b>{{ model.disabledCount }}</b></span>
              <span class="model-action">{{ $tp('查看摄像机') }}<el-icon><ArrowRight /></el-icon></span>
            </span>
          </button>
        </div>
        <el-empty v-else-if="!loading" :image-size="86"
          :description="summary?.models.length ? $tp('没有匹配的模型') :
            summary?.onlineCount ? $tp('暂无运行中或已停用的模型') : $tp('暂无在线 AI 摄像机')" />
      </div>
    </section>

    <el-drawer v-model="drawerVisible" class="service-mall-drawer" :title="$tp('摄像机清单')" @close="preview = null"
      size="min(780px, 100%)" append-to-body destroy-on-close>
      <template v-if="selected">
        <h3 class="selected-model">{{ selected.name || selected.id }}</h3>
        <div class="mall-section-head">
          <span>
            <template v-if="cameraKeyword.trim()">{{ cameras.length }} / </template>
            {{ selected.devices.length }} {{ $tp('台') }}
          </span>
          <el-input v-model="cameraKeyword" clearable class="camera-search" :placeholder="$tp('搜索摄像机名称 / 编号')">
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
        </div>
        <el-table :data="cameras" class="pro-table" row-key="deviceId" :empty-text="$tp('没有匹配的摄像机')">
          <el-table-column prop="deviceName" :label="$tp('设备名称')" min-width="145" show-overflow-tooltip>
            <template #default="{ row }">
              <button class="camera-link" type="button" :disabled="row.id == null" :title="$tp('播放')" @click="preview = row">
                <el-icon><VideoPlay /></el-icon><span>{{ row.deviceName }}</span>
              </button>
            </template>
          </el-table-column>
          <el-table-column prop="deviceId" :label="$tp('设备编号')" min-width="224" show-overflow-tooltip />
          <el-table-column :label="$tp('模型状态')" width="104">
            <template #default="{ row }">
              <el-tag size="small" :type="row.modelStatus === 'running' ? 'success' : 'info'">
                {{ row.modelStatus === 'running' ? $tp('运行中') : $tp('已停用') }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column :label="$tp('最近心跳')" min-width="185">
            <template #default="{ row }">{{ formatDeviceTime(row.lastHeartbeatTime) }}</template>
          </el-table-column>
        </el-table>
      </template>
      <el-empty v-else :description="$tp('暂无摄像机上报该模型')" />
    </el-drawer>
    <el-dialog :model-value="!!preview" :title="preview?.deviceName" width="min(960px, 92vw)"
      align-center append-to-body destroy-on-close @close="preview = null">
      <div v-if="preview" class="camera-preview">
        <VlsDevicePlayer :key="preview.id" :device="preview" />
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import '@/assets/style/pro-design.scss'
import './service-mall.scss'
import { computed, onBeforeUnmount, onMounted, ref, shallowRef } from 'vue'
import { ArrowRight, Cpu, RefreshRight, Search, VideoPlay } from '@element-plus/icons-vue'
import VlsDevicePlayer from '@/components/VlsDevicePlayer.vue'
import { queryDeviceModels } from '@/api/deviceModels'
import { getVlsDeviceCatalog } from '@/api/vlsDeviceCatalog'
import { formatDeviceTime } from '@/utils/deviceStateDisplay'
import { refreshRunningModels } from './runningModels.mjs'

defineOptions({ name: 'ServiceMallSmartServices' })

const loading = ref(true)
const summary = shallowRef(null)
const keyword = ref('')
const drawerVisible = ref(false)
const selectedId = ref('')
const selected = computed(() => summary.value?.models.find(model => model.id === selectedId.value))
const preview = shallowRef(null)
const controller = new AbortController()
const cameraKeyword = ref('')

const models = computed(() => {
  const query = keyword.value.trim().toLowerCase()
  return summary.value?.models.filter(row =>
    row.name.toLowerCase().includes(query) || row.id.toLowerCase().includes(query)) ?? []
})
const cameras = computed(() => {
  const query = cameraKeyword.value.trim().toLowerCase()
  return selected.value?.devices.filter(row =>
    row.deviceName.toLowerCase().includes(query) || row.deviceId.toLowerCase().includes(query)) ?? []
})

async function loadModels() {
  loading.value = true
  try {
    // Use stable pagination while heartbeats keep changing the default device order.
    const devices = await getVlsDeviceCatalog({ online: true, orderByColumn: 'id' })
    await refreshRunningModels(devices, queryDeviceModels, result => {
      summary.value = result
    }, controller.signal)
  } catch {
    summary.value = null
  } finally {
    loading.value = false
  }
}

function openCameras(row) {
  selectedId.value = row.id
  cameraKeyword.value = ''
  drawerVisible.value = true
}

onMounted(loadModels)
onBeforeUnmount(() => controller.abort())
</script>

<style scoped>
.smart-topbar, .model-head, .model-foot, .model-action {
  display: flex;
  align-items: center;
}

.smart-topbar, .model-foot {
  gap: 12px;
}

.model-list {
  min-height: 176px;
}

.model-list .pro-smart-grid {
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 292px), 1fr));
}

.model-card {
  min-width: 0;
  text-align: start;
  font: inherit;
  cursor: pointer;
}

.model-card:focus-visible {
  outline: 2px solid var(--el-color-primary);
  outline-offset: 2px;
}

.model-head {
  justify-content: space-between;
}

.tone-idle {
  background: #f1f4f9;
  color: #697891;
}

.model-info {
  flex: 1;
  overflow-wrap: anywhere;
}

.model-info strong, .selected-model {
  color: var(--mall-ink, #0e2a5a);
  font-weight: 600;
  line-height: 1.5;
}

.model-info strong {
  display: block;
  text-wrap: balance;
  font-size: 16px;
}

.model-id {
  display: block;
  margin-top: 5px;
  font-size: 13px;
  color: var(--mall-sub);
}

.model-foot {
  flex-wrap: wrap;
  border-top: 1px solid var(--mall-line);
  padding-top: 14px;
  color: var(--mall-sub);
  font-size: 13px;
}

.model-foot b {
  color: var(--mall-ink);
  font-size: 16px;
  font-variant-numeric: tabular-nums;
}

.model-action {
  margin-inline-start: auto;
  color: var(--el-color-primary);
  gap: 3px;
}

.selected-model {
  margin: 0 0 16px;
  overflow-wrap: anywhere;
}

.camera-search {
  width: min(260px, 100%);
}

.camera-link {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: 100%;
  padding: 0;
  border: 0;
  background: transparent;
  color: var(--el-color-primary);
  font: inherit;
  cursor: pointer;
}

.camera-link span {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.camera-link:hover span {
  text-decoration: underline;
}

.camera-preview {
  aspect-ratio: 16 / 9;
  max-height: 75vh;
  margin: auto;
}
</style>
