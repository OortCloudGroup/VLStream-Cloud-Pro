<template>
  <section class="src-panel">
    <header class="src-top-bar">
      <div class="src-top-left">
        <h3 class="src-heading">Smart 智能事件</h3>
        <div class="src-quota-strip">
          <template v-if="configData">
            <span class="src-quota-pill">修订 v{{ configData.revision ?? 0 }}</span>
            <span class="src-quota-pill is-blue">已启用 {{ enabledCount }}/{{ maxEnabledRules }}</span>
            <span class="src-quota-pill">规则总数 {{ totalRulesCount }}/{{ maxRules }}</span>
            <span class="src-quota-pill" :class="slotsFull ? 'is-amber' : 'is-green'">
              NPU 槽位 {{ usedModelSlots }}/{{ maxModels }}
            </span>
          </template>
          <span v-else class="src-quota-pill">共 {{ allCards.length }} 项预置事件</span>
        </div>
      </div>
      <div class="src-top-actions">
        <button
          type="button"
          class="src-btn-ghost"
          :disabled="loading || !device?.online"
          @click="loadConfig(false)"
        >
          <RefreshCw :size="14" :class="{ 'src-spin': loading }" />
          <span>刷新</span>
        </button>
        <button
          type="button"
          class="src-btn-primary"
          :disabled="!configData || loading || Boolean(togglingType)"
          :title="configData ? `集中查看与管理当前摄像机全部 ${totalRulesCount} 条已配置规则` : '设备上线并读取配置后可管理全部规则'"
          @click="openEditor('')"
        >
          <SlidersHorizontal :size="14" />
          <span>{{ configData ? `全部已配规则 (${totalRulesCount})` : '全部已配规则' }}</span>
        </button>
      </div>
    </header>

    <el-alert
      v-if="configData && slotsFull"
      type="warning"
      :closable="false"
      show-icon
      class="src-slot-alert"
      :title="`NPU 模型槽位已满（${usedModelSlots}/${maxModels}）：新模型规则暂不可同时激活；可继续复用已启用模型包内的共享规则，或启用移动／遮挡／静物等无模型事件。`"
    />

    <!-- Offline / Error / Loading -->
    <div v-if="!device?.online" class="src-state-box">
      <el-alert
        type="info"
        :closable="false"
        show-icon
        title="当前设备离线，无法通过 MQTT 读取或修改 4.11 Smart 事件配置。设备上线后可点击「刷新」重新连接。"
      />
    </div>

    <div v-else-if="loadError" class="src-state-box">
      <el-alert type="warning" :closable="false" show-icon>
        <template #title>
          <div class="src-error-row">
            <span>{{ loadError }}</span>
            <div class="src-error-actions">
              <el-button size="small" type="primary" link :loading="loading" @click="loadConfig(false)">
                重新探测
              </el-button>
              <el-button
                v-if="remoteTunnelReady && !dataOnly"
                size="small"
                type="primary"
                link
                @click="emit('open-remote-management')"
              >
                打开原厂管理后台
              </el-button>
            </div>
          </div>
        </template>
      </el-alert>
    </div>

    <!-- Filter bar + 48-type Card Grid -->
    <div v-else v-loading="loading && !configData" class="src-catalog-body">
      <div class="src-filter-bar">
        <div class="src-cat-tabs" role="tablist" aria-label="场景分类">
          <button
            v-for="cat in SMART_EVENT_CATEGORIES"
            :key="cat.id"
            type="button"
            role="tab"
            :aria-selected="activeCategory === cat.id"
            class="src-cat-tab"
            :class="{ 'is-active': activeCategory === cat.id }"
            @click="activeCategory = cat.id"
          >
            {{ cat.label }} <span class="src-cat-count">{{ categoryCount(cat.id) }}</span>
          </button>
        </div>

        <el-input
          v-model="keyword"
          size="small"
          clearable
          class="src-search"
          placeholder="搜索事件名称或代码"
        >
          <template #prefix><Search :size="14" class="src-search-ico" /></template>
        </el-input>
      </div>

      <div v-if="filteredCards.length" class="src-grid">
        <article
          v-for="card in filteredCards"
          :key="card.id"
          class="src-card"
          :class="`is-${card.tone}`"
        >
          <div class="src-card-head">
            <strong class="src-card-title" :title="card.name">{{ card.name }}</strong>
            <span class="pro-status-pill src-card-pill" :class="statusPillTone(card.tone)">
              {{ card.stateText }}
            </span>
          </div>

          <p class="src-card-sub" :title="cardSummaryText(card)">
            {{ cardSummaryText(card) }}
          </p>

          <div class="src-card-foot">
            <el-button
              v-if="card.rules.length > 1"
              link
              type="primary"
              size="small"
              class="src-multi-link"
              :disabled="!configData || Boolean(togglingType)"
              @click="openEditor(card.id)"
            >
              已启 {{ card.enabledCount }}/{{ card.rules.length }} · 分别管理
            </el-button>
            <el-switch
              v-else
              :model-value="card.checked"
              size="small"
              :loading="togglingType === card.id"
              :disabled="!configData || !card.canQuickToggle || Boolean(togglingType)"
              :title="card.canQuickToggle ? (card.checked ? '停用此规则' : '快速启用此规则') : '请先点击「配置」创建规则'"
              @change="val => quickToggle(card, val)"
            />
            <el-button
              size="small"
              class="src-cfg-btn"
              :disabled="!configData || !card.configurable"
              @click="openEditor(card.id)"
            >
              配置
            </el-button>
          </div>
        </article>
      </div>

      <el-empty v-else-if="!loading" :image-size="60" description="没有匹配的 Smart 事件类型" />
    </div>

    <SmartRuleEditorDialog
      v-model:visible="editorVisible"
      :device="{ ...device, dataOnly }"
      :config-data="configData"
      :device-models="deviceModels"
      :filter-event-type="editorFilterType"
      :remote-tunnel-ready="remoteTunnelReady && !dataOnly"
      @updated="onConfigUpdated"
      @open-remote-management="emit('open-remote-management')"
    />
  </section>
