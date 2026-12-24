<template>
  <div class="library-panel" :class="{ 'is-compact': compact }">
    <div class="library-source">
      <el-radio-group v-model="filters.source" size="small" :disabled="!!cloning" @change="changeSource">
        <el-radio-button value="PLAZA">{{ $tp('开发广场') }}</el-radio-button>
        <el-radio-button value="TENANT">{{ $tp('本租户模板') }}</el-radio-button>
      </el-radio-group>
      <div class="library-scope-hint">
      {{ filters.source === 'PLAZA' ? $tp('来源：开发广场（Deployment）。') : $tp('来源：本租户另存模板。') }}
      {{ isSubScope
        ? $tp('展示串口传感器、电量仪、漏水、IO 模块等子设备模板，选用后自动克隆并挂接到当前主设备（保留预置点表，网关默认停止）。')
        : $tp('仅展示可独立联网的主设备与网关模板；串口/传感器等子设备模板请在主设备编辑页「+ 添加子设备」中选用。') }}
      </div>
    </div>

    <div class="pro-toolbar library-filters">
      <el-input
        v-model="filters.keyword"
        clearable
        :prefix-icon="Search"
        :placeholder="isSubScope
          ? $tp('搜索子设备名称、品牌或型号（如温湿度、电量仪、漏水）')
          : $tp('搜索主设备/网关模板名称、品牌或型号')"
        @input="queueSearch"
        @keyup.enter="load()"
        @clear="load()"
      />
      <el-select v-model="filters.category" filterable clearable :placeholder="$tp('全部分类')" @change="load()">
        <el-option v-for="category in categories" :key="category" :label="category" :value="category" />
      </el-select>
      <el-select v-model="filters.protocolType" clearable :placeholder="$tp('全部协议')" @change="load()">
        <el-option v-for="p in protocols" :key="p" :label="$tp(formatProtocol(p))" :value="p" />
      </el-select>
      <el-checkbox v-model="filters.mappedOnly" @change="load()">{{ $tp('仅看带点表') }}</el-checkbox>
      <button class="library-reset" type="button" @click="reset">{{ $tp('重置') }}</button>
    </div>

    <el-table
      ref="table"
      v-loading="loading"
      :data="items"
      row-key="id"
      class="pro-table library-table"
      height="var(--library-height)"
    >
      <el-table-column type="expand" width="40">
        <template #default="{ row }">
          <div class="library-note">
            <strong>{{ row.name }}</strong>
            <span>{{ row.description || $tp('暂无接入说明') }}</span>
            <span v-if="row.endpointCount">
              {{ isSubScope
                ? $tp('选用后将自动挂接到当前主设备并保留预置点表，请在子设备「业务 -> 网关接入」填写地址并手动启用。')
                : $tp('创建后请编辑网关，填写实际地址并绑定设备。网关默认停止，需手动启用。') }}
            </span>
          </div>
        </template>
      </el-table-column>
      <el-table-column :label="$tp('模板名称 / 接入说明')" min-width="240">
        <template #default="{ row }">
          <div class="pro-two-line library-title">
            <button type="button" class="library-name" :title="row.name" @click="table.toggleRowExpansion(row)">
              {{ row.name }}
            </button>
            <div class="library-sub">
              <el-tag size="small" :type="row.templateSource === 'TENANT' ? 'info' : 'primary'">{{ $tp(row.templateSource === 'TENANT' ? '本租户' : '开发广场') }}</el-tag>
              <el-tag v-if="row.templateVersion" size="small" type="info">v{{ row.templateVersion.replace(/^v/i, '') }}</el-tag>
              · {{ $tp(formatNodeType(row.nodeType)) }}
              <template v-if="row.vendor"> · {{ row.vendor }}</template>
            </div>
          </div>
        </template>
      </el-table-column>
      <el-table-column prop="category" :label="$tp('分类')" width="142" show-overflow-tooltip />
      <el-table-column :label="$tp('接入协议')" width="128">
        <template #default="{ row }">{{ $tp(formatProtocol(row.protocolType)) }}</template>
      </el-table-column>
      <el-table-column :label="$tp('默认串口参数')" width="144" show-overflow-tooltip>
        <template #default="{ row }">{{ row.serialParams || '—' }}</template>
      </el-table-column>
      <el-table-column :label="$tp('预置能力')" width="148">
        <template #default="{ row }">
          <el-tooltip v-if="referenceOnly(row)" :content="$tp('预置参考解析模板，接入真机前请核对点位/报文')">
            <span class="pro-status-pill is-amber">{{ $tp('参考模板') }}</span>
          </el-tooltip>
          <span v-else-if="!row.capabilities.length" class="pro-status-pill is-amber">{{ $tp('待配点表') }}</span>
          <div v-for="label in row.capabilities" :key="label" class="library-ready">
            <el-icon><CircleCheckFilled /></el-icon>{{ $tp(label) }}
          </div>
        </template>
      </el-table-column>
      <el-table-column :label="$tp('操作')" width="138" align="right" fixed="right">
        <template #default="{ row }">
          <el-button
            class="pro-btn-soft"
            size="small"
            :loading="cloning === row.id"
            :disabled="!!cloning || loading"
            @click="selectTemplate(row)"
          >{{ isSubScope ? $tp('选用并添加') : $tp('基于模板创建') }}</el-button>
        </template>
      </el-table-column>
      <template #empty>
        <div v-if="failed" role="alert">{{ failed }} <el-button link type="primary" @click="load(page)">{{ $tp('重试') }}</el-button></div>
        <span v-else-if="!loading">{{ $tp('没有符合条件的模板，请调整筛选条件') }}</span>
      </template>
    </el-table>

    <div class="pro-pagination">
      <span class="pro-pagination-total">{{ $tp('共') }} {{ total }} {{ $tp('条') }}</span>
      <el-pagination
        v-model:current-page="page"
        v-model:page-size="pageSize"
        :page-sizes="PLAZA_PAGE_SIZES"
        :total="total"
        :disabled="loading"
        background
        layout="sizes, prev, pager, next"
        @current-change="load"
        @size-change="onPageSizeChange"
      />
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { CircleCheckFilled, Search } from '@element-plus/icons-vue'
import { cloneIotTemplate, cloneSubModelTemplateAndAttach, pageIotTemplates } from '@/api/proIot'
import { PLAZA_PAGE_SIZES, TEMPLATE_PAGE_SIZE, referenceOnly, templateCapabilities, templatePageParams } from '@/utils/iotTemplateLibrary.mjs'
import { formatNodeType, formatProtocol } from '@/utils/proLabels'
import { translatePhrase as tp } from '@/i18n'

