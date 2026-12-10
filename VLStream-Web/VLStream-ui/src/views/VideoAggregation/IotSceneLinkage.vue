<template>
  <div class="pro-page">
    <!-- KPI Strip -->
    <div class="pro-kpi-grid cols-3">
      <div class="pro-kpi-card">
        <div class="pro-kpi-badge tone-blue"><el-icon><Share /></el-icon></div>
        <div>
          <div class="pro-kpi-label">{{ $tp('AI×IoT 联动规则') }}</div>
          <div class="pro-kpi-value-row">
            <span class="pro-kpi-value">{{ rules.length }}</span>
            <span class="pro-kpi-unit">{{ $tp('条') }}</span>
          </div>
        </div>
      </div>

      <div class="pro-kpi-card">
        <div class="pro-kpi-badge tone-green"><el-icon><CircleCheckFilled /></el-icon></div>
        <div>
          <div class="pro-kpi-label">{{ $tp('运行中规则') }}</div>
          <div class="pro-kpi-value-row">
            <span class="pro-kpi-value">{{ activeRuleCount }}</span>
            <span class="pro-kpi-unit">{{ $tp('条') }}</span>
          </div>
        </div>
      </div>

      <div class="pro-kpi-card">
        <div class="pro-kpi-badge tone-amber"><el-icon><Bell /></el-icon></div>
        <div>
          <div class="pro-kpi-label">{{ $tp('告警通知通道') }}</div>
          <div class="pro-kpi-value-row">
            <span class="pro-kpi-value">{{ channels.length }}</span>
            <span class="pro-kpi-unit">{{ $tp('个') }}</span>
          </div>
        </div>
      </div>
    </div>

    <div class="pro-surface">
      <div class="pro-underline-tabs" style="margin-bottom: 16px">
        <button
          type="button"
          class="pro-underline-tab"
          :class="{ 'is-active': activeTab === 'rules' }"
          @click="activeTab = 'rules'"
        >
          {{ $tp('场景联动规则') }}
        </button>
        <button
          type="button"
          class="pro-underline-tab"
          :class="{ 'is-active': activeTab === 'channels' }"
          @click="activeTab = 'channels'"
        >
          {{ $tp('通知通道配置') }}
        </button>
      </div>

      <!-- TAB 1: Scene Linkage Rules -->
      <div v-show="activeTab === 'rules'">
        <div class="pro-toolbar">
          <div class="pro-toolbar-left">
            <el-button class="pro-btn-primary" @click="openRuleDialog()">
              <el-icon><Plus /></el-icon>
              <span>{{ $tp('新建联动规则') }}</span>
            </el-button>
            <el-button class="pro-btn-soft" @click="openLogsDrawer">
              <el-icon><Document /></el-icon>
              <span>{{ $tp('联动执行日志') }}</span>
            </el-button>
          </div>
          <div class="pro-toolbar-right">
            <el-input
              v-model="ruleKeyword"
              class="pro-search-pill"
              clearable
              :placeholder="$tp('搜索联动规则名称')"
            >
              <template #prefix><el-icon><Search /></el-icon></template>
            </el-input>
            <el-button class="pro-icon-btn" :title="$tp('刷新')" @click="loadAll">
              <el-icon><RefreshRight /></el-icon>
            </el-button>
          </div>
        </div>

        <el-table v-loading="loading" :data="filteredRules" class="pro-table">
          <el-table-column type="index" :label="$tp('序号')" width="66" />
          <el-table-column :label="$tp('规则名称')" min-width="200">
            <template #default="{ row }">
              <div class="pro-two-line">
                <span class="pro-primary-text">{{ row.name }}</span>
                <span class="pro-sub-text">{{ row.description || $tp('多设备 AI 视觉与物联遥测联动') }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column :label="$tp('组合逻辑')" width="120">
            <template #default="{ row }">
              <span class="pro-status-pill" :class="row.triggerLogic === 'OR' ? 'is-amber' : 'is-blue'">
                {{ row.triggerLogic === 'OR' ? $tp('OR 任一满足') : $tp('AND 全部满足') }}
              </span>
            </template>
          </el-table-column>
          <el-table-column :label="$tp('触发条件摘要')" min-width="240">
            <template #default="{ row }">
              <div class="chip-stack">
                <span v-for="(c, i) in parseJsonArray(row.conditionsJson).slice(0, 3)" :key="i" class="mini-rule-chip">
                  {{ formatConditionChip(c) }}
                </span>
              </div>
            </template>
          </el-table-column>
          <el-table-column :label="$tp('执行动作摘要')" min-width="210">
            <template #default="{ row }">
              <div class="chip-stack">
                <span v-for="(a, i) in parseJsonArray(row.actionsJson).slice(0, 3)" :key="i" class="mini-action-chip">
                  {{ formatActionChip(a) }}
                </span>
              </div>
            </template>
          </el-table-column>
          <el-table-column :label="$tp('冷却')" width="84">
            <template #default="{ row }">{{ row.cooldownSeconds ?? 60 }}s</template>
          </el-table-column>
          <el-table-column :label="$tp('启用')" width="82">
            <template #default="{ row }">
              <el-switch
                :model-value="Number(row.enabled) !== 0"
                @change="val => toggleRuleEnabled(row, val)"
              />
            </template>
          </el-table-column>
          <el-table-column :label="$tp('操作')" width="210" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" @click="openSimulateRuleDialog(row)">{{ $tp('模拟触发') }}</el-button>
              <el-button link type="primary" @click="openRuleDialog(row)">{{ $tp('编辑') }}</el-button>
              <el-button link type="danger" @click="handleDeleteRule(row.id)">{{ $tp('删除') }}</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>

      <!-- TAB 2: Multi-Channel Alert Notifiers -->
      <div v-show="activeTab === 'channels'">
        <div class="pro-toolbar">
          <div class="pro-toolbar-left">
            <el-button class="pro-btn-primary" @click="openChannelDialog()">
              <el-icon><Plus /></el-icon>
              <span>{{ $tp('新增通知通道') }}</span>
            </el-button>
            <span class="pro-sub-text">{{ $tp('支持自定义 Webhook、钉钉加签机器人、企业微信、SMTP 邮件与平台消息中心') }}</span>
          </div>
          <div class="pro-toolbar-right">
            <el-button class="pro-icon-btn" :title="$tp('刷新')" @click="loadAll">
              <el-icon><RefreshRight /></el-icon>
            </el-button>
          </div>
        </div>

        <el-empty v-if="!channels.length" :description="$tp('暂未配置告警通知通道，点击左上角新增')" />

        <div v-else class="channel-grid">
          <div v-for="ch in channels" :key="ch.id" class="channel-card">
            <div class="channel-card-top">
              <div class="channel-title-row">
                <span class="pro-status-pill is-blue">{{ ch.channelType }}</span>
                <strong>{{ ch.name }}</strong>
              </div>
              <span
                class="pro-status-pill"
                :class="ch.lastTestStatus === 'SUCCESS' ? 'is-green' : (ch.lastTestStatus === 'FAILED' ? 'is-red' : 'is-gray')"
              >
                {{ ch.lastTestStatus ? $tp(ch.lastTestStatus === 'SUCCESS' ? '最近测试通过' : '最近测试失败') : (Number(ch.enabled) !== 0 ? $tp('已启用') : $tp('已停用')) }}
              </span>
            </div>

            <div class="channel-endpoint" :title="ch.endpointUrl || ch.extraConfigJson">
              {{ ch.endpointUrl || $tp('使用额外通道配置 / 站内信通道') }}
            </div>

            <div v-if="ch.lastError" class="channel-error">
              {{ ch.lastError }}
            </div>

            <div class="channel-card-footer">
              <span class="pro-sub-text">{{ ch.hasSecret ? $tp('密钥已加密托管') : $tp('无签名密钥') }}</span>
              <div class="channel-actions">
                <el-button
                  class="pro-btn-soft"
                  size="small"
                  :loading="testingChannelId === ch.id"
                  @click="handleTestChannel(ch)"
                >
                  {{ $tp('发送测试告警') }}
                </el-button>
                <el-button link type="primary" @click="openChannelDialog(ch)">{{ $tp('编辑') }}</el-button>
                <el-button link type="danger" @click="handleDeleteChannel(ch.id)">{{ $tp('删除') }}</el-button>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- Rule Builder Dialog -->
    <el-dialog
      v-model="ruleDialog.visible"
      :title="ruleDialog.form.id ? $tp('编辑场景联动规则') : $tp('新建 AI×IoT 场景联动规则')"
      width="780px"
      class="pro-dialog"
      append-to-body
    >
      <el-form label-width="104px">
        <div class="form-grid-2">
          <el-form-item :label="$tp('规则名称')" required>
            <el-input v-model="ruleDialog.form.name" :placeholder="$tp('例如：陌生人闯入且高温联动声光警报')" />
          </el-form-item>
          <el-form-item :label="$tp('触发组合逻辑')">
            <el-radio-group v-model="ruleDialog.form.triggerLogic">
              <el-radio value="AND">{{ $tp('AND 全部条件同时满足') }}</el-radio>
              <el-radio value="OR">{{ $tp('OR 任意条件满足') }}</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item :label="$tp('冷却防抖 (秒)')">
            <el-input-number v-model="ruleDialog.form.cooldownSeconds" :min="1" :max="86400" style="width: 100%" />
          </el-form-item>
          <el-form-item :label="$tp('规则描述')">
            <el-input v-model="ruleDialog.form.description" :placeholder="$tp('可选：跨设备 AI 视觉与物联触发说明')" />
          </el-form-item>
        </div>

        <div class="builder-block">
          <div class="builder-head">
            <div class="pro-section-title">{{ $tp('IF 触发条件列表') }}</div>
            <div class="pro-toolbar-right">
              <el-button class="pro-btn-soft" size="small" @click="applyCrossDevicePreset">
                {{ $tp('填入示例：人脸告警 + 温度 > 35°C') }}
              </el-button>
              <el-button class="pro-btn-primary" size="small" @click="addConditionRow">
                + {{ $tp('添加条件') }}
              </el-button>
            </div>
          </div>
          <div v-for="(cond, idx) in ruleDialog.conditions" :key="idx" class="builder-row">
            <el-select v-model="cond.sourceType" style="width: 128px">
              <el-option :label="$tp('AI 视觉事件')" value="AI_EVENT" />
              <el-option :label="$tp('设备遥测属性')" value="PROPERTY" />
              <el-option :label="$tp('设备在线状态')" value="DEVICE_ONLINE" />
            </el-select>
            <el-select v-model="cond.deviceId" filterable style="width: 160px" :placeholder="$tp('目标设备')">
              <el-option :label="$tp('任意设备 (*)')" value="*" />
              <el-option v-for="d in devices" :key="d.deviceId" :label="`${d.deviceName} (${d.deviceId})`" :value="d.deviceId" />
            </el-select>
            <el-input
              v-model="cond.identifier"
              style="width: 150px"
              :placeholder="cond.sourceType === 'AI_EVENT' ? 'face_recognition_event' : 'temperature'"
            />
            <el-select v-model="cond.op" style="width: 105px">
              <el-option label=">" value="GT" />
              <el-option label=">=" value="GTE" />
              <el-option label="<" value="LT" />
              <el-option label="<=" value="LTE" />
              <el-option label="==" value="EQ" />
              <el-option label="!=" value="NEQ" />
              <el-option :label="$tp('存在')" value="EXISTS" />
              <el-option :label="$tp('包含')" value="CONTAINS" />
            </el-select>
            <el-input v-model="cond.value" style="flex: 1" :placeholder="$tp('阈值，如 35 或 stranger')" />
            <el-button link type="danger" :disabled="ruleDialog.conditions.length <= 1" @click="ruleDialog.conditions.splice(idx, 1)">
              <el-icon><Delete /></el-icon>
            </el-button>
          </div>
        </div>

        <div class="builder-block">
          <div class="builder-head">
            <div class="pro-section-title">{{ $tp('THEN 联动执行动作') }}</div>
            <el-button class="pro-btn-primary" size="small" @click="addActionRow">
              + {{ $tp('添加动作') }}
            </el-button>
          </div>
          <div v-for="(act, idx) in ruleDialog.actions" :key="idx" class="builder-row">
            <el-select v-model="act.actionType" style="width: 145px">
              <el-option :label="$tp('发送多端告警')" value="ALERT_CHANNEL" />
              <el-option :label="$tp('下发设备指令')" value="DEVICE_COMMAND" />
              <el-option :label="$tp('云台 / 录像联动')" value="PTZ_OR_RECORD" />
            </el-select>

            <template v-if="act.actionType === 'ALERT_CHANNEL'">
              <el-select
                v-model="act.channelIds"
                multiple
                collapse-tags
                style="width: 220px"
                :placeholder="$tp('选择通知通道')"
              >
                <el-option v-for="c in channels" :key="c.id" :label="`${c.name} (${c.channelType})`" :value="c.id" />
              </el-select>
              <el-input v-model="act.title" style="flex: 1" :placeholder="$tp('告警标题')" />
            </template>

            <template v-else>
              <el-select v-model="act.targetDeviceId" filterable style="width: 170px" :placeholder="$tp('受控设备')">
                <el-option v-for="d in devices" :key="d.deviceId" :label="`${d.deviceName} (${d.deviceId})`" :value="d.deviceId" />
              </el-select>
              <el-input v-model="act.serviceIdentifier" style="width: 145px" :placeholder="$tp('服务标识，如 ptz_move')" />
              <el-input v-model="act.paramsText" style="flex: 1" :placeholder="$tp('参数 JSON，如 {&quot;preset&quot;:1}')" />
            </template>

            <el-button link type="danger" :disabled="ruleDialog.actions.length <= 1" @click="ruleDialog.actions.splice(idx, 1)">
              <el-icon><Delete /></el-icon>
            </el-button>
          </div>
        </div>
      </el-form>

      <template #footer>
        <el-button class="pro-btn-cancel" @click="ruleDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" :loading="ruleDialog.saving" @click="submitRule">{{ $tp('保存规则') }}</el-button>
      </template>
    </el-dialog>

    <!-- Rule Simulate Dialog -->
    <el-dialog v-model="simDialog.visible" :title="$tp('模拟触发场景联动')" width="580px" class="pro-dialog" append-to-body>
      <el-form label-width="100px">
        <el-form-item :label="$tp('来源设备')">
          <el-select v-model="simDialog.deviceId" filterable clearable style="width: 100%">
            <el-option v-for="d in devices" :key="d.deviceId" :label="`${d.deviceName} (${d.deviceId})`" :value="d.deviceId" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$tp('事件标识')">
          <el-input v-model="simDialog.eventIdentifier" placeholder="face_recognition_event" />
        </el-form-item>
        <el-form-item :label="$tp('模拟上下文')">
          <div class="pro-dark-terminal" style="width: 100%">
            <el-input v-model="simDialog.payloadJson" type="textarea" :rows="4" />
          </div>
        </el-form-item>
        <el-form-item v-if="simDialog.result" :label="$tp('执行回执')">
          <pre class="pro-dark-terminal" style="width: 100%; max-height: 180px">{{ JSON.stringify(simDialog.result, null, 2) }}</pre>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="simDialog.visible = false">{{ $tp('关闭') }}</el-button>
        <el-button class="pro-btn-confirm" :loading="simDialog.running" @click="submitSimulateRule">{{ $tp('立即触发评估') }}</el-button>
      </template>
    </el-dialog>

    <!-- Channel Dialog -->
    <el-dialog
      v-model="channelDialog.visible"
      :title="channelDialog.form.id ? $tp('编辑通知通道') : $tp('新增通知通道')"
      width="560px"
      class="pro-dialog"
      append-to-body
    >
      <el-form label-width="112px">
        <el-form-item :label="$tp('通道名称')" required>
          <el-input v-model="channelDialog.form.name" :placeholder="$tp('例如：园区安防告警 Webhook')" />
        </el-form-item>
        <el-form-item :label="$tp('通道类型')" required>
          <el-select v-model="channelDialog.form.channelType" style="width: 100%">
            <el-option label="HTTP Webhook" value="WEBHOOK" />
            <el-option :label="$tp('钉钉机器人 (支持加签)')" value="DINGTALK" />
            <el-option :label="$tp('企业微信机器人')" value="WECOM" />
            <el-option :label="$tp('SMTP 邮件通知')" value="SMTP_EMAIL" />
            <el-option :label="$tp('统一站内消息中心')" value="UNIFIED_MSG" />
          </el-select>
        </el-form-item>
        <el-form-item
          v-if="channelDialog.form.channelType !== 'UNIFIED_MSG'"
          :label="channelDialog.form.channelType === 'SMTP_EMAIL' ? $tp('SMTP 服务器') : 'Webhook URL'"
          required
        >
          <el-input
            v-model="channelDialog.form.endpointUrl"
            :placeholder="channelDialog.form.channelType === 'SMTP_EMAIL' ? 'smtp.example.com:587' : 'https://oapi.dingtalk.com/robot/send?access_token=...'"
          />
        </el-form-item>
        <el-form-item :label="$tp('签名密钥 / 凭据')">
          <el-input
            v-model="channelDialog.form.secret"
            show-password
            :placeholder="channelDialog.form.id && channelDialog.form.hasSecret ? $tp('已托管密钥，留空表示保持不变') : $tp('可选：如钉钉加签 SEC... 或 Bearer Token')"
          />
        </el-form-item>
        <el-form-item v-if="channelDialog.form.channelType === 'SMTP_EMAIL'" :label="$tp('扩展参数 JSON')">
          <el-input
            v-model="channelDialog.form.extraConfigJson"
            type="textarea"
            :rows="3"
            placeholder='{"from":"alerts@example.com","to":"ops@example.com","username":"alerts@example.com"}'
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="channelDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" :loading="channelDialog.saving" @click="submitChannel">{{ $tp('保存通道') }}</el-button>
      </template>
    </el-dialog>

    <!-- Execution Logs Drawer -->
    <el-drawer v-model="logsDrawer.visible" :title="$tp('场景联动执行日志')" size="66%" class="pro-drawer">
      <el-table v-loading="logsDrawer.loading" :data="logsDrawer.rows" class="pro-table">
        <el-table-column prop="ruleName" :label="$tp('规则名称')" min-width="150" show-overflow-tooltip />
        <el-table-column prop="sourceDeviceId" :label="$tp('来源设备')" width="130" show-overflow-tooltip />
        <el-table-column prop="triggerEvent" :label="$tp('触发源')" width="150" show-overflow-tooltip />
        <el-table-column :label="$tp('执行状态')" width="104">
          <template #default="{ row }">
            <span class="pro-status-pill" :class="row.status === 'SUCCESS' || row.status === 'TRIGGERED' ? 'is-green' : (row.status === 'FAILED' ? 'is-red' : 'is-amber')">
              {{ row.status }}
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="actionResultsJson" :label="$tp('动作回执')" min-width="220" show-overflow-tooltip />
        <el-table-column prop="triggeredAt" :label="$tp('触发时间')" width="170" />
      </el-table>
    </el-drawer>
  </div>
</template>

<script setup>
import '@/assets/style/pro-design.scss'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Bell, CircleCheckFilled, Delete, Document, Plus, RefreshRight, Search, Share } from '@element-plus/icons-vue'
import {
  deleteNotificationChannel,
  deleteSceneLinkage,
  listIotDevices,
  listNotificationChannels,
  listSceneLinkageLogs,
  listSceneLinkages,
  saveNotificationChannel,
  saveSceneLinkage,
  testNotificationChannel,
  testSceneLinkage
} from '@/api/proIot'
import { translatePhrase as tp } from '@/i18n'