</template>

<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { RefreshCw, Search, SlidersHorizontal } from 'lucide-vue-next'
import { dataOnlyIds } from '@/api/observations'
import { getSmartRuleCapabilities, getSmartRuleConfig, parseSmartRuleError, saveAndReadSmartConfig } from '@/api/smartRules'
import {
  SMART_EVENT_CATEGORIES,
  buildSmartCatalogCards,
  countActiveModels,
  eventMatchesCategory,
  validateAndNormalizeSmartConfig
} from '@/utils/smartRuleProtocol.mjs'
import SmartRuleEditorDialog from './SmartRuleEditorDialog.vue'

const props = defineProps({
  device: { type: Object, default: null },
  deviceModels: { type: Array, default: () => [] },
  remoteTunnelReady: { type: Boolean, default: false },
  active: { type: Boolean, default: true }
})

const emit = defineEmits(['open-remote-management'])

const loading = ref(false)
const loadError = ref('')
const configData = ref(null)
const dataOnly = ref(true)
const activeCategory = ref('all')
const keyword = ref('')
const togglingType = ref('')
const editorVisible = ref(false)
const editorFilterType = ref('')
let requestSeq = 0
let pendingEventType = ''
let pollTimer = null
let silentInFlight = false

const deviceId = computed(() => String(props.device?.deviceId || ''))
const allCards = computed(() => buildSmartCatalogCards(configData.value))
const filteredCards = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  return allCards.value.filter(card => {
    if (!eventMatchesCategory(card, activeCategory.value)) return false
    if (!q) return true
    return card.name.toLowerCase().includes(q) || card.id.toLowerCase().includes(q)
  })
})

const maxRules = computed(() => Number(configData.value?.capabilities?.max_rules || 24))
const maxEnabledRules = computed(() => Number(configData.value?.capabilities?.max_enabled_rules || 8))
const maxModels = computed(() => Number(configData.value?.capabilities?.max_concurrent_models || 2))
const totalRulesCount = computed(() => (Array.isArray(configData.value?.rules) ? configData.value.rules.length : 0))
const enabledCount = computed(() => (Array.isArray(configData.value?.rules) ? configData.value.rules.filter(r => r.enabled).length : 0))
const usedModelSlots = computed(() => countActiveModels(configData.value?.rules || []))
const slotsFull = computed(() => usedModelSlots.value >= maxModels.value)

function categoryCount(id) {
  return allCards.value.filter(c => eventMatchesCategory(c, id)).length
}

function statusPillTone(tone) {
  if (tone === 'running') return 'is-green'
  if (tone === 'amber') return 'is-amber'
  if (tone === 'blue') return 'is-blue'
  return 'is-gray'
}

function cardSummaryText(card) {
  if (card.rules.length) {
    return `触发 ${card.triggerCount} 次 · ${card.rules.length} 条规则`
  }
  return card.summary ? `尚未配置 · ${card.summary}` : '尚未配置规则'
}

function stopPolling() {
  if (pollTimer !== null) {
    clearInterval(pollTimer)
    pollTimer = null
  }
}

