<template>
  <el-dialog
    v-model="visible"
    :title="$tp('官方与租户物模型库')"
    width="1100px"
    class="pro-dialog"
    align-center
    append-to-body
    destroy-on-close
    :close-on-click-modal="false"
    :close-on-press-escape="!cloning"
    :show-close="!cloning"
    @close="cancelPending"
  >
    <div class="pro-toolbar library-filters">
      <el-input
        v-model="filters.keyword"
        clearable
        :prefix-icon="Search"
        :placeholder="$tp('搜索模板名称、品牌或型号')"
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
            <span v-if="row.endpointCount">{{ $tp('创建后请编辑网关，填写实际地址并绑定设备。网关默认停止，需手动启用。') }}</span>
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
              {{ $tp(row.tenantId === '000000' && !row.sourceTemplateId ? '官方' : '租户') }} · {{ $tp(formatNodeType(row.nodeType)) }}
              <template v-if="row.vendor"> · {{ row.vendor }}</template>
            </div>
          </div>
        </template>
      </el-table-column>
      <el-table-column prop="category" :label="$tp('分类')" width="142" show-overflow-tooltip />
      <el-table-column :label="$tp('接入协议')" width="132">
        <template #default="{ row }">{{ $tp(formatProtocol(row.protocolType)) }}</template>
      </el-table-column>
      <el-table-column :label="$tp('默认串口参数')" width="148" show-overflow-tooltip>
        <template #default="{ row }">{{ row.serialParams || '—' }}</template>
      </el-table-column>
      <el-table-column :label="$tp('预置能力')" width="151">
        <template #default="{ row }">
          <span v-if="!row.capabilities.length" class="pro-status-pill is-amber">{{ $tp('待配点表') }}</span>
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
            @click="clone(row)"
          >{{ $tp('基于模板创建') }}</el-button>
        </template>
      </el-table-column>
      <template #empty>
        <el-button v-if="failed" link type="primary" @click="load(page)">{{ $tp('加载失败，点击重试') }}</el-button>
        <span v-else-if="!loading">{{ $tp('没有符合条件的模板，请调整筛选条件') }}</span>
      </template>
    </el-table>
    <div class="pro-pagination">
      <span class="pro-pagination-total">{{ $tp('共') }} {{ total }} {{ $tp('条') }}</span>
      <el-pagination
        :current-page="page"
        :page-size="TEMPLATE_PAGE_SIZE"
        :total="total"
        :disabled="loading"
        background
        layout="prev, pager, next"
        @current-change="load"
      />
    </div>
  </el-dialog>
</template>

<script setup>
import { nextTick, onBeforeUnmount, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { CircleCheckFilled, Search } from '@element-plus/icons-vue'
import { cloneIotTemplate, pageIotTemplates } from '@/api/proIot'
import { TEMPLATE_PAGE_SIZE, templateCapabilities, templatePageParams } from '@/utils/iotTemplateLibrary.mjs'
import { formatNodeType, formatProtocol } from '@/utils/proLabels'
import { translatePhrase as tp } from '@/i18n'

const emit = defineEmits(['created'])
const visible = ref(false)
const table = ref(null)
const loading = ref(false)
const failed = ref(false)
const cloning = ref('')
const items = ref([])
const total = ref(0)
const page = ref(1)
const categories = ref([])
const protocols = ref([])
const defaults = { keyword: '', category: '', protocolType: '', mappedOnly: false }
const filters = reactive({ ...defaults })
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

async function load(pageNum = 1) {
  cancelPending()
  const current = requestId
  loading.value = true
  failed.value = false
  try {
    const { data } = await pageIotTemplates(templatePageParams(filters, pageNum))
    if (current !== requestId) return
    items.value = data.rows.map(row => ({ ...row, capabilities: templateCapabilities(row) }))
    categories.value = data.categories
    protocols.value = data.protocols
    total.value = data.total
    page.value = pageNum
    await nextTick()
    table.value?.setScrollTop(0)
  } catch {
    if (current !== requestId) return
    failed.value = true
    items.value = []
    total.value = 0
  } finally {
    if (current === requestId) loading.value = false
  }
}

async function clone(row) {
  if (cloning.value || loading.value) return
  cloning.value = row.id
  try {
    const { data } = await cloneIotTemplate(row.id)
    ElMessage.success(tp('已从模板克隆创建设备模型'))
    visible.value = false
    emit('created', data?.id, row)
  } finally {
    cloning.value = ''
  }
}

defineExpose({
  open() {
    visible.value = true
    reset()
  }
})
onBeforeUnmount(cancelPending)
</script>

<style scoped>
.library-filters {
  display: grid;
  grid-template-columns: minmax(170px, 1fr) minmax(140px, 200px) minmax(120px, 168px) auto auto;
}

.library-table { --library-height: min(476px, 64vh); }
@media (min-height: 860px) {
  .library-table { --library-height: 584px; }
}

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