defineOptions({ name: 'IotSceneLinkageView' })

const loading = ref(false)
const activeTab = ref('rules')
const ruleKeyword = ref('')
const rules = ref([])
const channels = ref([])
const devices = ref([])
const testingChannelId = ref('')

const activeRuleCount = computed(() => rules.value.filter(r => Number(r.enabled) !== 0).length)
const filteredRules = computed(() => {
  const kw = ruleKeyword.value.trim().toLowerCase()
  if (!kw) return rules.value
  return rules.value.filter(r => `${r.name || ''} ${r.description || ''}`.toLowerCase().includes(kw))
})

const ruleDialog = reactive({
  visible: false,
  saving: false,
  form: { id: '', name: '', description: '', triggerLogic: 'AND', cooldownSeconds: 60, enabled: 1 },
  conditions: [],
  actions: []
})

const simDialog = reactive({
  visible: false,
  running: false,
  ruleId: '',
  deviceId: '',
  eventIdentifier: 'face_recognition_event',
  payloadJson: JSON.stringify({ eventType: 'stranger', temperature: 39.2, confidence: 0.96 }, null, 2),
  result: null
})

const channelDialog = reactive({
  visible: false,
  saving: false,
  form: { id: '', name: '', channelType: 'WEBHOOK', endpointUrl: '', secret: '', hasSecret: false, extraConfigJson: '', enabled: 1 }
})

