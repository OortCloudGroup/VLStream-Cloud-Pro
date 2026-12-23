<template>
  <el-drawer
    :model-value="modelValue"
    :title="drawerTitle"
    size="min(680px, 96vw)"
    class="pro-drawer"
    append-to-body
    destroy-on-close
    @update:model-value="val => emit('update:modelValue', val)"
  >
    <div v-loading="loading" class="sub-drawer-body">
      <div class="pro-surface sub-parent-card">
        <div class="sub-parent-head">
          <div>
            <div class="sub-parent-title">
              <strong>{{ ensuredParent.deviceName || resolvedParentId || '-' }}</strong>
              <span v-if="autoEnrolled" class="pro-status-pill is-green">{{ $tp('已自动纳管为主设备') }}</span>
              <span v-if="parentDevice?.protocol" class="pro-status-pill is-blue">{{ parentDevice.protocol }}</span>
            </div>
            <div class="sub-parent-meta">
              <span>{{ $tp('主设备编号') }}：<code>{{ resolvedParentId || '-' }}</code></span>
              <span>{{ $tp('已挂子设备') }}：<strong>{{ subDevices.length }}</strong></span>
            </div>
          </div>
          <div class="sub-parent-actions">
            <el-button class="pro-btn-soft" size="small" @click="loadAll">{{ $tp('刷新') }}</el-button>
            <el-button
              v-if="resolvedParentId"
              type="primary"
              link
              size="small"
              @click="goDetail(resolvedParentId)"
            >
              {{ $tp('主设备详情') }} →
            </el-button>
          </div>
        </div>
      </div>

      <el-alert v-if="errorMsg" :title="errorMsg" type="error" :closable="false" show-icon />

      <!-- Existing Sub-Devices Table -->
      <div class="pro-surface sub-section">
        <div class="sub-section-head">
          <div class="pro-section-title">{{ $tp('下挂子设备清单') }}</div>
          <span class="sub-hint">{{ $tp('主设备离线时，名下子设备将自动联动离线；最多支持 3 级主从级联') }}</span>
        </div>
        <div v-if="!subDevices.length && !loading" class="sub-empty">
          {{ $tp('当前主设备暂未挂载子设备，可在下方直接新建或挂载已有设备') }}
        </div>
        <el-table v-else :data="subDevices" class="pro-table" size="small">
          <el-table-column :label="$tp('子设备名称 / 编号')" min-width="170">
            <template #default="{ row }">
              <div class="pro-two-line">
                <strong>{{ row.deviceName }}</strong>
                <span class="pro-sub-text">{{ row.deviceId }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column :label="$tp('节点类型')" width="110">
            <template #default="{ row }">
              <span class="pro-status-pill is-blue">{{ $tp(formatNodeType(row.nodeType)) }}</span>
            </template>
          </el-table-column>
          <el-table-column :label="$tp('在线状态')" width="90">
            <template #default="{ row }">
              <span class="pro-status-pill" :class="row.onlineStatus === 'ONLINE' ? 'is-green' : 'is-gray'">
                {{ $tp(formatOnlineStatus(row.onlineStatus)) }}
              </span>
            </template>
          </el-table-column>
          <el-table-column :label="$tp('操作')" width="220" align="right">
            <template #default="{ row }">
              <el-button link type="primary" size="small" @click="openControl(row.deviceId)">{{ $tp('实时控制') }}</el-button>
              <el-button link type="primary" size="small" @click="goDetail(row.deviceId)">{{ $tp('详情') }}</el-button>
              <el-button link type="warning" size="small" @click="handleDetach(row)">{{ $tp('解绑') }}</el-button>
              <el-button link type="danger" size="small" @click="handleDelete(row)">{{ $tp('删除') }}</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>

      <!-- Mount / Create Form -->
      <div class="pro-surface sub-section">
        <div class="sub-section-head">
          <div class="pro-section-title">{{ $tp('挂载子设备') }}</div>
          <div class="pro-pill-group">
            <button
              type="button"
              class="pro-pill-item"
              :class="{ 'is-active': mountMode === 'create' }"
              @click="mountMode = 'create'"
            >
              {{ $tp('新建并挂载') }}
            </button>
            <span class="pro-pill-divider" />
            <button
              type="button"
              class="pro-pill-item"
              :class="{ 'is-active': mountMode === 'attach' }"
              @click="mountMode = 'attach'"
            >
              {{ $tp('挂载已有设备') }}
            </button>
          </div>
        </div>

        <el-form v-if="mountMode === 'create'" label-width="105px" size="default">
          <el-alert
            v-if="!orderedModels.some(m => m.isPreferred)"
            type="warning"
            show-icon
            :closable="false"
            style="margin-bottom: 12px"
            :title="$tp('当前主设备模型尚未在「挂载子设备」蓝图中关联任何子设备模型，保存挂载将被服务端校验拦截，请先到设备模型编辑页添加子设备模型。')"
          />
          <el-form-item :label="$tp('设备模型')" required>
            <el-select v-model="createForm.productId" filterable style="width: 100%" :placeholder="$tp('请选择子设备所属模型')">
              <el-option
                v-for="m in orderedModels"
                :key="m.id"
                :label="`${m.isPreferred ? '★ [' + tp('蓝图已关联') + '] ' : ''}${m.name} (${tp(formatNodeType(m.nodeType))})`"
                :value="m.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item :label="$tp('子设备名称')" required>
            <el-input v-model.trim="createForm.deviceName" :placeholder="$tp('例如：大门温湿度传感器 / 报警继电器')" />
          </el-form-item>
          <el-form-item :label="$tp('子设备编号')">
            <el-input v-model.trim="createForm.deviceId" :placeholder="$tp('可选，留空自动生成全局唯一编号')" />
          </el-form-item>
          <el-form-item :label="$tp('安装位置')">
            <el-input v-model.trim="createForm.address" :placeholder="$tp('可选，用于语义布点与定位')" />
          </el-form-item>
          <el-form-item>
            <el-button
              class="pro-btn-primary"
              :loading="submitting"
              :disabled="!resolvedParentId || !createForm.productId || !createForm.deviceName"
              @click="submitCreateChild"
            >
              {{ $tp('确认新建并挂载') }}
            </el-button>
          </el-form-item>
        </el-form>

        <el-form v-else label-width="105px" size="default">
          <el-form-item :label="$tp('选择已有设备')" required>
            <el-select v-model="attachTargetId" filterable style="width: 100%" :placeholder="$tp('搜索平台内已有设备并挂载到当前主设备下')">
              <el-option
                v-for="cand in attachCandidates"
                :key="cand.deviceId"
                :label="`${cand.deviceName} (${cand.deviceId})${cand.parentGatewayDeviceId ? ' · ' + tp('当前父设备') + ': ' + cand.parentGatewayDeviceId : ''}`"
                :value="cand.deviceId"
              />
            </el-select>
          </el-form-item>
          <el-form-item>
            <el-button
              class="pro-btn-primary"
              :loading="submitting"
              :disabled="!resolvedParentId || !attachTargetId"
              @click="submitAttachExisting"
            >
              {{ $tp('确认挂载') }}
            </el-button>
          </el-form-item>
        </el-form>
      </div>
    </div>

    <IotDeviceControlDrawer
      v-model="controlDrawer.visible"
      :device-id="controlDrawer.deviceId"
      @updated="loadAll"
    />
  </el-drawer>
</template>

<script setup>
import '@/assets/style/pro-design.scss'
import { computed, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  attachIotSubDevice,
  deleteIotDevice,
  detachIotSubDevice,
  ensureIotCameraDevice,
  getIotSubDevices,
  listIotDevices,
  listIotProducts,
  registerIotDevice
} from '@/api/proIot'
import { formatNodeType, formatOnlineStatus } from '@/utils/proLabels'
import { invalidateSubDeviceIndex } from '@/utils/subDeviceIndexStore'
import { translatePhrase as tp } from '@/i18n'
import IotDeviceControlDrawer from './IotDeviceControlDrawer.vue'

defineOptions({ name: 'SubDeviceManagerDrawer' })

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  parentDevice: { type: Object, default: () => ({}) },
  excludeVideoCandidates: { type: Boolean, default: false },
  preferredProductIds: { type: Array, default: () => [] }
})

