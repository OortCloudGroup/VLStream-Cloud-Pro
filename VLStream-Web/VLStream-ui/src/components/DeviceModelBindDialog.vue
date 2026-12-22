<template>
  <el-dialog
    :model-value="modelValue"
    :title="dialogTitle"
    width="min(620px, 94vw)"
    class="pro-dialog dmb-dialog"
    align-center
    append-to-body
    destroy-on-close
    @update:model-value="val => emit('update:modelValue', val)"
  >
    <div v-loading="loading" class="dmb-body">
      <div class="dmb-device-hint">
        <span>{{ $tp('当前设备') }}：</span>
        <strong>{{ deviceName || deviceId }}</strong>
        <code class="dmb-code">{{ deviceId }}</code>
      </div>

      <el-input
        v-model="keyword"
        clearable
        :prefix-icon="Search"
        :placeholder="$tp('搜索设备模型名称 / ProductKey / 协议')"
      />

      <el-alert
        v-if="loadError"
        :title="loadError"
        type="error"
        :closable="false"
        show-icon
      />

      <div v-if="!loading && !filteredProducts.length" class="dmb-empty">
        {{ $tp('未找到匹配的设备模型，可先前往“设备模型”页面创建。') }}
      </div>

      <div v-else class="dmb-list" role="radiogroup" :aria-label="$tp('选择设备模型')">
        <button
          v-for="item in filteredProducts"
          :key="item.id"
          type="button"
          role="radio"
          :aria-checked="selectedProductId === item.id"
          class="dmb-item"
          :class="{ 'is-selected': selectedProductId === item.id }"
          @click="selectedProductId = item.id"
        >
          <span class="dmb-radio" :class="{ 'is-checked': selectedProductId === item.id }" aria-hidden="true" />
          <div class="dmb-item-main">
            <div class="dmb-item-top">
              <strong class="dmb-item-name">{{ item.name }}</strong>
              <span v-if="item.isRecommended" class="dmb-rec-pill">{{ $tp('推荐') }}</span>
              <span v-if="item.id === currentProductId" class="dmb-cur-pill">{{ $tp('当前') }}</span>
              <span class="pro-status-pill is-blue">{{ $tp(formatNodeType(item.nodeType)) }}</span>
              <span
                class="pro-status-pill"
                :class="item.publishedVersion > 0 ? 'is-green' : 'is-gray'"
              >
                {{ item.publishedVersion > 0 ? `v${item.publishedVersion}` : $tp('草稿') }}
              </span>
            </div>
            <div class="dmb-item-meta">
              <code>{{ item.productKey }}</code>
              <span>· {{ $tp(formatProtocol(item.protocolType)) }}</span>
              <span v-if="item.vendor">· {{ item.vendor }}</span>
            </div>
          </div>
        </button>
      </div>
    </div>

    <template #footer>
      <div class="dmb-footer">
        <el-button class="pro-btn-cancel" @click="emit('update:modelValue', false)">
          {{ $tp('取消') }}
        </el-button>
        <el-button
          class="pro-btn-confirm"
          :loading="saving"
          :disabled="!selectedProductId"
          @click="submitBind"
        >
          {{ currentProductId ? $tp('确认更换') : $tp('确认关联') }}
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Search } from '@element-plus/icons-vue'
import { bindIotDeviceModel, listIotProducts } from '@/api/proIot'
import { formatNodeType, formatProtocol } from '@/utils/proLabels'
import { invalidateSubDeviceIndex } from '@/utils/subDeviceIndexStore'
import { translatePhrase as tp } from '@/i18n'

defineOptions({ name: 'DeviceModelBindDialog' })

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  deviceId: { type: String, default: '' },
  deviceName: { type: String, default: '' },
  currentProductId: { type: String, default: '' },
  preferredProductIds: { type: Array, default: () => [] },
  preferVideo: { type: Boolean, default: false },
  wvpContext: { type: Object, default: null }
})

const emit = defineEmits(['update:modelValue', 'bound'])

const loading = ref(false)
const saving = ref(false)
const loadError = ref('')
const keyword = ref('')
const products = ref([])
const selectedProductId = ref('')

const dialogTitle = computed(() => (props.currentProductId ? tp('更换设备模型') : tp('关联设备模型')))

function isVideoModel(prod) {
  if (!prod) return false
  const proto = String(prod.protocolType || '').toUpperCase()
  if (['GB28181', 'RTSP', 'ONVIF', 'ISUP', 'EHOME'].includes(proto)) return true
  if (String(prod.productKey || '').startsWith('VLS-AI-IPC')) return true
  try {
    const traits = Array.isArray(prod.traitCodes)
      ? prod.traitCodes
      : JSON.parse(String(prod.traitCodesJson || '[]'))
    if (Array.isArray(traits) && traits.includes('video_stream')) return true
  } catch { /* ignore */ }
  return false
}