const logsDrawer = reactive({ visible: false, loading: false, rows: [] })

function parseJsonArray(raw) {
  if (Array.isArray(raw)) return raw
  if (!raw) return []
  try {
    const parsed = JSON.parse(raw)
    return Array.isArray(parsed) ? parsed : []
  } catch {
    return []
  }
}

function formatConditionChip(c) {
  const src = c.sourceType === 'AI_EVENT' ? 'AI' : (c.sourceType === 'DEVICE_ONLINE' ? '在线' : '遥测')
  return `${src}:${c.deviceId || '*'} · ${c.identifier || '-'} ${c.op || ''} ${c.value ?? ''}`.trim()
}

function formatActionChip(a) {
  if (a.actionType === 'ALERT_CHANNEL') return `${tp('告警通知')} (${(a.channelIds || []).length})`
  return `${a.targetDeviceId || '-'} -> ${a.serviceIdentifier || a.actionType}`
}

async function loadAll() {
  loading.value = true
  try {
    const [rRes, cRes, dRes] = await Promise.allSettled([
      listSceneLinkages(),
      listNotificationChannels(),
      listIotDevices()
    ])
    if (rRes.status === 'fulfilled') rules.value = Array.isArray(rRes.value?.data) ? rRes.value.data : []
    if (cRes.status === 'fulfilled') channels.value = Array.isArray(cRes.value?.data) ? cRes.value.data : []
    if (dRes.status === 'fulfilled') devices.value = Array.isArray(dRes.value?.data) ? dRes.value.data : []
  } finally {
    loading.value = false
  }
}