const emit = defineEmits(['update:modelValue', 'changed'])

const router = useRouter()
const loading = ref(false)
const submitting = ref(false)
const errorMsg = ref('')
const autoEnrolled = ref(false)
const ensuredParent = ref({})
const resolvedParentId = ref('')
const subDevices = ref([])
const allModels = ref([])
const allDevices = ref([])
const mountMode = ref('create')
const attachTargetId = ref('')
const createForm = reactive({
  productId: '',
  deviceName: '',
  deviceId: '',
  address: ''
})
const controlDrawer = reactive({
  visible: false,
  deviceId: ''
})

const drawerTitle = computed(() => {
  const name = ensuredParent.value?.deviceName || props.parentDevice?.deviceName || resolvedParentId.value || ''
  return name ? `${tp('管理子设备')} · ${name}` : tp('管理子设备')
})

const orderedModels = computed(() => {
  const prefSet = new Set((props.preferredProductIds || []).filter(Boolean))
  const list = allModels.value
    .filter(m => {
      if (m.nodeType !== 'SUB_DEVICE') return false
      if (!props.excludeVideoCandidates || prefSet.has(m.id)) return true
      if (String(m.productKey || '').startsWith('VLS-AI-IPC')) return false
      const proto = String(m.protocolType || '').toUpperCase()
      if (['GB28181', 'RTSP', 'ONVIF', 'ISUP', 'EHOME'].includes(proto)) return false
      try {
        const traits = Array.isArray(m.traitCodes) ? m.traitCodes : JSON.parse(String(m.traitCodesJson || '[]'))
        if (Array.isArray(traits) && traits.includes('video_stream')) return false
      } catch { /* ignore */ }
      return true
    })
    .map(m => ({ ...m, isPreferred: prefSet.has(m.id) }))
  list.sort((a, b) => {
    if (a.isPreferred !== b.isPreferred) return a.isPreferred ? -1 : 1
    const aSub = a.nodeType === 'SUB_DEVICE' ? 0 : 1
    const bSub = b.nodeType === 'SUB_DEVICE' ? 0 : 1
    return aSub - bSub
  })
  return list
})

