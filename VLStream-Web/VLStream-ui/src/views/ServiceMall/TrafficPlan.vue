<template>
  <div class="pro-page service-mall-page">
    <header class="mall-hero">
      <div class="mall-hero-main">
        <h1 class="mall-hero-title">{{ $tp('流量套餐') }}</h1>
        <p class="mall-hero-desc">{{ $tp('管理 4G 设备的物联网卡，查看每张卡本月用量，流量快用完或快到期时及时续费。') }}</p>
      </div>
      <dl class="mall-metrics">
        <div class="mall-metric">
          <dt><i class="mall-dot" />{{ $tp('在用 SIM 卡') }}</dt>
          <dd><span class="num">{{ summary.activeSimCount }}</span><span class="unit">{{ $tp('张') }}</span></dd>
        </div>
        <div class="mall-metric">
          <dt><i class="mall-dot tone-green" />{{ $tp('本月剩余流量') }}</dt>
          <dd><span class="num">{{ formatMbToGb(summary.remainingTotalMb) }}</span><span class="unit">GB</span></dd>
        </div>
        <div class="mall-metric">
          <dt><i class="mall-dot tone-amber" />{{ $tp('即将耗尽 / 到期') }}</dt>
          <dd><span class="num">{{ summary.expiringOrNearLimitCount }}</span><span class="unit">{{ $tp('张卡') }}</span></dd>
        </div>
      </dl>
    </header>

    <section class="mall-section">
      <div class="mall-section-head">
        <h2 class="mall-section-title">{{ $tp('选择套餐') }}<span class="mall-section-note">{{ $tp('按卡计费，选中套餐后录入对应的 SIM 卡') }}</span></h2>
      </div>
      <div v-if="plans.length" class="mall-plans">
        <article
          v-for="(sku, idx) in plans"
          :key="sku.skuCode"
          class="mall-plan"
          :class="{ 'is-featured': idx === featuredIndex }"
        >
          <div class="mall-plan-body">
            <div class="mall-plan-top">
              <span class="mall-plan-name" :title="sku.name">{{ planTitle(sku.name) }}</span>
              <span v-if="idx === featuredIndex" class="mall-plan-tag">{{ $tp('推荐') }}</span>
            </div>
            <div class="mall-plan-price">
              <span class="cur">¥</span><span class="num">{{ priceYuan(sku.priceCents) }}</span><span class="per">{{ $tp(cycleSuffix(sku.billingCycle)) }}</span>
            </div>
            <p class="mall-plan-desc">{{ sku.description }}</p>
            <ul class="mall-plan-specs">
              <li v-if="parseSpec(sku).quotaMb">{{ $tp('每月') }} {{ formatMbToGb(parseSpec(sku).quotaMb).replace(/\.0$/, '') }} GB</li>
              <li v-if="parseSpec(sku).network">{{ parseSpec(sku).network }} {{ $tp('网络') }}</li>
            </ul>
          </div>
          <el-button class="mall-plan-cta" @click="openAddDialog(sku)">{{ $tp('按此套餐录入 SIM 卡') }}</el-button>
        </article>
      </div>
      <div v-else class="mall-empty">{{ $tp('暂无可选的流量套餐') }}</div>
    </section>

    <section class="mall-section is-fill">
    <div class="mall-section-head">
      <h2 class="mall-section-title">{{ $tp('SIM 卡') }}<span class="mall-section-note">{{ $tp('共') }} {{ cards.length }} {{ $tp('条') }}</span></h2>
    </div>

    <div class="pro-surface service-mall-body">
      <DeviceClassificationLayout
        protocol-type="VLSTREAM"
        :show-assignment="false"
        readonly
        @filter-change="onTreeFilterChange"
      >
        <div class="pro-toolbar">
          <div class="pro-toolbar-left">
            <el-button class="pro-btn-primary" @click="openAddDialog()">
              <el-icon><Plus /></el-icon>
              <span>{{ $tp('新增 SIM 卡') }}</span>
            </el-button>
            <el-button class="pro-btn-soft" @click="importDialog.visible = true">
              {{ $tp('批量导入 CSV') }}
            </el-button>
            <el-button class="pro-btn-soft" @click="openCarrierConfigDrawer">
              <el-icon><Setting /></el-icon>
              <span>{{ $tp('运营商接口配置') }}</span>
            </el-button>
            <el-select
              v-model="statusFilter"
              clearable
              :placeholder="$tp('状态筛选')"
              style="width: 140px"
              @change="handleFilterChange"
            >
              <el-option :label="$tp('使用中')" value="ACTIVE" />
              <el-option :label="$tp('即将耗尽')" value="NEAR_LIMIT" />
              <el-option :label="$tp('已耗尽')" value="EXHAUSTED" />
              <el-option :label="$tp('已停用')" value="SUSPENDED" />
            </el-select>
          </div>

          <div class="pro-toolbar-right">
            <el-input
              v-model="keyword"
              class="pro-search-pill"
              clearable
              :placeholder="$tp('搜索 ICCID / 设备名称')"
              @keyup.enter="handleFilterChange"
              @clear="handleFilterChange"
            >
              <template #prefix><el-icon><Search /></el-icon></template>
            </el-input>
            <el-button class="pro-icon-btn" :title="$tp('刷新')" @click="loadAll">
              <el-icon><RefreshRight /></el-icon>
            </el-button>
          </div>
        </div>

        <el-table v-loading="loading" :data="pagedCards" class="pro-table">
          <el-table-column type="selection" width="46" />
          <el-table-column type="index" :label="$tp('序号')" width="68" :index="rowIndex" />
          <el-table-column :label="$tp('设备')" min-width="200">
            <template #default="{ row }">
              <div class="device-row-cell">
                <div class="pro-circular-icon">
                  <el-icon :size="16"><VideoCamera /></el-icon>
                </div>
                <div class="pro-two-line">
                  <span class="pro-primary-text">{{ row.card.deviceName || $tp('未绑定设备') }}</span>
                  <span class="pro-sub-text">{{ row.card.deviceId || '-' }}</span>
                </div>
              </div>
            </template>
          </el-table-column>

          <el-table-column :label="$tp('SIM 卡号')" min-width="180">
            <template #default="{ row }">{{ row.card.iccid }}</template>
          </el-table-column>

          <el-table-column :label="$tp('运营商')" width="120">
            <template #default="{ row }">
              <span>
                <span class="pro-carrier-dot" />
                {{ row.card.carrier }}
              </span>
            </template>
          </el-table-column>

          <el-table-column :label="$tp('套餐类型')" min-width="150">
            <template #default="{ row }">
              <div class="pro-two-line">
                <span class="pro-primary-text">{{ row.card.planLabel }}</span>
                <span class="pro-sub-text">{{ formatMbToGb(row.card.monthlyQuotaMb) }} GB</span>
              </div>
            </template>
          </el-table-column>

          <el-table-column :label="$tp('本月流量')" min-width="200">
            <template #default="{ row }">
              <div class="pro-progress-wrap">
                <div class="pro-progress-head">
                  <span>{{ formatMbToGb(row.card.usedMb) }} GB</span>
                  <span>{{ row.usagePercent }}%</span>
                </div>
                <div class="pro-progress-track">
                  <div
                    class="pro-progress-fill"
                    :class="row.usagePercent >= 90 ? 'is-red' : (row.usagePercent >= 75 ? 'is-amber' : '')"
                    :style="{ width: `${Math.min(100, Number(row.usagePercent || 0))}%` }"
                  />
                </div>
              </div>
            </template>
          </el-table-column>

          <el-table-column :label="$tp('状态')" width="105">
            <template #default="{ row }">
              <span class="pro-status-pill" :class="statusPillClass(row.card.status)">
                {{ $tp(statusLabel(row.card.status)) }}
              </span>
            </template>
          </el-table-column>

          <el-table-column :label="$tp('到期时间')" width="120">
            <template #default="{ row }">{{ formatDate(row.card.expiresAt) }}</template>
          </el-table-column>

          <el-table-column :label="$tp('操作')" width="210" align="right" fixed="right">
            <template #default="{ row }">
              <div class="pro-row-actions">
                <el-button link type="primary" size="small" @click="openDetailDialog(row)">
                  {{ $tp('详情') }}
                </el-button>
                <el-button link type="primary" size="small" @click="handleRenew(row)">
                  {{ $tp('续费') }}
                </el-button>
                <el-button link type="primary" size="small" @click="handleSync(row.card.id)">
                  {{ $tp('同步用量') }}
                </el-button>
                <el-button
                  v-if="row.card.status !== 'SUSPENDED'"
                  link
                  type="danger"
                  size="small"
                  @click="handleToggle(row.card.id, 'SUSPENDED')"
                >
                  {{ $tp('停用') }}
                </el-button>
                <el-button
                  v-else
                  link
                  type="success"
                  size="small"
                  @click="handleToggle(row.card.id, 'ACTIVE')"
                >
                  {{ $tp('启用') }}
                </el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>

        <div class="pro-pagination">
          <span class="pro-pagination-total">{{ $tp('共') }} {{ cards.length }} {{ $tp('条') }}</span>
          <el-pagination
            v-model:current-page="currentPage"
            v-model:page-size="pageSize"
            :page-sizes="[10, 20, 50]"
            :total="cards.length"
            background
            layout="prev, pager, next, sizes"
          />
        </div>
      </DeviceClassificationLayout>
    </div>
    </section>

    <el-dialog
      v-model="addDialog.visible"
      :title="$tp('手动录入物联网卡')"
      width="500px"
      class="pro-dialog"
      append-to-body
    >
      <el-form label-width="115px">
        <el-form-item label="ICCID" required>
          <el-input v-model="addDialog.form.iccid" placeholder="8986040210245600001" />
        </el-form-item>
        <el-form-item :label="$tp('运营商')">
          <el-select v-model="addDialog.form.carrier" style="width: 100%">
            <el-option :label="$tp('中国移动')" value="中国移动" />
            <el-option :label="$tp('中国联通')" value="中国联通" />
            <el-option :label="$tp('中国电信')" value="中国电信" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$tp('套餐名称')">
          <el-input v-model="addDialog.form.planLabel" :placeholder="$tp('留空将按月配额自动命名')" />
        </el-form-item>
        <el-form-item :label="$tp('月配额 (MB)')">
          <el-input-number v-model="addDialog.form.monthlyQuotaMb" :min="1024" :step="10240" />
        </el-form-item>
        <el-form-item :label="$tp('已用流量 (MB)')">
          <el-input-number v-model="addDialog.form.usedMb" :min="0" :step="1024" />
        </el-form-item>
        <el-form-item :label="$tp('绑定设备ID')">
          <el-input v-model="addDialog.form.deviceId" />
        </el-form-item>
        <el-form-item :label="$tp('设备名称')">
          <el-input v-model="addDialog.form.deviceName" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="addDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" :loading="addDialog.saving" @click="submitAdd">{{ $tp('确定') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="importDialog.visible"
      :title="$tp('批量导入 SIM 卡 (CSV)')"
      width="540px"
      class="pro-dialog"
      append-to-body
    >
      <p class="csv-hint">{{ $tp('格式：iccid,carrier,monthlyQuotaMb,usedMb,deviceId,deviceName') }}</p>
      <el-input
        v-model="importDialog.csvContent"
        type="textarea"
        :rows="6"
        placeholder="8986040210245600002,中国移动,51200,36864,cam-001,大门摄像机"
      />
      <template #footer>
        <el-button class="pro-btn-cancel" @click="importDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" :loading="importDialog.saving" @click="submitImport">{{ $tp('开始导入') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="detailDialog.visible"
      :title="$tp('SIM 卡套餐详情')"
      width="520px"
      class="pro-dialog"
      append-to-body
    >
      <el-descriptions v-if="detailDialog.row" :column="1" border>
        <el-descriptions-item label="ICCID">{{ detailDialog.row.card.iccid }}</el-descriptions-item>
        <el-descriptions-item label="License">{{ detailDialog.row.card.licenseCode || '-' }}</el-descriptions-item>
        <el-descriptions-item :label="$tp('绑定设备')">
          {{ detailDialog.row.card.deviceName || $tp('未绑定设备') }} ({{ detailDialog.row.card.deviceId || '-' }})
        </el-descriptions-item>
        <el-descriptions-item :label="$tp('运营商')">{{ detailDialog.row.card.carrier }}</el-descriptions-item>
        <el-descriptions-item :label="$tp('套餐类型')">{{ detailDialog.row.card.planLabel }}</el-descriptions-item>
        <el-descriptions-item :label="$tp('本月已用 / 总配额')">
          {{ formatMbToGb(detailDialog.row.card.usedMb) }} GB / {{ formatMbToGb(detailDialog.row.card.monthlyQuotaMb) }} GB ({{ detailDialog.row.usagePercent }}%)
        </el-descriptions-item>
        <el-descriptions-item :label="$tp('状态')">
          <span class="pro-status-pill" :class="statusPillClass(detailDialog.row.card.status)">
            {{ $tp(statusLabel(detailDialog.row.card.status)) }}
          </span>
        </el-descriptions-item>
        <el-descriptions-item :label="$tp('到期时间')">{{ formatDate(detailDialog.row.card.expiresAt) }}</el-descriptions-item>
      </el-descriptions>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="detailDialog.visible = false">{{ $tp('关闭') }}</el-button>
        <el-button
          v-if="detailDialog.row"
          class="pro-btn-primary"
          @click="handleRenew(detailDialog.row)"
        >
          {{ $tp('续费 30 天') }}
        </el-button>
      </template>
    </el-dialog>

    <!-- Carrier HTTP SIM SPI Config Drawer -->
    <el-drawer
      v-model="carrierDrawer.visible"
      :title="$tp('运营商 HTTP 用量查询通道配置')"
      size="520px"
      class="pro-drawer service-mall-drawer"
    >
      <el-alert
        type="info"
        :closable="false"
        style="margin-bottom: 16px"
        :title="$tp('开启后，点击“同步用量”将向运营商或企业卡平台发起实时 HTTP 查询并解析已用/总流量。')"
      />
      <el-form label-position="top">
        <el-form-item :label="$tp('启用 HTTP 实网查询')">
          <el-switch
            v-model="carrierDrawer.form.enabled"
            :active-value="1"
            :inactive-value="0"
          />
        </el-form-item>
        <el-form-item :label="$tp('通道名称')">
          <el-input v-model="carrierDrawer.form.providerName" placeholder="HTTP_CARRIER" />
        </el-form-item>
        <el-form-item :label="$tp('查询接口 URL 模板 (支持 {iccid} / {carrier})')" required>
          <el-input
            v-model="carrierDrawer.form.endpointTemplate"
            placeholder="http://127.0.0.1:18999/sim/usage/{iccid}"
          />
        </el-form-item>
        <div class="carrier-grid-2">
          <el-form-item :label="$tp('请求方法')">
            <el-select v-model="carrierDrawer.form.httpMethod" style="width: 100%">
              <el-option label="GET" value="GET" />
              <el-option label="POST" value="POST" />
            </el-select>
          </el-form-item>
          <el-form-item :label="$tp('超时时间 (ms)')">
            <el-input-number v-model="carrierDrawer.form.timeoutMs" :min="500" :max="30000" style="width: 100%" />
          </el-form-item>
        </div>
        <div class="carrier-grid-2">
          <el-form-item :label="$tp('鉴权请求头名称')">
            <el-input v-model="carrierDrawer.form.authHeaderName" placeholder="Authorization" />
          </el-form-item>
          <el-form-item :label="$tp('API Key / Token')">
            <el-input
              v-model="carrierDrawer.form.apiKey"
              show-password
              :placeholder="carrierDrawer.form.hasApiKey ? $tp('已托管密钥，留空保持不变') : $tp('可选：Bearer xxx 或 AppKey')"
            />
          </el-form-item>
        </div>
        <div class="carrier-grid-2">
          <el-form-item :label="$tp('已用流量 JSON 路径')">
            <el-input v-model="carrierDrawer.form.usedMbJsonPath" placeholder="data.usedMb" />
          </el-form-item>
          <el-form-item :label="$tp('总配额 JSON 路径')">
            <el-input v-model="carrierDrawer.form.quotaMbJsonPath" placeholder="data.monthlyQuotaMb" />
          </el-form-item>
        </div>
        <el-form-item :label="$tp('连通性测试 ICCID')">
          <div class="carrier-test-bar">
            <el-input v-model="carrierDrawer.testIccid" placeholder="8986040210245600001" style="flex: 1" />
            <el-button class="pro-btn-soft" :loading="carrierDrawer.testing" @click="runCarrierConfigTest">
              {{ $tp('测试连通性') }}
            </el-button>
          </div>
        </el-form-item>
        <el-alert
          v-if="carrierDrawer.testResult"
          :type="carrierDrawer.testResult.success ? 'success' : 'error'"
          :closable="false"
          :title="carrierDrawer.testResult.success
            ? `${$tp('连通成功')} · usedMb=${carrierDrawer.testResult.usedMb} / quota=${carrierDrawer.testResult.monthlyQuotaMb}`
            : `${$tp('连通失败')} · ${carrierDrawer.testResult.error || '-'}`"
        />
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="carrierDrawer.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" :loading="carrierDrawer.saving" @click="submitCarrierConfig">{{ $tp('保存配置') }}</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import '@/assets/style/pro-design.scss'
import './service-mall.scss'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, RefreshRight, Search, Setting, VideoCamera } from '@element-plus/icons-vue'
import { activePlans, cycleSuffix, featuredPlanIndex, parseSpec, planTitle, priceYuan } from './mallPlans'
import DeviceClassificationLayout from '@/components/DeviceClassificationLayout/index.vue'
import {
  createTrafficCard,
  getMallCatalog,
  getSimCarrierConfig,
  getTrafficCards,
  getTrafficSummary,
  importTrafficCardsCsv,
  renewTrafficCard,
  saveSimCarrierConfig,
  syncTrafficCard,
  testSimCarrierConfig,
  updateTrafficCardStatus
} from '@/api/proMall'
import { translatePhrase as tp } from '@/i18n'

defineOptions({ name: 'ServiceMallTrafficPlan' })

const loading = ref(false)
const keyword = ref('')
const statusFilter = ref('')
const regionFilter = ref('')
const cards = ref([])
const currentPage = ref(1)
const pageSize = ref(10)

const summary = ref({
  activeSimCount: 0,
  remainingTotalMb: 0,
  expiringOrNearLimitCount: 0
})

const addDialog = reactive({
  visible: false,
  saving: false,
  form: {
    iccid: '',
    carrier: '中国移动',
    monthlyQuotaMb: 51200,
    usedMb: 0,
    planLabel: '',
    deviceId: '',
    deviceName: ''
  }
})

const importDialog = reactive({
  visible: false,
  saving: false,
  csvContent: ''
})

const detailDialog = reactive({
  visible: false,
  row: null
})

const carrierDrawer = reactive({
  visible: false,
  saving: false,
  testing: false,
  testIccid: '8986040210245600001',
  testResult: null,
  form: {
    providerName: 'HTTP_CARRIER',
    endpointTemplate: '',
    httpMethod: 'GET',
    authHeaderName: 'Authorization',
    apiKey: '',
    hasApiKey: false,
    usedMbJsonPath: 'data.usedMb',
    quotaMbJsonPath: 'data.monthlyQuotaMb',
    timeoutMs: 5000,
    enabled: 0
  }
})

const pagedCards = computed(() => {
  const start = (currentPage.value - 1) * pageSize.value
  return cards.value.slice(start, start + pageSize.value)
})

function rowIndex(idx) {
  return (currentPage.value - 1) * pageSize.value + idx + 1
}

function formatMbToGb(mb) {
  return (Number(mb || 0) / 1024).toFixed(1)
}

function formatDate(val) {
  return val ? String(val).slice(0, 10) : '-'
}

function statusLabel(status) {
  return {
    ACTIVE: '使用中',
    NEAR_LIMIT: '即将耗尽',
    EXHAUSTED: '已耗尽',
    SUSPENDED: '已停用',
    EXPIRED: '已过期'
  }[status] || status
}

function statusPillClass(status) {
  return {
    ACTIVE: 'is-green',
    NEAR_LIMIT: 'is-amber',
    EXHAUSTED: 'is-red',
    SUSPENDED: 'is-gray',
    EXPIRED: 'is-red'
  }[status] || 'is-gray'
}

function onTreeFilterChange(filter) {
  regionFilter.value = filter?.categoryName && filter.categoryName !== '全部' ? filter.categoryName : ''
  handleFilterChange()
}

function handleFilterChange() {
  currentPage.value = 1
  void loadCards()
}

async function loadSummary() {
  const res = await getTrafficSummary()
  if (res?.data) summary.value = { ...summary.value, ...res.data }
}

async function loadCards() {
  loading.value = true
  try {
    const res = await getTrafficCards({
      keyword: keyword.value || undefined,
      region: regionFilter.value || undefined,
      status: statusFilter.value || undefined
    })
    cards.value = Array.isArray(res?.data) ? res.data : []
    const maxPage = Math.max(1, Math.ceil(cards.value.length / pageSize.value))
    if (currentPage.value > maxPage) currentPage.value = maxPage
  } finally {
    loading.value = false
  }
}

async function loadAll() {
  await Promise.allSettled([loadSummary(), loadCards()])
}

async function submitAdd() {
  addDialog.saving = true
  try {
    await createTrafficCard(addDialog.form)
    ElMessage.success(tp('SIM 卡录入成功'))
    addDialog.visible = false
    await loadAll()
  } finally {
    addDialog.saving = false
  }
}

async function submitImport() {
  importDialog.saving = true
  try {
    const res = await importTrafficCardsCsv(importDialog.csvContent)
    const d = res?.data || {}
    ElMessage.success(`${tp('导入完成')}：${d.importedCount || 0} / ${tp('跳过')} ${d.skippedCount || 0}`)
    importDialog.visible = false
    await loadAll()
  } finally {
    importDialog.saving = false
  }
}

async function handleSync(id) {
  await syncTrafficCard(id)
  ElMessage.success(tp('流量用量已同步'))
  await loadAll()
}

async function handleToggle(id, status) {
  await updateTrafficCardStatus(id, status)
  ElMessage.success(tp('SIM 卡状态已更新'))
  await loadAll()
}

function openDetailDialog(row) {
  detailDialog.row = row
  detailDialog.visible = true
}

async function handleRenew(row) {
  const cardId = row?.card?.id
  if (!cardId) return
  await ElMessageBox.confirm(
    `${tp('确认为物联网卡')} ${row.card.iccid} ${tp('续费 30 天吗？')}`,
    tp('流量套餐续费'),
    { type: 'info' }
  )
  const res = await renewTrafficCard(cardId, 30)
  if (detailDialog.visible && detailDialog.row?.card?.id === cardId && res?.data) {
    detailDialog.row = res.data
  }
  ElMessage.success(tp('流量套餐续费成功 (+30天)'))
  await loadAll()
}

async function openCarrierConfigDrawer() {
  carrierDrawer.visible = true
  carrierDrawer.testResult = null
  try {
    const res = await getSimCarrierConfig()
    if (res?.data) {
      Object.assign(carrierDrawer.form, {
        providerName: res.data.providerName || 'HTTP_CARRIER',
        endpointTemplate: res.data.endpointTemplate || '',
        httpMethod: res.data.httpMethod || 'GET',
        authHeaderName: res.data.authHeaderName || 'Authorization',
        apiKey: '',
        hasApiKey: Boolean(res.data.hasApiKey),
        usedMbJsonPath: res.data.usedMbJsonPath || 'data.usedMb',
        quotaMbJsonPath: res.data.quotaMbJsonPath || 'data.monthlyQuotaMb',
        timeoutMs: Number(res.data.timeoutMs || 5000),
        enabled: Number(res.data.enabled || 0)
      })
    }
  } catch {
    // Allow initial setup cleanly when tenant has no row yet.
  }
}

async function submitCarrierConfig() {
  carrierDrawer.saving = true
  try {
    await saveSimCarrierConfig({
      ...carrierDrawer.form,
      apiKey: carrierDrawer.form.apiKey || undefined
    })
    ElMessage.success(tp('运营商 HTTP 配置已保存'))
    carrierDrawer.visible = false
  } finally {
    carrierDrawer.saving = false
  }
}

async function runCarrierConfigTest() {
  carrierDrawer.testing = true
  try {
    const res = await testSimCarrierConfig({
      ...carrierDrawer.form,
      apiKey: carrierDrawer.form.apiKey || undefined,
      sampleIccid: carrierDrawer.testIccid || '8986040210245600001'
    })
    carrierDrawer.testResult = res?.data || null
  } catch (err) {
    carrierDrawer.testResult = { success: false, error: err?.message || String(err) }
  } finally {
    carrierDrawer.testing = false
  }
}

const catalog = ref([])
const plans = computed(() => activePlans(catalog.value))
const featuredIndex = computed(() => featuredPlanIndex(plans.value))

async function loadCatalog() {
  try {
    const res = await getMallCatalog('TRAFFIC_PLAN')
    catalog.value = Array.isArray(res?.data) ? res.data : []
  } catch {
    catalog.value = []
  }
}

function openAddDialog(sku) {
  const quotaMb = Number(parseSpec(sku).quotaMb || 0)
  Object.assign(addDialog.form, {
    iccid: '',
    carrier: '中国移动',
    monthlyQuotaMb: quotaMb > 0 ? quotaMb : 51200,
    usedMb: 0,
    planLabel: sku?.name || '',
    deviceId: '',
    deviceName: ''
  })
  addDialog.visible = true
}

onMounted(() => {
  void loadAll()
  void loadCatalog()
})
</script>

<style scoped>
.device-row-cell {
  display: flex;
  align-items: center;
  gap: 10px;
}

.csv-hint {
  font-size: 12px;
  color: #64748b;
  margin: 0 0 10px;
}

.carrier-grid-2 {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 12px;
}

.carrier-test-bar {
  display: flex;
  gap: 8px;
  width: 100%;
}
</style>