function addConditionRow() {
  ruleDialog.conditions.push({ sourceType: 'PROPERTY', deviceId: '*', identifier: 'temperature', op: 'GT', value: '35' })
}

function addActionRow() {
  ruleDialog.actions.push({
    actionType: 'ALERT_CHANNEL',
    channelIds: channels.value.slice(0, 1).map(c => c.id),
    title: 'AI×IoT 场景联动告警',
    targetDeviceId: '',
    serviceIdentifier: '',
    paramsText: '{}'
  })
}

function applyCrossDevicePreset() {
  const firstDev = devices.value[0]?.deviceId || '*'
  ruleDialog.conditions = [
    { sourceType: 'AI_EVENT', deviceId: firstDev, identifier: 'face_recognition_event', op: 'EXISTS', value: '1' },
    { sourceType: 'PROPERTY', deviceId: '*', identifier: 'temperature', op: 'GT', value: '35' }
  ]
}

function openRuleDialog(row = null) {
  if (row) {
    Object.assign(ruleDialog.form, {
      id: row.id,
      name: row.name,
      description: row.description || '',
      triggerLogic: row.triggerLogic || 'AND',
      cooldownSeconds: Number(row.cooldownSeconds ?? 60),
      enabled: Number(row.enabled ?? 1)
    })
    ruleDialog.conditions = parseJsonArray(row.conditionsJson).map(c => ({ ...c }))
    ruleDialog.actions = parseJsonArray(row.actionsJson).map(a => ({
      ...a,
      paramsText: a.params ? JSON.stringify(a.params) : (a.paramsText || '{}')
    }))
  } else {
    Object.assign(ruleDialog.form, { id: '', name: '', description: '', triggerLogic: 'AND', cooldownSeconds: 60, enabled: 1 })
    ruleDialog.conditions = [{ sourceType: 'AI_EVENT', deviceId: '*', identifier: 'face_recognition_event', op: 'EXISTS', value: '1' }]
    ruleDialog.actions = [{ actionType: 'ALERT_CHANNEL', channelIds: channels.value.slice(0, 1).map(c => c.id), title: 'AI×IoT 场景联动告警', targetDeviceId: '', serviceIdentifier: '', paramsText: '{}' }]
  }
  ruleDialog.visible = true
}

