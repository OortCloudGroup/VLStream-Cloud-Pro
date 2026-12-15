<template>
  <el-dialog
    :model-value="modelValue"
    :title="$tp('配置设备详情显示字段')"
    width="min(1060px, 94vw)"
    class="pro-dialog detail-view-config-dialog"
    align-center
    append-to-body
    destroy-on-close
    :close-on-click-modal="false"
    @update:model-value="val => emit('update:modelValue', val)"
  >
    <div class="dvc-shell">
      <div class="dvc-notice">
        <span class="dvc-notice-dot" aria-hidden="true" />
        <div class="dvc-notice-text">
          <span>
            {{ $tp('应用后可保存草稿或直接发布。只有发布版本后，已绑定的 VLStream 设备才会显示所选字段。') }}
          </span>
          <span v-if="nonVlstreamProtocolLabel" class="dvc-notice-sub">
            {{ $tp('当前模型协议为 {protocol}，此项展示配置仅在 VLStream 协议设备详情中生效。', { protocol: nonVlstreamProtocolLabel }) }}
          </span>
        </div>
      </div>

      <div class="dvc-grid">
        <!-- Left: Field Pickers -->
        <div class="dvc-picker-pane">
          <!-- Group 1: Base Device Fields -->
          <section class="dvc-group">
            <div class="dvc-group-head">
              <div class="dvc-group-title">
                <span>{{ $tp('设备基础信息') }}</span>
                <span class="pro-status-pill is-blue">{{ draftBaseFields.length }} / {{ baseFieldDefs.length }}</span>
              </div>
              <div class="dvc-group-actions">
                <el-button
                  link
                  type="primary"
                  size="small"
                  :disabled="draftBaseFields.length === baseFieldDefs.length"
                  @click="selectAllBaseFields"
                >
                  {{ $tp('全选') }}
                </el-button>
                <span class="dvc-action-sep" aria-hidden="true" />
                <el-button
                  link
                  type="info"
                  size="small"
                  :disabled="draftBaseFields.length === 0"
                  @click="clearBaseFields"
                >
                  {{ $tp('清空') }}
                </el-button>
              </div>
            </div>

            <el-checkbox-group v-model="draftBaseFields" class="dvc-base-grid">
              <el-checkbox
                v-for="field in baseFieldDefs"
                :key="field.key"
                :value="field.key"
                class="dvc-checkbox"
              >
                <span class="dvc-check-label">{{ $tp(field.label) }}</span>
              </el-checkbox>
            </el-checkbox-group>
          </section>

          <!-- Group 2: TSL Properties -->
          <section class="dvc-group dvc-group--props">
            <div class="dvc-group-head">
              <div class="dvc-group-title">
                <span>{{ $tp('物模型属性') }}</span>
                <span class="pro-status-pill is-green">{{ draftProperties.length }} / {{ tslProperties.length }}</span>
              </div>
              <div class="dvc-group-actions">
                <el-button
                  link
                  type="primary"
                  size="small"
                  :disabled="!tslProperties.length || draftProperties.length === tslProperties.length"
                  @click="selectAllProperties"
                >
                  {{ $tp('全选') }}
                </el-button>
                <span class="dvc-action-sep" aria-hidden="true" />
                <el-button
                  link
                  type="info"
                  size="small"
                  :disabled="draftProperties.length === 0"
                  @click="clearProperties"
                >
                  {{ $tp('清空') }}
                </el-button>
              </div>
            </div>

            <el-checkbox-group
              v-if="tslProperties.length"
              v-model="draftProperties"
              class="dvc-prop-list"
            >
              <el-checkbox
                v-for="prop in tslProperties"
                :key="prop.identifier"
                :value="prop.identifier"
                class="dvc-prop-checkbox"
              >
                <div class="dvc-prop-item">
                  <div class="dvc-prop-main">
                    <span class="dvc-prop-name">{{ prop.name || prop.identifier }}</span>
                    <span v-if="prop.specs?.unit" class="dvc-unit-tag">{{ prop.specs.unit }}</span>
                  </div>
                  <div class="dvc-prop-meta">
                    <code class="dvc-prop-id">{{ prop.identifier }}</code>
                    <span v-if="prop.dataType" class="dvc-prop-type">{{ $tp(formatDataType(prop.dataType)) }}</span>
                  </div>
                </div>
              </el-checkbox>
            </el-checkbox-group>
            <div v-else class="dvc-empty-props">
              {{ $tp('当前主表暂无物模型属性，可先在主表新增属性后再勾选展示。') }}
            </div>
          </section>
        </div>

        <!-- Right: Live Draft Preview -->
        <div class="dvc-preview-pane">
          <div class="dvc-preview-head">
            <div class="dvc-preview-title">
              <span>{{ $tp('草稿即时预览') }}</span>
              <span class="pro-status-pill is-blue">{{ $tp('VLStream 设备详情') }}</span>
            </div>
            <span class="dvc-preview-hint">
              {{ sampleDevice?.deviceId
                ? `${$tp('参考设备')}：${sampleDevice.deviceName || sampleDevice.deviceId}`
                : $tp('无绑定设备时按未上报占位预览') }}
            </span>
          </div>

          <div class="dvc-preview-body">
            <div v-if="previewModel.hasNoConfigurableFields" class="dvc-preview-empty-note">
              {{ $tp('当前未勾选任何基础信息或物模型属性，设备详情将仅保留固定管理操作行。') }}
            </div>

            <el-descriptions :column="2" border size="small" class="dvc-preview-desc">
              <el-descriptions-item
                v-for="item in previewModel.baseItems"
                :key="`base-${item.key}`"
                :label="$tp(item.label)"
                :span="item.span"
              >
                <span v-if="item.isPlaceholder" class="dvc-unreported">{{ $tp('未上报') }}</span>
                <span v-else>{{ item.translateValue ? $tp(item.value) : item.value }}</span>
              </el-descriptions-item>

              <el-descriptions-item
                v-for="prop in previewModel.propertyItems"
                :key="`prop-${prop.identifier}`"
                :span="1"
              >
                <template #label>
                  <div class="dvc-preview-prop-label">
                    <span>{{ prop.label }}</span>
                    <span v-if="prop.unit && prop.missing" class="dvc-preview-unit">({{ prop.unit }})</span>
                  </div>
                </template>
                <div class="dvc-preview-prop-value">
                  <span :class="{ 'dvc-unreported': prop.missing }">{{ prop.text }}</span>
                  <code class="dvc-preview-id">{{ prop.identifier }}</code>
                </div>
              </el-descriptions-item>

              <el-descriptions-item :span="2">
                <template #label>
                  <div class="dvc-fixed-label">
                    <span>{{ $tp('设备管理后台') }}</span>
                    <span class="dvc-fixed-badge">{{ $tp('固定保留') }}</span>
                  </div>
                </template>
                <div class="dvc-fixed-row">
                  <div class="dvc-fixed-ops">
                    <span class="dvc-fixed-status">{{ $tp('管理操作始终保留') }}</span>
                    <span class="dvc-fixed-link">{{ $tp('打开管理后台') }}</span>
                    <span class="dvc-fixed-link">{{ $tp('生成激活码') }}</span>
                    <span class="dvc-fixed-link">{{ $tp('启用 / 停用') }}</span>
                    <span class="dvc-fixed-link is-danger">{{ $tp('吊销') }}</span>
                  </div>
                  <div class="dvc-fixed-note">
                    {{ $tp('通过短期安全会话访问，登录仍使用 IPC 自身账号。') }}
                  </div>
                </div>
              </el-descriptions-item>
            </el-descriptions>
          </div>
        </div>
      </div>
    </div>

    <template #footer>
      <div class="dvc-footer">
        <span class="dvc-footer-summary">
          {{ $tp('已选基础信息 {base} 项 · 物模型属性 {prop} 项（管理行固定保留）', {
            base: draftBaseFields.length,
            prop: draftProperties.length
          }) }}
        </span>
        <div class="dvc-footer-actions">
          <el-button class="pro-btn-cancel" @click="handleCancel">{{ $tp('取消') }}</el-button>
          <el-button class="pro-btn-confirm" @click="handleApply">{{ $tp('应用到草稿') }}</el-button>
        </div>
      </div>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { DETAIL_BASE_FIELDS, resolveDeviceDetailView } from '@/utils/deviceDetailView.mjs'
