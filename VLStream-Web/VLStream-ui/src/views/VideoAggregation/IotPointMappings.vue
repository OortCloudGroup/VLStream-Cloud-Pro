<template>
  <section class="point-mapping">
    <div class="pro-toolbar">
      <div class="pro-section-title">
        {{ $tp(snmp ? 'OID 映射' : '寄存器与开关映射') }}
        <span v-if="points">({{ points.length }}/256)</span>
      </div>
      <div class="pro-toolbar-right">
        <el-button link type="primary" @click="toggleMode">{{ jsonMode ? $tp('切换到表格') : $tp('编辑 JSON') }}</el-button>
        <el-button v-if="!jsonMode" class="pro-btn-soft" :disabled="points?.length >= 256" @click="editPoint()">
          <el-icon><Plus /></el-icon>{{ $tp('添加点位') }}
        </el-button>
      </div>
    </div>
    <el-input
      v-if="jsonMode"
      :model-value="modelValue"
      type="textarea"
      :rows="8"
      spellcheck="false"
      @update:model-value="emit('update:modelValue', $event)"
    />
    <el-table v-else :data="points" max-height="var(--point-table-height)" class="pro-table">
      <el-table-column :label="$tp('物模型属性')" min-width="150" show-overflow-tooltip>
        <template #default="{ row }">
          <div class="pro-two-line">
            <span class="pro-primary-text">{{ property(row)?.name || $tp('未定义') }}</span>
            <span class="pro-sub-text">{{ row.identifier }}</span>
          </div>
        </template>
      </el-table-column>
      <el-table-column :label="snmp ? 'OID' : $tp('功能码 / 地址')" min-width="214" show-overflow-tooltip>
        <template #default="{ row }">
          <span v-if="snmp">{{ row.oid }}</span>
          <span v-else>FC0{{ row.functionCode ?? 3 }} · {{ row.address }}{{ row.bit != null ? ' · bit ' + row.bit : '' }}</span>
        </template>
      </el-table-column>
      <el-table-column :label="$tp('数据类型')" width="110">
        <template #default="{ row }">
          {{ dataType(row) }}
          <div v-if="!snmp && row.byteOrder" class="point-sub">{{ row.byteOrder }}</div>
        </template>
      </el-table-column>
      <el-table-column :label="$tp('换算 / 映射')" min-width="122">
        <template #default="{ row }">
          <span v-if="row.enumMap">{{ $tp('枚举映射') }} ({{ Object.keys(row.enumMap).length }})</span>
          <span v-else-if="isFlag(row)">—</span>
          <span v-else>× {{ row.scale ?? 1 }} {{ row.offset < 0 ? '−' : '+' }} {{ Math.abs(row.offset ?? 0) }}</span>
          <div v-if="row.writeFunctionCode" class="point-sub">{{ $tp('允许写入') }} FC{{ row.writeFunctionCode }}</div>
        </template>
      </el-table-column>
      <el-table-column :label="$tp('操作')" width="112" align="right">
        <template #default="{ $index }">
          <el-button link type="primary" @click="editPoint($index)">{{ $tp('编辑') }}</el-button>
          <el-button link type="danger" @click="removePoint($index)">{{ $tp('移除') }}</el-button>
        </template>
      </el-table-column>
      <template #empty>{{ $tp('请根据设备协议手册添加点位，或粘贴 JSON 点表') }}</template>
    </el-table>

    <el-dialog v-model="visible" :title="$tp(snmp ? '配置 OID' : '配置 Modbus 点位')" append-to-body align-center class="pro-dialog" width="660px" :close-on-click-modal="false">
      <el-form label-width="104px">
        <el-form-item :label="$tp('物模型属性')" required>
          <el-select v-model="point.identifier" filterable :placeholder="$tp('请选择主表中的属性')" @change="changeProperty">
            <el-option v-for="p in properties" :key="p.identifier" :value="p.identifier" :label="`${p.name} (${p.identifier}) · ${p.dataType}`" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="snmp" label="OID" required>
          <el-input v-model.trim="point.oid" :placeholder="$tp('请输入包含实例后缀的数字 OID')" />
        </el-form-item>
        <div class="point-grid">
          <template v-if="!snmp">
            <el-form-item :label="$tp('读取功能码')">
              <el-select v-model="point.functionCode" @change="changeFunction">
                <el-option v-for="(name, code) in READ_FUNCTIONS" :key="code" :value="Number(code)" :label="`FC0${code} · ${$tp(name)}`" />
              </el-select>
            </el-form-item>
            <el-form-item :label="$tp('起始地址')" required>
              <el-input-number v-model="point.address" :min="0" :max="65535" :controls="false" :placeholder="$tp('从 0 起算')" />
            </el-form-item>
          </template>
          <el-form-item :label="$tp('数据类型')">
            <el-select v-model="point.dataType" :disabled="point.functionCode <= 2" @change="changeType">
              <el-option v-for="type in snmp ? SNMP_TYPES : MODBUS_TYPES" :key="type" :label="type" :value="type" />
            </el-select>
          </el-form-item>
          <template v-if="!snmp && point.functionCode > 2">
            <el-form-item :label="$tp('字节序')">
              <el-select v-model="point.byteOrder">
                <el-option v-for="order in BYTE_ORDERS" :key="order" :label="order" :value="order" />
              </el-select>
            </el-form-item>
            <el-form-item v-if="point.dataType !== 'FLOAT32'" :label="$tp('提取位号')">
              <el-input-number v-model="point.bit" :min="0" :max="point.dataType?.endsWith('32') ? 31 : 15" :controls="false" :placeholder="$tp('留空读取完整值')" @change="clearWrite" />
            </el-form-item>
          </template>
          <template v-if="!isFlag(point)">
            <el-form-item :label="$tp('倍率')"><el-input-number v-model="point.scale" :controls="false" /></el-form-item>
            <el-form-item :label="$tp('偏移')"><el-input-number v-model="point.offset" :controls="false" /></el-form-item>
          </template>
          <el-form-item v-if="!snmp" :label="$tp('下行写入')">
            <el-select v-model="point.writeFunctionCode" :disabled="!options.length">
              <el-option :label="$tp('禁止写入')" :value="0" />
              <el-option v-for="fc in options" :key="fc" :label="'FC ' + fc" :value="fc" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item :label="$tp('枚举映射')">
          <el-input v-model="enumJson" type="textarea" :rows="2" :placeholder='$tp("可选，JSON 对象，键为设备原始值，值为物模型属性值")' @input="clearWrite" />
        </el-form-item>
        <p v-if="!snmp" class="point-sub">{{ $tp('仅可读写属性支持显式授权下发。位提取或枚举映射不允许写入。') }}</p>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" @click="applyPoint">{{ $tp('确认点位') }}</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup>
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { BYTE_ORDERS, MODBUS_TYPES, READ_FUNCTIONS, SNMP_TYPES, parsePoints, pointError, writeOptions } from '@/utils/iotGateway.mjs'
import { translatePhrase as tp } from '@/i18n'