function syncPolling() {
  stopPolling()
  if (!props.active || !deviceId.value || !props.device?.online || editorVisible.value) return
  pollTimer = setInterval(() => {
    if (
      !props.active
      || !props.device?.online
      || editorVisible.value
      || Boolean(togglingType.value)
      || loading.value
      || silentInFlight
      || document.visibilityState !== 'visible'
    ) {
      return
    }
    void loadConfig(true)
  }, 5000)
}

async function loadConfig(silent = false) {
  if (!deviceId.value || !props.device?.online) return
  if (silent) {
    silentInFlight = true
  } else {
    loading.value = true
    loadError.value = ''
  }
  const seq = ++requestSeq
  try {
    const id = deviceId.value
    const restricted = silent ? null : await dataOnlyIds([id])
    if (seq !== requestSeq) return
    if (restricted) dataOnly.value = props.device?.dataOnly || restricted.has(id)
    const caps = !silent && dataOnly.value ? await getSmartRuleCapabilities(id) : null
    if (seq !== requestSeq) return
    const res = await getSmartRuleConfig(id)
    if (caps?.data && res?.data) res.data.capabilities = { ...res.data.capabilities, ...(caps.data.capabilities || caps.data) }
    if (seq !== requestSeq) return
    if (!res?.data || typeof res.data !== 'object') {
      throw new Error('设备未返回有效的 Smart 配置快照')
    }
    configData.value = res.data
    loadError.value = ''
    if (pendingEventType) {
      const target = pendingEventType
      pendingEventType = ''
      openEditor(target)
    }
  } catch (err) {
    if (seq !== requestSeq) return
    if (!silent) {
      configData.value = null
      loadError.value = parseSmartRuleError(err, '读取 Smart 事件配置失败').message
    }
  } finally {
    if (silent) {
      silentInFlight = false
    } else if (seq === requestSeq) {
      loading.value = false
    }
  }
}

function openEditor(eventType = '') {
  if (!configData.value) {
    pendingEventType = eventType
    return
  }
  editorFilterType.value = eventType
  editorVisible.value = true
}

function onConfigUpdated(nextData) {
  configData.value = nextData
}

async function quickToggle(card, value) {
  if (!configData.value || !card.singleRule || togglingType.value) return
  const nextRules = configData.value.rules.map(r => (r.id === card.singleRule.id ? { ...r, enabled: Boolean(value) } : r))
  let validated
  try {
    validated = validateAndNormalizeSmartConfig({
      revision: Number(configData.value.revision ?? 0),
      rules: nextRules
    }, configData.value.capabilities || {})
  } catch (err) {
    ElMessage.warning(err.message)
    openEditor(card.id)
    return
  }

  togglingType.value = card.id
  try {
    const id = deviceId.value
    const confirmed = await saveAndReadSmartConfig(id, validated, dataOnly.value)
    if (confirmed && id === deviceId.value) {
      configData.value = confirmed
      ElMessage.success(value ? `已启用「${card.name}」` : `已停用「${card.name}」`)
    }
  } catch (err) {
    ElMessage.error(parseSmartRuleError(err, '切换规则状态失败').message)
  } finally {
    togglingType.value = ''
  }
}

watch(() => deviceId.value, () => {
  requestSeq++
  dataOnly.value = true
  loading.value = false
  pendingEventType = ''
  configData.value = null
  loadError.value = ''
  editorVisible.value = false
  syncPolling()
})

watch(() => [props.active, deviceId.value, props.device?.online, editorVisible.value], ([active, id, online]) => {
  if (active && id && online && !configData.value && !loading.value) {
    void loadConfig(false)
  }
  syncPolling()
}, { immediate: true })

onBeforeUnmount(() => {
  stopPolling()
  requestSeq++
})

defineExpose({
  reload: () => loadConfig(false),
  openEditorForEvent: openEditor
})
</script>

<style scoped>
.src-panel {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.src-top-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px 14px;
}

.src-top-left {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px 10px;
  min-width: 0;
}

.src-heading {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  color: #0f172a;
  line-height: 22px;
  margin-right: 2px;
}

.src-quota-strip {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}

.src-quota-pill {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 8px;
  border-radius: 6px;
  border: 1px solid #e6ecf5;
  font-size: 11.5px;
  font-weight: 500;
  color: #475569;
  background: #f8fafc;
  font-variant-numeric: tabular-nums;
}

.src-quota-pill.is-blue {
  background: #eff5ff;
  border-color: #d6e4ff;
  color: #1d4ed8;
}

.src-quota-pill.is-green {
  background: #eaf7f0;
  border-color: #bbf0d2;
  color: #1f7a4d;
}

.src-quota-pill.is-amber {
  background: #fff7e6;
  border-color: #fde3a7;
  color: #b45309;
}