import { getIotDeviceShadow } from '@/api/proIot'
import { formatDataType, formatProtocol } from '@/utils/proLabels'
import { translatePhrase as tp } from '@/i18n'
import {
  buildDetailPreviewModel,
  normalizeBaseFieldKeys,
  resolveBaseFieldDefs,
  resolveEffectiveDetailSelection
} from './deviceModelViewConfig.mjs'

defineOptions({ name: 'DeviceDetailViewConfigDialog' })

const props = defineProps({
  modelValue: {
    type: Boolean,
    default: false
  },
  tsl: {
    type: Object,
    default: () => ({ properties: [], events: [], services: [] })
  },
  product: {
    type: Object,
    default: () => ({})
  },
  sampleDevice: {
    type: Object,
    default: null
  }
})

const emit = defineEmits(['update:modelValue', 'apply'])

const baseFieldDefs = computed(() => resolveBaseFieldDefs(DETAIL_BASE_FIELDS))
const tslProperties = computed(() =>
  (Array.isArray(props.tsl?.properties) ? props.tsl.properties : [])
    .filter(prop => String(prop?.identifier || '').trim())
)

const draftBaseFields = ref([])
const draftProperties = ref([])

const nonVlstreamProtocolLabel = computed(() => {
  const proto = String(props.product?.protocolType || '').trim().toUpperCase()
  if (!proto || proto === 'VLS_MQTT_V3' || proto === 'VLS_MQTT_V2') return ''
  return tp(formatProtocol(proto))
})

