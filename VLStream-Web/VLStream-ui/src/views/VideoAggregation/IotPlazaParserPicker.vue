<template>
  <section class="parser-picker">
    <div class="picker-tools">
      <el-input v-model="keyword" size="small" clearable :placeholder="$tp('搜索解析器名称、编码或厂商')"
        @keyup.enter.prevent="load()" @clear="load()" />
      <el-select v-model="protocol" size="small" clearable :placeholder="$tp('全部协议')" @change="load()">
        <el-option v-for="item in protocols" :key="item" :value="item" :label="item" />
      </el-select>
      <el-button size="small" type="primary" plain @click="load()">{{ $tp('搜索') }}</el-button>
      <el-button size="small" @click="load(page)">{{ $tp('刷新') }}</el-button>
    </div>
    <el-table v-loading="loading" :data="rows" size="small" max-height="196" :empty-text="error || $tp('未找到解析器')">
      <el-table-column :label="$tp('解析器 / 描述')" min-width="180">
        <template #default="{ row }">
          <div class="ellipsis" :title="row.name">{{ row.name }} · v{{ row.version?.replace(/^v/i, '') }}</div>
          <div class="ellipsis muted" :title="row.description">{{ row.description || '—' }}</div>
        </template>
      </el-table-column>
      <el-table-column prop="protocol" :label="$tp('协议')" width="110" show-overflow-tooltip />
      <el-table-column :label="$tp('类型 / 语言')" width="148">
        <template #default="{ row }">{{ row.codecType }}<div class="muted">{{ row.language }}</div></template>
      </el-table-column>
      <el-table-column :label="$tp('方向')" width="68">
        <template #default="{ row }">{{ $tp({ UP: '上行', DOWN: '下行', BOTH: '双向' }[row.direction] || row.direction) }}</template>
      </el-table-column>
      <el-table-column width="78" fixed="right" align="right">
        <template #default="{ row }">
          <el-button size="small" type="primary" link :disabled="!!pending" :loading="pending === row.uid" @click="choose(row)">{{ $tp('选用') }}</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination small :current-page="page" :page-size="10" :total="total" :pager-count="5"
      layout="total, prev, pager, next" @current-change="load" />
    <div v-if="selectionError" role="alert" class="error">{{ selectionError }}</div>
    <div v-if="selected" role="status" class="selected">{{ $tp('已选用开发广场解析器：') }}{{ selected.name }} ({{ selected.version }})，{{ $tp('可直接点击「确定」保存，或切换「在线编辑」按现场需求微调') }}</div>
  </section>
</template>

<script setup>
import { ref, onBeforeUnmount, onMounted } from 'vue'
import { listPlazaParsers, getPlazaParserDetail } from '@/api/proIot'
import { plazaCodecFields } from '@/utils/iotTemplateLibrary.mjs'
import { translatePhrase as tp } from '@/i18n'

const props = defineProps({ preferThingModelUid: String })
const emit = defineEmits(['select', 'busy'])
const keyword = ref('')
const protocol = ref('')
const protocols = ref([])
const rows = ref([])
const page = ref(1)
const total = ref(0)
const loading = ref(false)
const error = ref('')
const pending = ref('')
const selected = ref(null)
const selectionError = ref('')
let sequence = 0
let closed = false

async function load(pageNum = 1) {
  const request = ++sequence
  loading.value = true
  error.value = ''
  page.value = pageNum
  try {
    const { data } = await listPlazaParsers({ keyword: keyword.value.trim(), protocol: protocol.value,
      preferThingModelUid: props.preferThingModelUid || undefined, pageNum, pageSize: 10 })
    if (request !== sequence) return
    rows.value = data.rows
    total.value = Number(data.total)
    protocols.value = data.protocols || []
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
    emit('select', plazaCodecFields(data))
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
.parser-picker { background: #f8fafc; border: 1px solid #e2e8f0; border-radius: 8px; padding: 12px; margin-bottom: 0; }
.picker-tools { display: grid; grid-template-columns: minmax(0, 1fr) minmax(110px, 150px) auto auto; gap: 8px; margin-bottom: 10px; }
.picker-tools .el-button { margin: 0; }
.ellipsis { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.muted { color: #64748b; font-size: 12px; }
.el-pagination { justify-content: flex-end; margin-top: 8px; overflow-x: auto; }
.selected, .error { margin-top: 8px; font-size: 12px; line-height: 1.6; color: #1856ab; overflow-wrap: anywhere; }
.error { color: #b42318; }
@media (max-width: 560px) { .picker-tools { grid-template-columns: 1fr 1fr; } }
</style>