.src-top-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.src-btn-ghost,
.src-btn-primary {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  height: 32px;
  padding: 0 12px;
  border-radius: 8px;
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
  white-space: nowrap;
  transition: border-color 0.14s ease, background-color 0.14s ease, color 0.14s ease;
}

.src-btn-ghost {
  border: 1px solid #e2e8f0;
  background: #ffffff;
  color: #334155;
}

.src-btn-ghost:hover:not(:disabled) {
  background: #f8fafc;
  border-color: #cbd5e1;
  color: #0f172a;
}

.src-btn-primary {
  border: 1px solid #2468f2;
  background: #2468f2;
  color: #ffffff;
}

.src-btn-primary:hover:not(:disabled) {
  background: #1d4ed8;
  border-color: #1d4ed8;
}

.src-btn-ghost:disabled,
.src-btn-primary:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.src-spin {
  animation: src-rotate 0.85s linear infinite;
}

@keyframes src-rotate {
  from { transform: rotate(0deg); }
  to { transform: rotate(360deg); }
}

.src-slot-alert {
  border-radius: 8px;
}

.src-state-box {
  min-height: 44px;
}

.src-error-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px 14px;
}

.src-error-actions {
  display: inline-flex;
  align-items: center;
  gap: 10px;
}

.src-catalog-body {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 160px;
}

.src-filter-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px 10px;
}

.src-cat-tabs {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}

.src-cat-tab {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 30px;
  padding: 0 10px;
  border-radius: 8px;
  border: 1px solid #e6ecf5;
  background: #f8fafc;
  color: #475569;
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  transition: border-color 0.14s ease, background-color 0.14s ease, color 0.14s ease;
}

.src-cat-tab:hover {
  border-color: #bfd6ff;
  color: #2468f2;
  background: #f5f9ff;
}

.src-cat-tab.is-active {
  background: #2468f2;
  border-color: #2468f2;
  color: #ffffff;
}

.src-cat-count {
  font-size: 11px;
  opacity: 0.82;
  font-variant-numeric: tabular-nums;
}

.src-search {
  width: 210px;
}

.src-search :deep(.el-input__wrapper) {
  height: 30px;
  border-radius: 8px;
  box-shadow: 0 0 0 1px #e2e8f0 inset;
  background: #ffffff;
}

.src-search :deep(.el-input__wrapper.is-focus) {
  box-shadow: 0 0 0 1px #2468f2 inset, 0 0 0 3px rgba(36, 104, 242, 0.12);
}

.src-search-ico {
  color: #94a3b8;
}

.src-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}

.src-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 14px 15px;
  border-radius: 10px;
  border: 1px solid #e6ecf5;
  background: #ffffff;
  min-width: 0;
  transition: border-color 0.14s ease, box-shadow 0.14s ease;
}

.src-card:hover {
  border-color: #bfd6ff;
  box-shadow: 0 3px 10px rgba(15, 23, 42, 0.05);
}

.src-card.is-running {
  background: #f3fbf6;
  border-color: #b7e4cc;
}

.src-card.is-blue {
  background: #f7faff;
  border-color: #cfe0ff;
}

.src-card.is-amber {
  background: #fffaf0;
  border-color: #fde3a7;
}

.src-card.is-muted {
  background: #f8fafc;
  opacity: 0.78;
}

.src-card-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
  min-width: 0;
}

.src-card-title {
  font-size: 14px;
  font-weight: 600;
  line-height: 20px;
  color: #172b4d;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.src-card-pill {
  flex-shrink: 0;
  font-size: 11.5px;
  padding: 0 8px;
  height: 20px;
  line-height: 20px;
}

.src-card-sub {
  margin: 0;
  font-size: 12px;
  color: #64748b;
  line-height: 17px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}

.src-card-foot {
  margin-top: auto;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding-top: 4px;
}

.src-multi-link.el-button {
  padding: 0;
  font-size: 12px;
}

.src-cfg-btn.el-button {
  height: 28px;
  padding: 0 12px;
  border-radius: 8px;
  border-color: #e2e8f0;
  background: #ffffff;
  color: #334155;
  font-size: 12px;
  font-weight: 500;
}

.src-cfg-btn.el-button:hover:not(:disabled) {
  background: #f5f9ff;
  border-color: #93c5fd;
  color: #2468f2;
}

.src-cfg-btn.el-button:disabled {
  color: #94a3b8;
  border-color: #e2e8f0;
  background: #f8fafc;
}

@media (max-width: 880px) {
  .src-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 560px) {
  .src-grid {
    grid-template-columns: 1fr;
  }
}
</style>
