<template>
  <el-dialog
    v-model="visible"
    :title="$tp('Modbus 单点写入')"
    width="540px"
    class="pro-dialog"
    align-center
    append-to-body
    destroy-on-close
    :close-on-click-modal="false"
    :close-on-press-escape="!busy"
    :show-close="!busy"
  >
    <el-form label-width="100px" @submit.prevent>
      <el-form-item :label="$tp('绑定设备')">{{ gateway.deviceId }}</el-form-item>
      <el-form-item :label="$tp('目标地址')">{{ gateway.host }}:{{ gateway.port }} · Unit {{ gateway.slaveId }}</el-form-item>
      <el-form-item :label="$tp('可写属性')" required>
        <el-select v-model="identifier" :disabled="busy" @change="value = undefined">
          <el-option v-for="p in points" :key="p.identifier" :label="p.identifier + ' · FC' + p.writeFunctionCode + ' · ' + $tp('地址') + ' ' + p.address" :value="p.identifier" />
        </el-select>
      </el-form-item>
      <el-form-item v-if="selected" :label="$tp('目标值')" required>
        <el-radio-group v-if="selected.functionCode === 1" v-model="value" :disabled="busy">
          <el-radio :value="true">{{ $tp('开启') }}</el-radio>
          <el-radio :value="false">{{ $tp('关闭') }}</el-radio>
        </el-radio-group>
        <template v-else>
          <el-input-number v-model="value" :disabled="busy" :controls="false" />
          <span v-if="property?.specs?.unit">&nbsp;{{ property.specs.unit }}</span>
        </template>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button class="pro-btn-cancel" :disabled="busy" @click="visible = false">{{ $tp('取消') }}</el-button>
      <el-button type="danger" :loading="busy" :disabled="!selected || value == null" @click="confirmWrite">
        {{ $tp('核对写入信息') }}
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, ref } from 'vue'
import { v4 as uuid } from 'uuid'
import { ElMessageBox, ElMessage } from 'element-plus'
import { writeIotGateway } from '@/api/proIot'
import { writablePoints } from '@/utils/iotGateway.mjs'
import { translatePhrase as tp } from '@/i18n'

const props = defineProps({ properties: { type: Array, required: true } })
const visible = ref(false)
const busy = ref(false)
const gateway = ref({})
const identifier = ref('')
const value = ref()
const points = computed(() => writablePoints(gateway.value, props.properties))
const selected = computed(() => points.value.find(point => point.identifier === identifier.value))
const property = computed(() => props.properties.find(p => p.identifier === identifier.value))

defineExpose({
  open(row) {
    gateway.value = row
    identifier.value = ''
    value.value = undefined
    visible.value = true
  }
})

async function confirmWrite() {
  const g = gateway.value
  const p = selected.value
  if (!p || busy.value || value.value == null) return
  const target = value.value
  const label = typeof target === 'boolean' ? tp(target ? '开启' : '关闭') : target + (property.value?.specs?.unit || '')
  busy.value = true
  try {
    await ElMessageBox.confirm(
      `${g.deviceId} · ${g.host}:${g.port} · Unit ${g.slaveId} · FC${p.writeFunctionCode} · ${tp('地址')} ${p.address} · ${p.identifier} → ${label}`,
      tp('将直接控制真实设备，确认写入吗？'),
      { type: 'warning', confirmButtonText: tp('确认写入'), cancelButtonText: tp('取消'), confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    busy.value = false
    return
  }
  try {
    const { data } = await writeIotGateway(g.id, {
      revision: g.revision, identifier: p.identifier, value: target, messageId: uuid(), confirmed: true
    })
    if (data?.status === 'ACKED') ElMessage.success(tp('设备已确认写入，请轮询核对实际值'))
    else ElMessage.warning(tp('请先回读确认设备状态，避免重复写入'))
  } catch {
    ElMessage.warning(tp('未确认写入结果，请先回读核实'))
  } finally {
    busy.value = false
    visible.value = false
  }
}
</script>