const reported = ref({})
watch(() => props.modelValue && props.sampleDevice?.deviceId, async (id, _, onCleanup) => {
  reported.value = {}
  if (!id) return
  let current = true
  onCleanup(() => { current = false })
  const result = await getIotDeviceShadow(id, true).catch(() => null)
  if (current) reported.value = result?.data?.reported || {}
}, { immediate: true })

const previewModel = computed(() => {
  const preview = buildDetailPreviewModel({
    selectedBaseFields: draftBaseFields.value,
    selectedProperties: draftProperties.value,
    baseFieldDefs: baseFieldDefs.value,
    properties: tslProperties.value,
    sampleDevice: props.sampleDevice,
    product: props.product
  })
  const formatted = resolveDeviceDetailView({
    view: { baseFields: draftBaseFields.value, properties: preview.propertyItems.map(item => item.identifier) },
    properties: tslProperties.value, reported: reported.value
  }, { device: props.sampleDevice, translate: tp })
  preview.propertyItems = formatted.properties.map(item => ({ ...item, unit: item.prop?.specs?.unit }))
  return preview
})

function syncDraftFromTsl() {
  const effective = resolveEffectiveDetailSelection(props.tsl, baseFieldDefs.value)
  draftBaseFields.value = [...effective.baseFields]
  draftProperties.value = [...effective.properties]
}

watch(
  () => props.modelValue,
  visible => {
    if (visible) {
      syncDraftFromTsl()
    }
  },
  { immediate: true }
)

function selectAllBaseFields() {
  draftBaseFields.value = baseFieldDefs.value.map(field => field.key)
}

function clearBaseFields() {
  draftBaseFields.value = []
}

function selectAllProperties() {
  draftProperties.value = tslProperties.value.map(prop => prop.identifier)
}

function clearProperties() {
  draftProperties.value = []
}

function handleCancel() {
  emit('update:modelValue', false)
}

function handleApply() {
  const orderedBaseFields = normalizeBaseFieldKeys(draftBaseFields.value, baseFieldDefs.value)
  const selectedPropSet = new Set(draftProperties.value)
  const seenProps = new Set()
  const orderedProperties = []
  for (const prop of tslProperties.value) {
    const id = String(prop.identifier).trim()
    if (!id || seenProps.has(id) || !selectedPropSet.has(id)) continue
    seenProps.add(id)
    orderedProperties.push(id)
  }
  emit('apply', {
    baseFields: orderedBaseFields,
    properties: orderedProperties
  })
  emit('update:modelValue', false)
}
</script>

<style scoped>
.dvc-shell {
  display: flex;
  flex-direction: column;
  gap: 12px;
  max-height: min(68vh, 560px);
  min-height: 0;
}

.dvc-notice {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 10px 12px;
  border-radius: 8px;
  background: #f0f6ff;
  border: 1px solid #dbeafe;
  color: #1e40af;
  font-size: 12px;
  line-height: 1.5;
  flex-shrink: 0;
}

.dvc-notice-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #2468f2;
  margin-top: 5px;
  flex-shrink: 0;
}

.dvc-notice-text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.dvc-notice-sub {
  color: #475569;
}

.dvc-grid {
  display: grid;
  grid-template-columns: minmax(320px, 0.92fr) minmax(420px, 1.08fr);
  gap: 14px;
  min-height: 0;
  flex: 1;
  overflow: hidden;
}

@media (max-width: 960px) {
  .dvc-shell {
    max-height: min(74vh, 620px);
    overflow-y: auto;
  }

  .dvc-grid {
    grid-template-columns: 1fr;
    overflow: visible;
  }
}

.dvc-picker-pane,
.dvc-preview-pane {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-width: 0;
  min-height: 0;
}

.dvc-picker-pane {
  overflow-y: auto;
  padding-right: 2px;
}

.dvc-group {
  background: #f8fafc;
  border: 1px solid #e6edf7;
  border-radius: 8px;
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.dvc-group-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}