const props = defineProps({
  nodeScope: {
    type: String,
    default: 'MAIN'
  },
  parentProductId: {
    type: String,
    default: ''
  },
  compact: {
    type: Boolean,
    default: false
  }
})

const emit = defineEmits(['created', 'attached', 'busy-change'])
const isSubScope = computed(() => String(props.nodeScope || '').toUpperCase() === 'SUB_DEVICE')
const table = ref(null)
const loading = ref(false)
const failed = ref('')
const cloning = ref('')
const items = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(TEMPLATE_PAGE_SIZE)
const categories = ref([])
const protocols = ref([])
const defaults = { keyword: '', category: '', protocolType: '', mappedOnly: false }
const filters = reactive({ ...defaults, source: 'PLAZA' })
function changeSource() {
  items.value = []
  categories.value = []
  protocols.value = []
  total.value = 0
  reset()
}
let timer
let requestId = 0

function cancelPending() {
  clearTimeout(timer)
  requestId++
}

function queueSearch() {
  cancelPending()
  loading.value = true
  timer = setTimeout(load, 250)
}

function reset() {
  Object.assign(filters, defaults)
  void load()
}

function onPageSizeChange() {
  void load(1)
}

async function load(pageNum = 1) {
  cancelPending()
  const current = requestId
  loading.value = true
  failed.value = ''
  page.value = pageNum
  try {
    const { data } = await pageIotTemplates(templatePageParams(filters, pageNum, props.nodeScope, pageSize.value))
    if (current !== requestId) return
    items.value = (data?.rows || []).map(row => ({ ...row, capabilities: templateCapabilities(row) }))
    categories.value = Array.isArray(data?.categories) ? data.categories : []
    protocols.value = Array.isArray(data?.protocols) ? data.protocols : []
    total.value = Number(data?.total || 0)
    await nextTick()
    table.value?.setScrollTop(0)
  } catch (error) {
    if (current !== requestId) return
    failed.value = error?.response?.data?.msg || error?.msg || tp(filters.source === 'PLAZA' ? '开发广场服务暂不可用，请稍后重试' : '本租户模板加载失败')
    items.value = []
    total.value = 0
  } finally {
    if (current === requestId) loading.value = false
  }
}

async function selectTemplate(row) {
  if (cloning.value || loading.value) return
  if (isSubScope.value && !props.parentProductId) {
    ElMessage.warning(tp('请先打开具体主设备模型再添加子设备'))
    return
  }
  cloning.value = row.id
  emit('busy-change', true)
  try {
    if (isSubScope.value) {
      const { data } = await cloneSubModelTemplateAndAttach(props.parentProductId, row.id)
      ElMessage.success(tp('已从子设备模板库添加并关联子设备模型'))
      emit('attached', data, row)
    } else {
      const { data } = await cloneIotTemplate(row.id)
      ElMessage.success(tp('已从模板克隆创建设备模型'))
      emit('created', data?.id, row)
    }
  } finally {
    cloning.value = ''
    emit('busy-change', false)
  }
}

defineExpose({
  resetAndLoad: reset,
  cancelPending
})
onBeforeUnmount(cancelPending)
</script>

<style scoped>
.library-source {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
}
.library-source .el-radio-group { flex-shrink: 0; }
.library-scope-hint {
  flex: 1;
  font-size: 12px;
  color: #475569;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  padding: 8px 12px;
  line-height: 1.5;
}

.library-filters {
  display: grid;
  grid-template-columns: minmax(170px, 1fr) minmax(140px, 196px) minmax(120px, 160px) auto auto;
}

.library-table { --library-height: clamp(380px, 56vh, 580px); }
.library-panel.is-compact .library-table { --library-height: clamp(340px, 50vh, 520px); }

.library-title {
  min-width: 0;
  width: 100%;
}

.library-reset {
  background: none;
  border: 0;
  color: #1a53e6;
  cursor: pointer;
  padding: 6px 12px;
}

.library-name,
.library-sub {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.library-name {
  display: block;
  width: 100%;
  text-align: left;
  color: #1a53e6;
  cursor: pointer;
  background: none;
  border: 0;
  padding: 0;
  font: inherit;
  font-weight: 500;
}

.library-name:hover { text-decoration: underline; }

.library-sub {
  font-size: 12px;
  color: #64748b;
}

.library-note {
  display: grid;
  gap: 4px;
  background: #f8fafc;
  padding: 12px 24px 12px 52px;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  color: #475569;
  line-height: 1.6;
}

.library-ready {
  display: flex;
  align-items: center;
  gap: 6px;
  color: #127151;
}

@media (max-width: 780px) {
  .library-filters { grid-template-columns: minmax(0, 1fr) minmax(0, 1fr); }
}
</style>