async function submitRule() {
  if (!String(ruleDialog.form.name || '').trim()) {
    ElMessage.warning(tp('请输入联动规则名称'))
    return
  }
  const actionsPayload = ruleDialog.actions.map(a => {
    let params = {}
    if (a.paramsText) {
      try { params = JSON.parse(a.paramsText) } catch { params = {} }
    }
    return {
      actionType: a.actionType,
      channelIds: a.channelIds || [],
      title: a.title || '',
      targetDeviceId: a.targetDeviceId || '',
      serviceIdentifier: a.serviceIdentifier || '',
      params
    }
  })
  ruleDialog.saving = true
  try {
    await saveSceneLinkage({
      ...ruleDialog.form,
      id: ruleDialog.form.id || undefined,
      conditionsJson: JSON.stringify(ruleDialog.conditions),
      actionsJson: JSON.stringify(actionsPayload)
    })
    ElMessage.success(tp('联动规则已保存'))
    ruleDialog.visible = false
    await loadAll()
  } finally {
    ruleDialog.saving = false
  }
}

async function toggleRuleEnabled(row, val) {
  await saveSceneLinkage({ ...row, enabled: val ? 1 : 0 })
  row.enabled = val ? 1 : 0
  ElMessage.success(val ? tp('联动规则已启用') : tp('联动规则已停用'))
}