const attachCandidates = computed(() => {
  const currentChildIds = new Set(subDevices.value.map(d => d.deviceId))
  const videoProductIds = new Set(
    allModels.value
      .filter(isVideoProduct)
      .map(m => m.id)
      .filter(Boolean)
  )
  return allDevices.value.filter(d => {
    if (!d?.deviceId || d.deviceId === resolvedParentId.value || currentChildIds.has(d.deviceId)) {
      return false
    }
    if (!props.excludeVideoCandidates) return true
    if (d.productId && videoProductIds.has(d.productId)) return false
    if (String(d.productKey || '').startsWith('VLS-AI-IPC')) return false
    try {
      const ref = typeof d.externalAdapterRefJson === 'string' && d.externalAdapterRefJson
        ? JSON.parse(d.externalAdapterRefJson)
        : (d.externalAdapterRef || {})
      if (ref?.wvpProtocol) return false
    } catch { /* ignore malformed ref json */ }
    return true
  })
})

function isVideoProduct(prod) {
  if (!prod) return false
  const proto = String(prod.protocolType || '').toUpperCase()
  if (['GB28181', 'RTSP', 'ONVIF', 'ISUP', 'EHOME'].includes(proto)) return true
  if (String(prod.productKey || '').startsWith('VLS-AI-IPC')) return true
  try {
    const traits = Array.isArray(prod.traitCodes)
      ? prod.traitCodes
      : JSON.parse(String(prod.traitCodesJson || '[]'))
    if (Array.isArray(traits) && traits.includes('video_stream')) return true
  } catch { /* ignore malformed traits */ }
  return false
}

watch(
  () => [props.modelValue, props.parentDevice?.deviceId, props.parentDevice?.protocol, props.parentDevice?.rowId],
  ([open]) => {
    if (open && props.parentDevice?.deviceId) {
      void initAndLoad()
    }
  },
  { immediate: true }
)

async function initAndLoad() {
  loading.value = true
  errorMsg.value = ''
  autoEnrolled.value = false
  try {
    let parentId = String(props.parentDevice?.deviceId || '').trim()
    if (!parentId) return
    if (!props.parentDevice?.ensured && props.parentDevice?.protocol) {
      const { data } = await ensureIotCameraDevice({
        deviceId: parentId,
        deviceName: props.parentDevice.deviceName || parentId,
        protocol: props.parentDevice.protocol,
        wvpRowId: props.parentDevice.rowId != null ? String(props.parentDevice.rowId) : undefined,
        streamUrl: props.parentDevice.streamUrl || undefined
      })
      ensuredParent.value = data || { deviceId: parentId, deviceName: props.parentDevice.deviceName }
      parentId = ensuredParent.value.deviceId || parentId
      autoEnrolled.value = true
    } else {
      ensuredParent.value = { ...props.parentDevice }
    }
    resolvedParentId.value = parentId
    await loadAll()
  } catch (err) {
    errorMsg.value = err?.response?.data?.msg || err?.message || tp('初始化主设备失败')
  } finally {
    loading.value = false
  }
}

