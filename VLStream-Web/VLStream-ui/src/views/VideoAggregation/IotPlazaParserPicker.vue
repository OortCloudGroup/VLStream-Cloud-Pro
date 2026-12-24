<template>
  <section class="parser-picker" :class="{ 'is-embedded': embedded }">
    <div class="picker-tools">
      <el-input
        v-model="keyword"
        clearable
        :placeholder="$tp(pointProtocol ? '搜索点表名称、编码、厂商或来源' : '搜索解析器名称、编码或厂商')"
        @keyup.enter.prevent="load(1)"
        @clear="load(1)"
      />
      <el-select v-if="!pointProtocol" v-model="protocol" clearable :placeholder="$tp('全部协议')" @change="load(1)">
        <el-option v-for="item in protocols" :key="item" :value="item" :label="item" />
      </el-select>
      <el-select v-if="!pointProtocol" v-model="codecType" clearable :placeholder="$tp('全部类型')" @change="load(1)">
        <el-option v-for="item in scriptTypes" :key="item" :value="item" :label="item" />
      </el-select>
      <el-select v-model="verifyStatus" :placeholder="$tp('核实状态')" @change="load(1)">
        <el-option value="" :label="$tp('全部')" />
        <el-option v-for="key in statusOptions" :key="key" :value="key" :label="$tp(statuses[key].label)" />
      </el-select>
      <el-button type="primary" plain @click="load(1)">{{ $tp('搜索') }}</el-button>
      <el-button @click="load(page)">{{ $tp('刷新') }}</el-button>
    </div>

    <el-table
      ref="tableRef"
      v-loading="loading"
      :data="rows"
      class="pro-table picker-table"
      height="var(--picker-table-height)"
      :empty-text="error || $tp('未找到解析器')"
    >
      <el-table-column :label="$tp(pointProtocol ? '点表名称' : '解析器名称')" :min-width="pointProtocol ? 240 : 210">
        <template #default="{ row }">
          <div class="pro-two-line picker-cell-stack">
            <span class="pro-primary-text ellipsis" :title="row.name">{{ row.name }}</span>
            <span class="pro-sub-text ellipsis" :title="`${row.code || ''} · v${String(row.version || '').replace(/^v/i, '')}`">
              {{ row.code || '—' }} · v{{ String(row.version || '1.0.0').replace(/^v/i, '') }}
            </span>
          </div>
        </template>
      </el-table-column>
      <el-table-column :label="$tp('分类 / 厂商')" :width="pointProtocol ? 148 : 124">
        <template #default="{ row }">
          <div class="pro-two-line picker-cell-stack">
            <span class="pro-primary-text ellipsis" :title="row.category">{{ row.category || '—' }}</span>
            <span class="pro-sub-text ellipsis" :title="row.vendor">{{ row.vendor || '—' }}</span>
          </div>
        </template>
      </el-table-column>
      <el-table-column :label="$tp('协议来源')" :min-width="pointProtocol ? 240 : 190" show-overflow-tooltip>
        <template #default="{ row }">
          <span class="picker-source-text" :title="row.sourceReference || row.description || ''">{{ row.sourceReference || row.description || '—' }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="protocol" :label="$tp('协议')" :width="pointProtocol ? 116 : 98" show-overflow-tooltip />
      <el-table-column v-if="!pointProtocol" :label="$tp('类型 / 语言')" width="128">
        <template #default="{ row }">
          <div class="pro-two-line picker-cell-stack">
            <span class="pro-primary-text ellipsis">{{ row.codecType }}</span>
            <span class="pro-sub-text ellipsis">{{ row.language || '—' }}</span>
          </div>
        </template>
      </el-table-column>
      <el-table-column v-if="!pointProtocol" :label="$tp('方向')" width="60">
        <template #default="{ row }">{{ $tp({ UP: '上行', DOWN: '下行', BOTH: '双向' }[row.direction] || row.direction) }}</template>
      </el-table-column>
      <el-table-column :label="$tp('核实状态')" :width="pointProtocol ? 92 : 88">
        <template #default="{ row }">
          <el-tag size="small" :type="statuses[row.verifyStatus]?.type || 'info'">{{ $tp(statuses[row.verifyStatus]?.label || '未标注') }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column :label="$tp('操作')" :width="pointProtocol ? 110 : 68" fixed="right" align="right">
        <template #default="{ row }">
          <el-button size="small" type="primary" link :disabled="!!pending" :loading="pending === row.uid" @click="choose(row)">{{ $tp(pointProtocol ? '选用此点表' : '选用') }}</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="pro-pagination picker-pagination">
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
    <div v-if="selectionError" role="alert" class="error">{{ selectionError }}</div>
    <div v-if="selected" role="status" class="selected">{{ $tp('已选用开发广场解析器：') }}{{ selected.name }} ({{ selected.version }})，{{ $tp('可直接点击「确定」保存，或切换「在线编辑」按现场需求微调') }}</div>
  </section>
</template>

<script setup>
import { nextTick, ref, onBeforeUnmount, onMounted } from 'vue'
import { listPlazaParsers, getPlazaParserDetail } from '@/api/proIot'
import { PLAZA_PAGE_SIZES, TEMPLATE_PAGE_SIZE, matchesPlazaKind, plazaCodecFields, scriptTypes } from '@/utils/iotTemplateLibrary.mjs'
import { translatePhrase as tp } from '@/i18n'

const props = defineProps({
  preferThingModelUid: String,
  pointProtocol: String,
  embedded: { type: Boolean, default: false }
})
const statuses = {
  VERIFIED: { label: '已核实', type: 'success' },
  TEMPLATE: { label: '参考模板', type: 'warning' },
  CUSTOM: { label: '自定义', type: 'info' }
}
const statusOptions = Object.keys(statuses).filter(key => !props.pointProtocol || key !== 'CUSTOM')
const tableRef = ref(null)
const verifyStatus = ref('')
const codecType = ref('')
const emit = defineEmits(['select', 'busy'])
const keyword = ref('')
const protocol = ref('')
const protocols = ref([])
const rows = ref([])
const page = ref(1)
const pageSize = ref(TEMPLATE_PAGE_SIZE)
const total = ref(0)
const loading = ref(false)
const error = ref('')
const pending = ref('')
const selected = ref(null)
const selectionError = ref('')
let sequence = 0
let closed = false

function onPageSizeChange() {
  void load(1)
}

async function load(pageNum = 1) {
  const request = ++sequence
  loading.value = true
  error.value = ''
  page.value = pageNum
  try {
    const { data } = await listPlazaParsers({ keyword: keyword.value.trim(), protocol: props.pointProtocol || protocol.value,
      parserKind: props.pointProtocol ? 'POINT_MAP' : 'SCRIPT', verifyStatus: verifyStatus.value || undefined,
      codecType: codecType.value || undefined,
      preferThingModelUid: props.preferThingModelUid || undefined, pageNum, pageSize: pageSize.value })
    if (request !== sequence) return
    rows.value = data.rows.filter(row => matchesPlazaKind(row.codecType, props.pointProtocol))
    total.value = Number(data.total)
    protocols.value = data.protocols || []
    await nextTick()
    tableRef.value?.setScrollTop(0)
  } catch (failure) {
    if (request !== sequence) return
    rows.value = []
    total.value = 0
    error.value = failure?.msg || tp('开发广场服务暂不可用，请点击刷新重试')
  } finally {
    if (request === sequence) loading.value = false
  }
}

async function choose(row) {
  if (pending.value) return
  pending.value = row.uid
  emit('busy', true)
  selectionError.value = ''
  try {
    const { data } = await getPlazaParserDetail(row.uid)
    if (closed) return
    if (!matchesPlazaKind(data.codecType, props.pointProtocol)) {
      selectionError.value = tp('解析器类型不匹配，请刷新后重试')
      return
    }
    if (props.pointProtocol) return emit('select', data)
    emit('select', plazaCodecFields(data), data.verifyStatus)
    selected.value = data
  } catch (failure) {
    selectionError.value = failure?.response?.data?.msg || failure?.msg || tp('解析器加载失败，未修改当前表单')
  } finally {
    pending.value = ''
    if (!closed) emit('busy', false)
  }
}

onMounted(() => load())
onBeforeUnmount(() => {
  closed = true
  sequence++
  emit('busy', false)
})
</script>

<style scoped>
.parser-picker {
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  padding: 14px;
  margin-bottom: 0;
  width: 100%;
  box-sizing: border-box;
  --picker-table-height: clamp(360px, 56vh, 560px);
}
.parser-picker.is-embedded {
  --picker-table-height: clamp(300px, 44vh, 460px);
}
.picker-tools {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}
.picker-tools .el-input { flex: 1 1 240px; min-width: 200px; }
.picker-tools .el-select { width: 136px; }
.picker-tools .el-select:nth-child(3) { width: 164px; }
.picker-tools .el-button { margin: 0; }
.picker-table {
  width: 100%;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
}
.picker-cell-stack {
  min-width: 0;
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.picker-source-text {
  color: #475569;
  font-size: 13px;
}
.ellipsis {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.picker-pagination {
  margin-top: 10px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
}
.selected, .error { margin-top: 8px; font-size: 12px; line-height: 1.6; color: #1856ab; overflow-wrap: anywhere; }
.error { color: #b42318; }
</style>