async function handleDeleteRule(id) {
  await ElMessageBox.confirm(tp('确认删除该场景联动规则吗？'), tp('删除确认'), { type: 'warning' })
  await deleteSceneLinkage(id)
  rules.value = rules.value.filter(r => r.id !== id)
  ElMessage.success(tp('联动规则已删除'))
}

function openSimulateRuleDialog(row) {
  simDialog.ruleId = row.id
  simDialog.deviceId = devices.value[0]?.deviceId || ''
  simDialog.result = null
  simDialog.visible = true
}

async function submitSimulateRule() {
  simDialog.running = true
  try {
    let payload = {}
    try { payload = JSON.parse(simDialog.payloadJson || '{}') } catch { payload = {} }
    const res = await testSceneLinkage(simDialog.ruleId, {
      deviceId: simDialog.deviceId || undefined,
      eventIdentifier: simDialog.eventIdentifier || 'face_recognition_event',
      payload,
      reportedProps: payload
    })
    simDialog.result = res?.data || null
    ElMessage.success(tp('场景联动模拟评估完成'))
  } catch (err) {
    simDialog.result = { error: err?.message || String(err) }
  } finally {
    simDialog.running = false
  }
}

function openChannelDialog(row = null) {
  if (row) {
    Object.assign(channelDialog.form, {
      id: row.id,
      name: row.name,
      channelType: row.channelType || 'WEBHOOK',
      endpointUrl: row.endpointUrl || '',
      secret: '',
      hasSecret: Boolean(row.hasSecret),
      extraConfigJson: row.extraConfigJson || '',
      enabled: Number(row.enabled ?? 1)
    })
  } else {
    Object.assign(channelDialog.form, {
      id: '',
      name: '',
      channelType: 'WEBHOOK',
      endpointUrl: '',
      secret: '',
      hasSecret: false,
      extraConfigJson: '',
      enabled: 1
    })
  }
  channelDialog.visible = true
}