async function loadAll() {
  if (!resolvedParentId.value) return
  loading.value = true
  errorMsg.value = ''
  try {
    const [subRes, prodRes, devRes] = await Promise.all([
      getIotSubDevices(resolvedParentId.value),
      listIotProducts(),
      listIotDevices()
    ])
    subDevices.value = Array.isArray(subRes?.data) ? subRes.data : []
    allModels.value = (Array.isArray(prodRes?.data) ? prodRes.data : []).map(item => item?.product || item).filter(Boolean)
    allDevices.value = Array.isArray(devRes?.data) ? devRes.data : []
    if (!createForm.productId && orderedModels.value.length) {
      createForm.productId = orderedModels.value[0].id
    }
  } catch (err) {
    errorMsg.value = err?.response?.data?.msg || err?.message || tp('加载子设备列表失败')
  } finally {
    loading.value = false
  }
}

async function submitCreateChild() {
  if (!createForm.productId || !createForm.deviceName) return
  submitting.value = true
  try {
    await registerIotDevice({
      productId: createForm.productId,
      nodeType: 'SUB_DEVICE',
      deviceName: createForm.deviceName,
      deviceId: createForm.deviceId || undefined,
      address: createForm.address || undefined,
      parentGatewayDeviceId: resolvedParentId.value
    })
    ElMessage.success(tp('子设备已创建并挂载'))
    invalidateSubDeviceIndex()
    createForm.deviceName = ''
    createForm.deviceId = ''
    createForm.address = ''
    await loadAll()
    emit('changed', resolvedParentId.value)
  } finally {
    submitting.value = false
  }
}

async function submitAttachExisting() {
  if (!attachTargetId.value) return
  submitting.value = true
  try {
    await attachIotSubDevice(resolvedParentId.value, attachTargetId.value)
    invalidateSubDeviceIndex()
    ElMessage.success(tp('设备挂载成功'))
    attachTargetId.value = ''
    await loadAll()
    emit('changed', resolvedParentId.value)
  } finally {
    submitting.value = false
  }
}

async function handleDetach(row) {
  await ElMessageBox.confirm(
    `${tp('确认解绑子设备')}「${row.deviceName || row.deviceId}」${tp('吗？解绑后设备将保留在“其他设备”列表中。')}`,
    tp('解绑确认'),
    { type: 'warning' }
  )
  await detachIotSubDevice(row.deviceId)
  invalidateSubDeviceIndex()
  ElMessage.success(tp('已解绑子设备'))
  await loadAll()
  emit('changed', resolvedParentId.value)
}

async function handleDelete(row) {
  await ElMessageBox.confirm(
    `${tp('确认删除子设备')}「${row.deviceName || row.deviceId}」${tp('吗？')}`,
    tp('删除确认'),
    { type: 'warning' }
  )
  await deleteIotDevice(row.deviceId)
  invalidateSubDeviceIndex()
  ElMessage.success(tp('子设备已删除'))
  await loadAll()
  emit('changed', resolvedParentId.value)
}

function openControl(devId) {
  controlDrawer.deviceId = devId
  controlDrawer.visible = true
}

function goDetail(devId) {
  emit('update:modelValue', false)
  router.push(`/iot-devices/${encodeURIComponent(devId)}`)
}
</script>

<style scoped lang="scss">
.sub-drawer-body {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.sub-parent-card,
.sub-section {
  padding: 16px;
}

.sub-parent-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.sub-parent-title {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 15px;
  color: #1f2329;
}

.sub-parent-meta {
  margin-top: 8px;
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  font-size: 12.5px;
  color: #646a73;

  code {
    background: #f2f3f5;
    padding: 2px 6px;
    border-radius: 5px;
    color: #1f2329;
  }
}

.sub-parent-actions {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

.sub-section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 12px;
}

.sub-hint {
  font-size: 12px;
  color: #8f959e;
}

.sub-empty {
  text-align: center;
  color: #8f959e;
  font-size: 13px;
  padding: 18px 0;
}

.pro-pill-item.is-active {
  background: #ffffff;
  color: #165dff;
  font-weight: 600;
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.08);
}
</style>