const decoratedProducts = computed(() => {
  const prefSet = new Set((props.preferredProductIds || []).filter(Boolean))
  return products.value
    .map(prod => ({
      ...prod,
      isRecommended: prefSet.has(prod.id) || (props.preferVideo && isVideoModel(prod))
    }))
    .sort((a, b) => {
      if (a.isRecommended !== b.isRecommended) return a.isRecommended ? -1 : 1
      if ((a.id === props.currentProductId) !== (b.id === props.currentProductId)) {
        return a.id === props.currentProductId ? -1 : 1
      }
      if ((a.publishedVersion > 0) !== (b.publishedVersion > 0)) {
        return a.publishedVersion > 0 ? -1 : 1
      }
      return String(a.name || '').localeCompare(String(b.name || ''))
    })
})

const filteredProducts = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  if (!kw) return decoratedProducts.value
  return decoratedProducts.value.filter(item => {
    const hay = [item.name, item.productKey, item.protocolType, item.vendor, item.description]
      .filter(Boolean)
      .join(' ')
      .toLowerCase()
    return hay.includes(kw)
  })
})

async function loadProducts() {
  loading.value = true
  loadError.value = ''
  try {
    const res = await listIotProducts()
    products.value = (Array.isArray(res?.data) ? res.data : [])
      .map(item => item?.product || item)
      .filter(item => item && item.id && Number(item.isTemplate) !== 1)
    if (props.currentProductId) {
      selectedProductId.value = props.currentProductId
    } else {
      const firstRec = decoratedProducts.value.find(item => item.isRecommended)
      selectedProductId.value = firstRec?.id || decoratedProducts.value[0]?.id || ''
    }
  } catch (err) {
    loadError.value = err?.response?.data?.msg || err?.message || tp('加载设备模型列表失败')
  } finally {
    loading.value = false
  }
}

watch(
  () => props.modelValue,
  visible => {
    if (visible) {
      keyword.value = ''
      void loadProducts()
    }
  },
  { immediate: true }
)

async function submitBind() {
  if (!props.deviceId || !selectedProductId.value || saving.value) return
  saving.value = true
  try {
    const payload = {
      productId: selectedProductId.value,
      deviceName: props.deviceName || props.deviceId,
      ...(props.wvpContext || {})
    }
    const res = await bindIotDeviceModel(props.deviceId, payload)
    invalidateSubDeviceIndex()
    ElMessage.success(props.currentProductId ? tp('设备模型已更换') : tp('已关联设备模型'))
    emit('bound', res?.data || null)
    emit('update:modelValue', false)
  } catch (err) {
    ElMessage.error(err?.response?.data?.msg || err?.message || tp('关联设备模型失败'))
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.dmb-body {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.dmb-device-hint {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  padding: 9px 12px;
  border-radius: 8px;
  background: #f8fafd;
  border: 1px solid #e6edf7;
  font-size: 13px;
  color: #334155;
}

.dmb-code {
  padding: 1px 6px;
  border-radius: 5px;
  background: #eef2f7;
  color: #475569;
  font-family: ui-monospace, SFMono-Regular, Consolas, monospace;
  font-size: 12px;
}

.dmb-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 360px;
  overflow-y: auto;
  padding-right: 2px;
}

.dmb-item {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  width: 100%;
  text-align: left;
  padding: 11px 12px;
  border-radius: 9px;
  border: 1px solid #e6edf7;
  background: #ffffff;
  cursor: pointer;
  transition: border-color 0.15s ease, background-color 0.15s ease;
}

.dmb-item:hover {
  border-color: #bfd6ff;
  background: #f8fbff;
}

.dmb-item.is-selected {
  border-color: #2468f2;
  background: #f0f6ff;
}

.dmb-radio {
  width: 16px;
  height: 16px;
  margin-top: 2px;
  border-radius: 50%;
  border: 1.5px solid #cbd5e1;
  background: #ffffff;
  flex-shrink: 0;
  position: relative;
}

.dmb-radio.is-checked {
  border-color: #2468f2;
}

.dmb-radio.is-checked::after {
  content: '';
  position: absolute;
  inset: 3px;
  border-radius: 50%;
  background: #2468f2;
}

.dmb-item-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.dmb-item-top {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}

.dmb-item-name {
  font-size: 13.5px;
  color: #0f172a;
}

.dmb-rec-pill,
.dmb-cur-pill {
  padding: 0 7px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 600;
  line-height: 18px;
}

.dmb-rec-pill {
  background: #e0ecff;
  color: #1d4ed8;
}

.dmb-cur-pill {
  background: #eaf7f0;
  color: #1f7a4d;
}

.dmb-item-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  font-size: 12px;
  color: #64748b;
}

.dmb-item-meta code {
  font-family: ui-monospace, SFMono-Regular, Consolas, monospace;
  font-size: 11.5px;
  color: #475569;
}

.dmb-empty {
  padding: 28px 16px;
  text-align: center;
  font-size: 13px;
  color: #64748b;
  background: #f8fafc;
  border: 1px dashed #cbd5e1;
  border-radius: 8px;
}

.dmb-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}
</style>