async function submitChannel() {
  if (!String(channelDialog.form.name || '').trim()) {
    ElMessage.warning(tp('请输入通道名称'))
    return
  }
  channelDialog.saving = true
  try {
    await saveNotificationChannel({
      ...channelDialog.form,
      id: channelDialog.form.id || undefined,
      secret: channelDialog.form.secret || undefined
    })
    ElMessage.success(tp('通知通道已保存'))
    channelDialog.visible = false
    await loadAll()
  } finally {
    channelDialog.saving = false
  }
}

async function handleTestChannel(ch) {
  testingChannelId.value = ch.id
  try {
    const res = await testNotificationChannel(ch.id)
    const d = res?.data || {}
    if (d.success) {
      ElMessage.success(`${tp('测试告警发送成功')} (HTTP ${d.statusCode || 200})`)
    } else {
      ElMessage.warning(`${tp('测试告警发送失败')}: ${d.error || '-'}`)
    }
    await loadAll()
  } finally {
    testingChannelId.value = ''
  }
}

async function handleDeleteChannel(id) {
  await ElMessageBox.confirm(tp('确认删除该通知通道吗？'), tp('删除确认'), { type: 'warning' })
  await deleteNotificationChannel(id)
  channels.value = channels.value.filter(c => c.id !== id)
  ElMessage.success(tp('通知通道已删除'))
}