const props = defineProps({
  modelValue: { type: String, required: true },
  properties: { type: Array, required: true },
  snmp: Boolean
})
const emit = defineEmits(['update:modelValue'])
const points = computed(() => parsePoints(props.modelValue))
const jsonMode = ref(!points.value)
const point = ref({})
const enumJson = ref('')
const visible = ref(false)
const editIndex = ref(-1)
const property = row => props.properties.find(p => p.identifier === row.identifier)
const options = computed(() => enumJson.value.trim() ? [] : writeOptions(point.value, property(point.value)))
const dataType = row => row.dataType ?? (props.snmp ? 'DOUBLE' : row.functionCode <= 2 ? 'BOOL' : 'UINT16')
const isFlag = row => row.bit != null || ['BOOL', 'STRING', 'ENUM'].includes(dataType(row))

function update(list) {
  emit('update:modelValue', JSON.stringify(list, null, 2))
}

function toggleMode() {
  if (!points.value) return ElMessage.warning(tp('请检查点表 JSON 对象数组格式'))
  update(points.value)
  jsonMode.value = !jsonMode.value
}

function editPoint(index = -1) {
  editIndex.value = index
  const row = points.value[index] || {}
  point.value = {
    ...(props.snmp ? {} : { functionCode: 3, byteOrder: 'ABCD', writeFunctionCode: 0 }),
    scale: 1, offset: 0, ...row, dataType: dataType(row)
  }
  enumJson.value = row.enumMap ? JSON.stringify(row.enumMap) : ''
  delete point.value.enumMap
  visible.value = true
}

function clearWrite() {
  if (!props.snmp) point.value.writeFunctionCode = 0
}

function changeProperty() {
  clearWrite()
  if (props.snmp) point.value.dataType = property(point.value)?.dataType || 'DOUBLE'
}

function changeFunction() {
  point.value.dataType = point.value.functionCode <= 2 ? 'BOOL' : 'UINT16'
  changeType()
}

function changeType() {
  clearWrite()
  delete point.value.bit
}

function removePoint(index) {
  update(points.value.filter((_, i) => i !== index))
}

function applyPoint() {
  const p = { ...point.value }
  if (p.bit == null) delete p.bit
  if (!p.writeFunctionCode) delete p.writeFunctionCode
  if (isFlag(p)) {
    delete p.scale
    delete p.offset
  }
  if (enumJson.value.trim()) {
    try { p.enumMap = JSON.parse(enumJson.value) }
    catch { return ElMessage.warning(tp('请检查枚举映射 JSON 格式')) }
  }
  const error = pointError(p, props.snmp, props.properties)
  if (error) return ElMessage.warning(tp(error))
  const list = [...points.value]
  if (list.some((row, i) => i !== editIndex.value && row.identifier === p.identifier)) {
    return ElMessage.warning(tp('该属性已有映射，请直接编辑'))
  }
  list.splice(editIndex.value < 0 ? list.length : editIndex.value, editIndex.value < 0 ? 0 : 1, p)
  update(list)
  visible.value = false
}
</script>

<style scoped>
.point-mapping { --point-table-height: 264px; border-top: 1px solid #e2e8f0; padding-top: 12px; }
@media (min-height: 880px) {
  .point-mapping { --point-table-height: 374px; }
}
.point-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0 12px; }
.point-sub,
.point-mapping .pro-sub-text { color: #64748b; font-size: 12px; line-height: 1.5; }
.point-grid :deep(.el-input-number) { width: 100%; }
</style>
