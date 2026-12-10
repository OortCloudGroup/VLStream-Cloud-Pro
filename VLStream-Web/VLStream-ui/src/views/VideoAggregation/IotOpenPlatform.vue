<template>
  <div class="pro-page">
    <!-- KPI Strip -->
    <div class="pro-kpi-grid cols-3">
      <div class="pro-kpi-card">
        <div class="pro-kpi-badge tone-blue"><el-icon><Key /></el-icon></div>
        <div>
          <div class="pro-kpi-label">{{ $tp('接入开放应用') }}</div>
          <div class="pro-kpi-value-row">
            <span class="pro-kpi-value">{{ apps.length }}</span>
            <span class="pro-kpi-unit">{{ $tp('个') }}</span>
          </div>
        </div>
      </div>

      <div class="pro-kpi-card">
        <div class="pro-kpi-badge tone-green"><el-icon><Connection /></el-icon></div>
        <div>
          <div class="pro-kpi-label">{{ $tp('累计开放调用') }}</div>
          <div class="pro-kpi-value-row">
            <span class="pro-kpi-value">{{ totalCalls }}</span>
            <span class="pro-kpi-unit">{{ $tp('次') }}</span>
          </div>
        </div>
      </div>

      <div class="pro-kpi-card">
        <div class="pro-kpi-badge tone-amber"><el-icon><Document /></el-icon></div>
        <div>
          <div class="pro-kpi-label">{{ $tp('安全审计记录') }}</div>
          <div class="pro-kpi-value-row">
            <span class="pro-kpi-value">{{ auditLogs.length }}</span>
            <span class="pro-kpi-unit">{{ $tp('条') }}</span>
          </div>
        </div>
      </div>
    </div>

    <!-- Apps Management -->
    <div class="pro-surface">
      <div class="pro-toolbar">
        <div class="pro-toolbar-left">
          <div class="pro-section-title">{{ $tp('HMAC-SHA256 开放应用管理') }}</div>
          <el-button class="pro-btn-primary" @click="openAppDialog()">
            <el-icon><Plus /></el-icon>
            <span>{{ $tp('创建开放应用') }}</span>
          </el-button>
        </div>
        <div class="pro-toolbar-right">
          <el-button class="pro-icon-btn" :title="$tp('刷新')" @click="loadAll">
            <el-icon><RefreshRight /></el-icon>
          </el-button>
        </div>
      </div>

      <el-table v-loading="loading" :data="apps" class="pro-table">
        <el-table-column :label="$tp('应用名称')" min-width="170">
          <template #default="{ row }">
            <div class="pro-two-line">
              <span class="pro-primary-text">{{ row.appName }}</span>
              <span class="pro-sub-text">{{ row.description || '-' }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="AppKey" min-width="190">
          <template #default="{ row }">
            <div class="key-copy-cell">
              <code>{{ row.appKey }}</code>
              <el-button link type="primary" size="small" @click="copyText(row.appKey)">{{ $tp('复制') }}</el-button>
            </div>
          </template>
        </el-table-column>
        <el-table-column :label="$tp('授权作用域')" min-width="230">
          <template #default="{ row }">
            <div class="scope-wrap">
              <span v-for="sc in parseJsonList(row.scopesJson)" :key="sc" class="pro-status-pill is-blue">
                {{ sc }}
              </span>
            </div>
          </template>
        </el-table-column>
        <el-table-column :label="$tp('QPS 限流')" width="96">
          <template #default="{ row }">{{ row.rateLimitQps || 20 }}/s</template>
        </el-table-column>
        <el-table-column :label="$tp('调用次数')" width="96" prop="callCount" />
        <el-table-column :label="$tp('状态')" width="84">
          <template #default="{ row }">
            <el-switch
              :model-value="Number(row.enabled) !== 0"
              @change="val => toggleAppEnabled(row, val)"
            />
          </template>
        </el-table-column>
        <el-table-column :label="$tp('操作')" width="240" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="selectAppForConsole(row)">{{ $tp('联调台') }}</el-button>
            <el-button link type="warning" @click="handleRotateSecret(row)">{{ $tp('轮换密钥') }}</el-button>
            <el-button link type="primary" @click="openAppDialog(row)">{{ $tp('编辑') }}</el-button>
            <el-button link type="danger" @click="handleDeleteApp(row.id)">{{ $tp('删除') }}</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- Interactive Signed Console -->
    <div class="pro-surface">
      <div class="pro-toolbar">
        <div class="pro-section-title">{{ $tp('在线 HMAC-SHA256 签名联调台') }}</div>
        <span class="pro-sub-text">{{ $tp('规范签名格式: METHOD + \\n + PATH + \\n + TIMESTAMP + \\n + NONCE + \\n + SHA256(BODY)') }}</span>
      </div>

      <div class="console-grid">
        <div class="console-col">
          <el-form label-width="96px">
            <el-form-item :label="$tp('选择应用')">
              <el-select v-model="consoleForm.appId" style="width: 100%" :placeholder="$tp('请选择开放应用')">
                <el-option v-for="a in apps" :key="a.id" :label="`${a.appName} (${a.appKey})`" :value="a.id" />
              </el-select>
            </el-form-item>
            <el-form-item :label="$tp('接口端点')">
              <el-select v-model="consoleForm.preset" style="width: 100%" @change="onConsolePresetChange">
                <el-option label="GET /open/v1/iot/products (产品目录)" value="GET:/open/v1/iot/products" />
                <el-option label="GET /open/v1/iot/devices (设备列表)" value="GET:/open/v1/iot/devices" />
                <el-option label="GET /open/v1/iot/devices/{deviceId}/shadow (设备影子)" value="GET:/open/v1/iot/devices/{deviceId}/shadow" />
                <el-option label="GET /open/v1/iot/devices/{deviceId}/telemetry (历史遥测)" value="GET:/open/v1/iot/devices/{deviceId}/telemetry" />
                <el-option label="POST /open/v1/iot/devices/{deviceId}/commands (下发指令)" value="POST:/open/v1/iot/devices/{deviceId}/commands" />
              </el-select>
            </el-form-item>
            <el-form-item v-if="consoleForm.preset.includes('{deviceId}')" :label="$tp('目标设备')">
              <el-select v-model="consoleForm.deviceId" filterable style="width: 100%" :placeholder="$tp('选择目标设备')">
                <el-option v-for="d in devices" :key="d.deviceId" :label="`${d.deviceName} (${d.deviceId})`" :value="d.deviceId" />
              </el-select>
            </el-form-item>
            <el-form-item v-if="consoleMethod === 'POST'" :label="$tp('请求 Body')">
              <div class="pro-dark-terminal" style="width: 100%">
                <el-input v-model="consoleForm.body" type="textarea" :rows="4" />
              </div>
            </el-form-item>
            <el-form-item>
              <el-button class="pro-btn-primary" :loading="consoleForm.running" @click="runSignedTest">
                {{ $tp('发起 HMAC 签名请求') }}
              </el-button>
            </el-form-item>
          </el-form>
        </div>

        <div class="console-col">
          <div class="console-result-head">
            <span class="pro-primary-text">{{ $tp('签名请求头与响应回执') }}</span>
            <span
              v-if="consoleResult"
              class="pro-status-pill"
              :class="consoleResult.statusCode === 200 ? 'is-green' : 'is-red'"
            >
              HTTP {{ consoleResult.statusCode || '—' }} · {{ consoleResult.latencyMs ?? 0 }}ms
            </span>
          </div>
          <pre class="pro-dark-terminal console-terminal">{{ consoleOutputText }}</pre>
        </div>
      </div>
    </div>

    <!-- Audit Logs -->
    <div class="pro-surface">
      <div class="pro-toolbar">
        <div class="pro-section-title">{{ $tp('Open API 调用审计日志') }}</div>
        <el-button class="pro-btn-soft" size="small" @click="refreshLogs">{{ $tp('刷新日志') }}</el-button>
      </div>
      <el-table :data="auditLogs" class="pro-table" max-height="300">
        <el-table-column prop="createdAt" :label="$tp('请求时间')" width="170" />
        <el-table-column prop="appKey" label="AppKey" width="170" />
        <el-table-column prop="httpMethod" :label="$tp('方法')" width="84" />
        <el-table-column prop="requestPath" :label="$tp('请求路径')" min-width="220" show-overflow-tooltip />
        <el-table-column :label="$tp('状态码')" width="96">
          <template #default="{ row }">
            <span
              class="pro-status-pill"
              :class="row.responseStatus === 200 ? 'is-green' : (row.responseStatus === 429 ? 'is-amber' : 'is-red')"
            >
              {{ row.responseStatus }}
            </span>
          </template>
        </el-table-column>
        <el-table-column :label="$tp('耗时')" width="84">
          <template #default="{ row }">{{ row.latencyMs ?? 0 }}ms</template>
        </el-table-column>
        <el-table-column prop="clientIp" :label="$tp('来源 IP')" width="130" />
        <el-table-column prop="errorMessage" :label="$tp('审计备注')" show-overflow-tooltip />
      </el-table>
    </div>

    <!-- Create/Edit App Dialog -->
    <el-dialog
      v-model="appDialog.visible"
      :title="appDialog.form.id ? $tp('编辑开放应用') : $tp('创建开放应用')"
      width="560px"
      class="pro-dialog"
      append-to-body
    >
      <el-form label-width="110px">
        <el-form-item :label="$tp('应用名称')" required>
          <el-input v-model="appDialog.form.appName" :placeholder="$tp('例如：智慧园区中台系统')" />
        </el-form-item>
        <el-form-item :label="$tp('授权作用域')" required>
          <el-checkbox-group v-model="appDialog.scopes">
            <el-checkbox value="iot:product:read">iot:product:read</el-checkbox>
            <el-checkbox value="iot:device:read">iot:device:read</el-checkbox>
            <el-checkbox value="iot:telemetry:read">iot:telemetry:read</el-checkbox>
            <el-checkbox value="iot:command:write">iot:command:write</el-checkbox>
          </el-checkbox-group>
        </el-form-item>
        <el-form-item :label="$tp('QPS 限流上限')">
          <el-input-number v-model="appDialog.form.rateLimitQps" :min="1" :max="1000" style="width: 100%" />
        </el-form-item>
        <el-form-item :label="$tp('IP 白名单')">
          <el-input
            v-model="appDialog.ipAllowlistText"
            :placeholder="$tp('可选：逗号分隔，如 127.0.0.1,192.168.1.10；留空不限制')"
          />
        </el-form-item>
        <el-form-item :label="$tp('应用描述')">
          <el-input v-model="appDialog.form.description" :placeholder="$tp('可选：外部系统用途说明')" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="appDialog.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" :loading="appDialog.saving" @click="submitApp">{{ $tp('确定') }}</el-button>
      </template>
    </el-dialog>

    <!-- One-Time Secret Reveal Modal -->
    <el-dialog
      v-model="secretModal.visible"
      :title="$tp('请妥善保存应用密钥（仅显示一次）')"
      width="520px"
      class="pro-dialog"
      append-to-body
    >
      <el-alert
        type="warning"
        :closable="false"
        style="margin-bottom: 14px"
        :title="$tp('关闭此窗口后系统将只保留加密密文与脱敏显示；若遗失请使用“轮换密钥”重新生成。')"
      />
      <div class="secret-box">
        <div class="secret-line">
          <span>AppKey:</span>
          <code>{{ secretModal.appKey }}</code>
          <el-button link type="primary" @click="copyText(secretModal.appKey)">{{ $tp('复制') }}</el-button>
        </div>
        <div class="secret-line">
          <span>AppSecret:</span>
          <code>{{ secretModal.rawSecret }}</code>
          <el-button link type="primary" @click="copyText(secretModal.rawSecret)">{{ $tp('复制') }}</el-button>
        </div>
      </div>
      <template #footer>
        <el-button class="pro-btn-primary" @click="secretModal.visible = false">{{ $tp('我已保存密钥') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import '@/assets/style/pro-design.scss'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Connection, Document, Key, Plus, RefreshRight } from '@element-plus/icons-vue'
import {
  createOpenApp,
  deleteOpenApp,
  listIotDevices,
  listOpenAppAuditLogs,
  listOpenApps,
  rotateOpenAppSecret,
  testOpenAppLive,
  updateOpenApp
} from '@/api/proIot'
import { translatePhrase as tp } from '@/i18n'

defineOptions({ name: 'IotOpenPlatformView' })

const loading = ref(false)
const apps = ref([])
const auditLogs = ref([])
const devices = ref([])

const totalCalls = computed(() => apps.value.reduce((sum, a) => sum + Number(a.callCount || 0), 0))

const appDialog = reactive({
  visible: false,
  saving: false,
  scopes: ['iot:product:read', 'iot:device:read', 'iot:telemetry:read'],
  ipAllowlistText: '',
  form: { id: '', appName: '', rateLimitQps: 20, description: '', enabled: 1 }
})

const secretModal = reactive({ visible: false, appKey: '', rawSecret: '' })

const consoleForm = reactive({
  appId: '',
  preset: 'GET:/open/v1/iot/devices',
  deviceId: '',
  body: JSON.stringify({ serviceIdentifier: 'ptz_stop', params: {} }, null, 2),
  running: false
})
const consoleResult = ref(null)

const consoleMethod = computed(() => consoleForm.preset.split(':')[0])
const consoleOutputText = computed(() => {
  if (!consoleResult.value) return tp('选择应用与 Open API 端点，点击“发起 HMAC 签名请求”可查看实时签名头与后端响应')
  return JSON.stringify(consoleResult.value, null, 2)
})

function parseJsonList(raw) {
  if (Array.isArray(raw)) return raw
  if (!raw) return []
  try {
    const arr = JSON.parse(raw)
    return Array.isArray(arr) ? arr : []
  } catch {
    return []
  }
}

async function copyText(val) {
  try {
    await navigator.clipboard.writeText(String(val || ''))
    ElMessage.success(tp('已复制到剪贴板'))
  } catch {
    ElMessage.info(tp('请手动复制内容'))
  }
}

async function loadAll() {
  loading.value = true
  try {
    const [aRes, lRes, dRes] = await Promise.allSettled([
      listOpenApps(),
      listOpenAppAuditLogs({ limit: 50 }),
      listIotDevices()
    ])
    if (aRes.status === 'fulfilled') {
      apps.value = Array.isArray(aRes.value?.data) ? aRes.value.data : []
      if (!consoleForm.appId && apps.value.length) consoleForm.appId = apps.value[0].id
    }
    if (lRes.status === 'fulfilled') auditLogs.value = Array.isArray(lRes.value?.data) ? lRes.value.data : []
    if (dRes.status === 'fulfilled') {
      devices.value = Array.isArray(dRes.value?.data) ? dRes.value.data : []
      if (!consoleForm.deviceId && devices.value.length) consoleForm.deviceId = devices.value[0].deviceId
    }
  } finally {
    loading.value = false
  }
}

async function refreshLogs() {
  const res = await listOpenAppAuditLogs({ limit: 50 })
  auditLogs.value = Array.isArray(res?.data) ? res.data : []
}

function openAppDialog(row = null) {
  if (row) {
    Object.assign(appDialog.form, {
      id: row.id,
      appName: row.appName,
      rateLimitQps: Number(row.rateLimitQps || 20),
      description: row.description || '',
      enabled: Number(row.enabled ?? 1)
    })
    appDialog.scopes = parseJsonList(row.scopesJson)
    appDialog.ipAllowlistText = parseJsonList(row.ipAllowlistJson).join(', ')
  } else {
    Object.assign(appDialog.form, { id: '', appName: '', rateLimitQps: 20, description: '', enabled: 1 })
    appDialog.scopes = ['iot:product:read', 'iot:device:read', 'iot:telemetry:read']
    appDialog.ipAllowlistText = ''
  }
  appDialog.visible = true
}

async function submitApp() {
  if (!String(appDialog.form.appName || '').trim()) {
    ElMessage.warning(tp('请输入应用名称'))
    return
  }
  const allowIps = appDialog.ipAllowlistText
    .split(',')
    .map(s => s.trim())
    .filter(Boolean)
  const payload = {
    appName: appDialog.form.appName.trim(),
    scopesJson: JSON.stringify(appDialog.scopes),
    ipAllowlistJson: JSON.stringify(allowIps),
    rateLimitQps: appDialog.form.rateLimitQps,
    description: appDialog.form.description,
    enabled: appDialog.form.enabled
  }
  appDialog.saving = true
  try {
    if (appDialog.form.id) {
      await updateOpenApp(appDialog.form.id, payload)
      ElMessage.success(tp('开放应用已更新'))
    } else {
      const res = await createOpenApp(payload)
      const created = res?.data || {}
      secretModal.appKey = created.app?.appKey || created.appKey || ''
      secretModal.rawSecret = created.rawSecret || ''
      secretModal.visible = true
      ElMessage.success(tp('开放应用已创建'))
    }
    appDialog.visible = false
    await loadAll()
  } finally {
    appDialog.saving = false
  }
}

async function toggleAppEnabled(row, val) {
  await updateOpenApp(row.id, { enabled: val ? 1 : 0 })
  row.enabled = val ? 1 : 0
  ElMessage.success(val ? tp('开放应用已启用') : tp('开放应用已停用'))
}

async function handleRotateSecret(row) {
  await ElMessageBox.confirm(tp('轮换后旧密钥将立即失效，确认继续吗？'), tp('轮换密钥'), { type: 'warning' })
  const res = await rotateOpenAppSecret(row.id)
  const d = res?.data || {}
  secretModal.appKey = d.app?.appKey || row.appKey
  secretModal.rawSecret = d.rawSecret || ''
  secretModal.visible = true
  ElMessage.success(tp('密钥轮换成功'))
}

async function handleDeleteApp(id) {
  await ElMessageBox.confirm(tp('确认删除该开放应用吗？'), tp('删除确认'), { type: 'warning' })
  await deleteOpenApp(id)
  apps.value = apps.value.filter(a => a.id !== id)
  ElMessage.success(tp('开放应用已删除'))
}

function selectAppForConsole(row) {
  consoleForm.appId = row.id
  ElMessage.info(`${tp('已选定联调应用')}: ${row.appName}`)
}

function onConsolePresetChange() {
  consoleResult.value = null
}

async function runSignedTest() {
  if (!consoleForm.appId) {
    ElMessage.warning(tp('请先创建或选择一个开放应用'))
    return
  }
  const [method, rawPath] = consoleForm.preset.split(':')
  const path = rawPath.replace('{deviceId}', encodeURIComponent(consoleForm.deviceId || 'cam-001'))
  consoleForm.running = true
  try {
    const res = await testOpenAppLive(consoleForm.appId, {
      method,
      path,
      body: method === 'POST' ? consoleForm.body : ''
    })
    consoleResult.value = res?.data || null
    await refreshLogs()
  } catch (err) {
    consoleResult.value = { statusCode: 400, error: err?.message || String(err) }
  } finally {
    consoleForm.running = false
  }
}

onMounted(() => {
  void loadAll()
})
</script>

<style scoped>
.key-copy-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}

.key-copy-cell code,
.secret-line code {
  background: #f1f5f9;
  padding: 2px 8px;
  border-radius: 6px;
  font-family: Consolas, monospace;
  font-size: 12px;
  color: #0f172a;
}

.scope-wrap {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.console-grid {
  display: grid;
  grid-template-columns: 1fr 1.15fr;
  gap: 18px;
}

@media (max-width: 1020px) {
  .console-grid {
    grid-template-columns: 1fr;
  }
}

.console-result-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}

.console-terminal {
  min-height: 220px;
  max-height: 300px;
  overflow: auto;
  margin: 0;
}

.secret-box {
  display: flex;
  flex-direction: column;
  gap: 12px;
  background: #f8fafc;
  padding: 14px;
  border-radius: 8px;
  border: 1px solid #e2e8f0;
}

.secret-line {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13px;
}

.secret-line span {
  width: 82px;
  font-weight: 600;
  color: #475569;
}
</style>