async function openLogsDrawer() {
  logsDrawer.visible = true
  logsDrawer.loading = true
  try {
    const res = await listSceneLinkageLogs()
    logsDrawer.rows = Array.isArray(res?.data) ? res.data : []
  } finally {
    logsDrawer.loading = false
  }
}

onMounted(() => {
  void loadAll()
})
</script>

<style scoped>
.chip-stack {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
}

.mini-rule-chip,
.mini-action-chip {
  display: inline-block;
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 10px;
  background: #eff6ff;
  color: #1d4ed8;
}

.mini-action-chip {
  background: #ecfdf5;
  color: #047857;
}

.channel-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
}

@media (max-width: 1180px) {
  .channel-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 760px) {
  .channel-grid {
    grid-template-columns: 1fr;
  }
}

.channel-card {
  background: #ffffff;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.channel-card-top,
.channel-card-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.channel-title-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.channel-endpoint {
  font-family: Consolas, monospace;
  font-size: 12px;
  color: #475569;
  background: #f8fafc;
  padding: 8px 10px;
  border-radius: 6px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.channel-error {
  font-size: 12px;
  color: #dc2626;
  background: #fef2f2;
  padding: 6px 8px;
  border-radius: 6px;
}

.channel-actions {
  display: flex;
  align-items: center;
  gap: 6px;
}

.form-grid-2 {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 16px;
}

.builder-block {
  margin-top: 12px;
  padding: 12px 14px;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.builder-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}

.builder-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
</style>