.dvc-group-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  font-weight: 600;
  color: #1e293b;
}

.dvc-group-actions {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.dvc-action-sep {
  width: 1px;
  height: 12px;
  background: #cbd5e1;
}

.dvc-base-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 6px 12px;
}

.dvc-checkbox {
  margin-right: 0;
  height: auto;
  min-height: 26px;
}

.dvc-check-label {
  font-size: 13px;
  color: #334155;
}

.dvc-prop-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  max-height: 210px;
  overflow-y: auto;
  padding-right: 4px;
}

.dvc-prop-checkbox {
  margin-right: 0;
  height: auto;
  align-items: flex-start;
  padding: 6px 8px;
  border-radius: 6px;
  background: #ffffff;
  border: 1px solid #e9eff7;
  width: 100%;
  box-sizing: border-box;
}

.dvc-prop-checkbox:hover {
  border-color: #bfd6ff;
}

.dvc-prop-checkbox :deep(.el-checkbox__input) {
  margin-top: 2px;
}

.dvc-prop-checkbox :deep(.el-checkbox__label) {
  flex: 1;
  min-width: 0;
  white-space: normal;
}

.dvc-prop-item {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.dvc-prop-main {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.dvc-prop-name {
  font-size: 13px;
  font-weight: 500;
  color: #1e293b;
  word-break: break-word;
}

.dvc-unit-tag {
  padding: 0 6px;
  border-radius: 4px;
  background: #eef4ff;
  color: #2468f2;
  font-size: 11px;
  line-height: 18px;
}

.dvc-prop-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.dvc-prop-id {
  font-family: Consolas, 'Courier New', monospace;
  font-size: 11px;
  color: #64748b;
  word-break: break-all;
}

.dvc-prop-type {
  font-size: 11px;
  color: #94a3b8;
}

.dvc-empty-props {
  padding: 14px 10px;
  border-radius: 6px;
  background: #ffffff;
  border: 1px dashed #cbd5e1;
  color: #94a3b8;
  font-size: 12px;
  text-align: center;
  line-height: 1.5;
}

.dvc-preview-pane {
  background: #ffffff;
  border: 1px solid #e6edf7;
  border-radius: 8px;
  padding: 12px 14px;
  overflow: hidden;
}

.dvc-preview-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
  flex-shrink: 0;
}

.dvc-preview-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  font-weight: 600;
  color: #1e293b;
}

.dvc-preview-hint {
  font-size: 12px;
  color: #64748b;
}

.dvc-preview-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding-right: 2px;
}

.dvc-preview-empty-note {
  margin-bottom: 10px;
  padding: 8px 10px;
  border-radius: 6px;
  background: #fffbeb;
  border: 1px solid #fde68a;
  color: #92400e;
  font-size: 12px;
  line-height: 1.5;
}

.dvc-preview-desc :deep(.el-descriptions__label) {
  width: 116px;
  background: #f8fafc;
  color: #475569;
  font-weight: 500;
  word-break: break-word;
}

.dvc-preview-desc :deep(.el-descriptions__content) {
  color: #1e293b;
  word-break: break-word;
}

.dvc-preview-prop-label {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  flex-wrap: wrap;
}

.dvc-preview-unit {
  font-size: 11px;
  color: #64748b;
  font-weight: 400;
}

.dvc-preview-prop-value {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.dvc-unreported {
  color: #94a3b8;
  font-style: italic;
}

.dvc-preview-id {
  font-family: Consolas, 'Courier New', monospace;
  font-size: 11px;
  color: #94a3b8;
  background: #f1f5f9;
  padding: 0 5px;
  border-radius: 4px;
}

.dvc-fixed-label {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
}

.dvc-fixed-badge {
  display: inline-block;
  padding: 1px 6px;
  border-radius: 4px;
  background: #e7f8ef;
  color: #16a34a;
  font-size: 11px;
  font-weight: 500;
}

.dvc-fixed-row {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.dvc-fixed-ops {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  font-size: 12px;
}

.dvc-fixed-status {
  color: #059669;
  font-weight: 500;
}

.dvc-fixed-link {
  color: #2468f2;
  opacity: 0.82;
}

.dvc-fixed-link.is-danger {
  color: #e11d48;
}

.dvc-fixed-note {
  font-size: 11px;
  color: #94a3b8;
  line-height: 1.4;
}

.dvc-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.dvc-footer-summary {
  font-size: 12px;
  color: #64748b;
}

.dvc-footer-actions {
  display: inline-flex;
  align-items: center;
  gap: 10px;
}
</style>
