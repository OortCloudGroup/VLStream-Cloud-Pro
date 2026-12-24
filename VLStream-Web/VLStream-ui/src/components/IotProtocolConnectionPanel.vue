<template>
  <section class="pcp-wrap">
    <div class="pro-toolbar">
      <div class="pro-toolbar-left">
        <div class="pro-section-title">{{ panelTitle }}</div>
        <span class="pro-status-pill" :class="isModelProtocol ? 'is-green' : 'is-blue'">
          {{ isModelProtocol ? $tp('当前模型生效协议') : $tp('当前预览协议') }}
        </span>
      </div>
      <div class="pro-toolbar-right">
        <el-button class="pro-btn-soft" size="small" @click="emit('open-doc')">
          {{ $tp('查看对接文档') }}
        </el-button>
        <el-button
          v-if="isEndpointProtocol"
          class="pro-btn-primary"
          size="small"
          @click="openEditor()"
        >
          <el-icon><Plus /></el-icon>
          <span>{{ createBtnLabel }}</span>
        </el-button>
        <el-button
          v-if="isEndpointProtocol"
          class="pro-icon-btn"
          :loading="loading"
          :title="$tp('刷新')"
          @click="loadEndpoints"
        >
          <el-icon><RefreshRight /></el-icon>
        </el-button>
      </div>
    </div>

    <!-- MQTT Native Bus Overview -->
    <template v-if="canonicalProtocol === 'VLS_MQTT_V3'">
      <div class="notice-banner" style="margin-bottom: 12px">
        {{ $tp('VLStream MQTT 通过平台统一消息总线接入，无需创建独立监听端口；单设备请使用注册或重置凭据时一次性发放的设备密钥与绑定证明。') }}
      </div>
      <table class="pro-zebra-table">
        <tbody>
          <tr><td style="width: 190px">{{ $tp('上行 Topic (v3.0)') }}</td><td><code>vlstream/v3.0/dev/{deviceId}/up</code></td></tr>
          <tr><td>{{ $tp('下行 Topic (v3.0)') }}</td><td><code>vlstream/v3.0/dev/{deviceId}/down</code></td></tr>
          <tr><td>{{ $tp('兼容 Topic (v2.2)') }}</td><td><code>vlstream/v2.2/dev/{deviceId}/bus</code></td></tr>
          <tr><td>{{ $tp('支持动作') }}</td><td><code>property.report</code> / <code>raw.report</code> / <code>event.post</code> / <code>file.report</code> / <code>shadow.sync</code> / <code>service.invoke</code></td></tr>
          <tr><td>{{ $tp('已绑定设备数') }}</td><td>{{ devices.length }} {{ $tp('台') }}</td></tr>
          <tr><td>{{ $tp('生效上行 Lua 解释器') }}</td><td>{{ activeUplinkCodecLabel }}</td></tr>
          <tr><td>{{ $tp('生效下行 Lua 编码器') }}</td><td>{{ activeDownlinkCodecLabel }}</td></tr>
        </tbody>
      </table>
    </template>

    <!-- HTTP Ingestion Overview -->
    <template v-else-if="canonicalProtocol === 'HTTP_JSON'">
      <div class="notice-banner" style="margin-bottom: 12px">
        {{ $tp('HTTP 设备直接向平台接口 POST JSON 或原始报文（传 X-Payload-Format: HEX 走 Lua 解码），仅支持上行上报，不支持平台主动下行。') }}
      </div>
      <table class="pro-zebra-table">
        <tbody>
          <tr><td style="width: 190px">{{ $tp('上报接口') }}</td><td><code>POST {{ browserOrigin }}/vls/iot/ingest/http/{deviceId}</code></td></tr>
          <tr><td>{{ $tp('认证请求头') }}</td><td><code>X-Device-Secret</code> {{ $tp('或') }} <code>X-Device-Proof</code></td></tr>
          <tr><td>{{ $tp('原始报文头') }}</td><td><code>X-Payload-Format: HEX</code>（{{ $tp('可选，触发 Lua 解码') }}）</td></tr>
          <tr><td>{{ $tp('已绑定设备数') }}</td><td>{{ devices.length }} {{ $tp('台') }}</td></tr>
          <tr><td>{{ $tp('生效上行 Lua 解释器') }}</td><td>{{ activeUplinkCodecLabel }}</td></tr>
        </tbody>
      </table>
    </template>

    <!-- Real Polling & Listener Protocol Instances (Modbus TCP/RTU, SNMP, TCP, TCP_JSON, UDP, CoAP) -->
    <template v-else>
      <div class="notice-banner" style="margin-bottom: 12px">
        {{ endpointBannerText }}
      </div>

      <el-alert
        v-if="loadError"
        type="error"
        show-icon
        :closable="false"
        style="margin-bottom: 12px"
        :title="loadError"
      />

      <div v-if="incompleteCount > 0" class="notice-banner" style="margin-bottom: 10px; background: #fff7ed; color: #b45309; border-color: #fed7aa">
        {{ $tp('检测到') }} {{ incompleteCount }} {{ $tp('条从模板克隆或未完成的协议配置缺少主机、绑定设备或 SNMP 团体名，请先点击「编辑」补全后再启动。') }}
      </div>

      <el-table v-loading="loading" :data="filteredEndpoints" class="pro-table pcp-table">
        <el-table-column prop="name" :label="$tp('配置名称')" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="pcp-name-cell" :title="row.name">{{ row.name }}</span>
          </template>
        </el-table-column>
        <el-table-column :label="isPolling ? $tp('目标地址 / 绑定设备') : $tp('监听端口 / 绑定解释器')" min-width="175" show-overflow-tooltip>
          <template #default="{ row }">
            <div v-if="isPolling" class="pro-two-line">
              <span class="pro-primary-text">{{ row.host || '-' }}:{{ row.port }}<template v-if="isModbus"> · Unit {{ row.slaveId ?? 1 }}</template></span>
              <span class="pro-sub-text">{{ row.deviceId || '-' }} · {{ row.pollIntervalSeconds || 30 }}s</span>
            </div>
            <div v-else class="pro-two-line">
              <span class="pro-primary-text">{{ $tp('端口') }}: {{ row.activePort || row.port || $tp('自动分配') }}</span>
              <span class="pro-sub-text">{{ resolveCodecName(row.codecId) }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column :label="$tp('运行状态')" width="110">
          <template #default="{ row }">
            <el-tooltip v-if="isEndpointIncomplete(row) && row.status !== 'RUNNING'" :content="incompleteReason(row)" placement="top">
              <span class="pro-status-pill is-amber">{{ $tp('待补全配置') }}</span>
            </el-tooltip>
            <el-tooltip v-else :disabled="!row.lastError" :content="row.lastError || ''" placement="top">
              <span class="pro-status-pill" :class="row.status === 'RUNNING' ? 'is-green' : (row.status === 'ERROR' ? 'is-red' : 'is-gray')">
                {{ row.status === 'RUNNING' ? $tp('运行中') : (row.status === 'ERROR' ? $tp('异常') : $tp('已停止')) }}
              </span>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column :label="$tp('收包统计')" width="96">
          <template #default="{ row }">
            <div class="pro-two-line">
              <span>{{ row.receivedCount || 0 }} {{ $tp('次') }}</span>
              <span class="pro-sub-text">{{ row.lastMessageAt ? String(row.lastMessageAt).slice(5, 19) : '-' }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column :label="$tp('操作')" min-width="255" align="right" fixed="right">
          <template #default="{ row }">
            <div class="pro-row-actions">
              <el-button
                v-if="row.status !== 'RUNNING'"
                link
                type="primary"
                size="small"
                :loading="busyId === row.id"
                @click="handleStart(row)"
              >
                {{ $tp('启动') }}
              </el-button>
              <el-button
                v-else
                link
                type="warning"
                size="small"
                :loading="busyId === row.id"
                @click="handleStop(row)"
              >
                {{ $tp('停止') }}
              </el-button>
              <el-button
                v-if="isPolling"
                link
                type="primary"
                size="small"
                :loading="busyId === row.id"
                @click="handlePollNow(row)"
              >
                {{ $tp('立即采集') }}
              </el-button>
              <el-button
                v-if="isModbus && row.status === 'RUNNING'"
                link
                type="danger"
                size="small"
                @click="modbusWriteRef?.open(row)"
              >
                {{ $tp('写入') }}
              </el-button>
              <el-button link type="primary" size="small" @click="openSimulate(row)">
                {{ $tp('仿真') }}
              </el-button>
              <el-button
                link
                type="primary"
                size="small"
                :disabled="row.status === 'RUNNING'"
                @click="openEditor(row)"
              >
                {{ $tp('编辑') }}
              </el-button>
              <el-button link type="danger" size="small" @click="handleDelete(row)">
                {{ $tp('删除') }}
              </el-button>
            </div>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :description="$tp('当前协议尚未创建采集/监听实例')" :image-size="48" />
        </template>
      </el-table>
    </template>

    <!-- Create / Edit Endpoint Dialog -->
    <el-dialog
      v-model="editor.visible"
      :title="editor.form.id ? $tp('编辑协议接入配置') : createBtnLabel"
      :width="isPolling ? 'min(1080px, 95vw)' : 'min(860px, 95vw)'"
      class="pro-dialog"
      align-center
      append-to-body
      :close-on-click-modal="false"
    >
      <el-form label-width="115px">
        <el-form-item :label="$tp('配置名称')" required>
          <el-input v-model.trim="editor.form.name" maxlength="128" :placeholder="$tp('例如：车间 1 号采集任务')" />
        </el-form-item>

        <template v-if="isPolling">
          <div class="pcp-grid-2">
            <el-form-item :label="$tp('绑定设备')" required>
              <el-select v-model="editor.form.deviceId" filterable style="width: 100%" :placeholder="$tp('请选择当前模型下的设备')">
                <el-option v-for="d in devices" :key="d.deviceId" :label="`${d.deviceName} (${d.deviceId})`" :value="d.deviceId" />
              </el-select>
            </el-form-item>
            <el-form-item :label="$tp('轮询周期 (秒)')" required>
              <el-input-number v-model="editor.form.pollIntervalSeconds" :min="1" :max="86400" style="width: 100%" />
            </el-form-item>
          </div>
          <div class="pcp-grid-2">
            <el-form-item :label="$tp('目标主机 IP')" required>
              <el-input v-model.trim="editor.form.host" :placeholder="canonicalProtocol === 'MODBUS_RTU' ? $tp('串口服务器 IP 地址') : '192.168.1.50'" />
            </el-form-item>
            <el-form-item :label="$tp('端口')" required>
              <el-input-number v-model="editor.form.port" :min="1" :max="65535" style="width: 100%" />
            </el-form-item>
          </div>

          <template v-if="isSnmp">
            <div class="pcp-grid-2">
              <el-form-item label="SNMP 版本">
                <el-select v-model="editor.form.snmpVersion" style="width: 100%">
                  <el-option label="v2c" value="v2c" />
                  <el-option label="v1" value="v1" />
                </el-select>
              </el-form-item>
              <el-form-item label="Community">
                <el-input
                  v-model="editor.form.snmpCommunity"
                  show-password
                  :placeholder="editor.form.hasSnmpCommunity ? $tp('已配置，留空保持不变') : $tp('请输入 SNMP 团体名')"
                />
              </el-form-item>
            </div>
          </template>
          <template v-else>
            <el-form-item :label="$tp('从站地址 (Unit)')">
              <el-input-number v-model="editor.form.slaveId" :min="1" :max="247" />
            </el-form-item>
          </template>

          <div class="point-map-tools">
            <el-button type="primary" plain size="small" @click="pickerOpen = true">{{ $tp('从开发广场选用点表') }}</el-button>
            <el-alert v-if="mapNotice" :type="mapNotice.type" :title="mapNotice.title" show-icon :closable="false" />
          </div>
          <IotPointMappings
            v-model="editor.form.registerMappingJson"
            :properties="tslProperties"
            :snmp="isSnmp"
          />
        </template>

        <template v-else>
          <div class="pcp-grid-2">
            <el-form-item :label="$tp('监听端口')">
              <el-input-number v-model="editor.form.port" :min="0" :max="65535" style="width: 100%" />
              <div class="hint-caption">{{ $tp('填 0 表示启动时由系统自动分配可用端口') }}</div>
            </el-form-item>
            <el-form-item :label="$tp('默认设备（可选）')">
              <el-select v-model="editor.form.deviceId" clearable filterable style="width: 100%" :placeholder="$tp('报文不含 deviceId 时归属此设备')">
                <el-option v-for="d in devices" :key="d.deviceId" :label="`${d.deviceName} (${d.deviceId})`" :value="d.deviceId" />
              </el-select>
            </el-form-item>
          </div>
          <div class="pcp-grid-2">
            <el-form-item v-if="canonicalProtocol.startsWith('TCP')" :label="$tp('帧分隔符')">
              <el-input v-model="editor.form.frameDelimiter" placeholder="\\n 或 0D0A" />
            </el-form-item>
            <el-form-item :label="$tp('绑定上行解释器')">
              <el-select v-model="editor.form.codecId" clearable style="width: 100%" :placeholder="$tp('留空则使用当前生效上行解释器')">
                <el-option v-for="c in uplinkCodecs" :key="c.id" :label="`${c.name} (${c.codecType})`" :value="c.id" />
              </el-select>
            </el-form-item>
          </div>
        </template>
      </el-form>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="editor.visible = false">{{ $tp('取消') }}</el-button>
        <el-button class="pro-btn-confirm" :loading="editor.saving" @click="saveEditor">{{ $tp('保存配置') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="pickerOpen" :title="`${$tp('从开发广场选用点表')} · ${pointProtocol}`"
      width="min(1220px, 94vw)" class="pro-dialog" append-to-body align-center destroy-on-close>
      <IotPlazaParserPicker v-if="pickerOpen" :point-protocol="pointProtocol" :prefer-thing-model-uid="preferThingModelUid"
        @select="applyPointMap" />
    </el-dialog>

    <!-- Protocol Simulation Dialog -->
    <el-dialog
      v-model="sim.visible"
      :title="`${$tp('协议仿真')} · ${sim.endpoint?.name || ''}`"
      width="min(620px, 94vw)"
      class="pro-dialog"
      append-to-body
    >
      <el-alert
        type="warning"
        show-icon
        :closable="false"
        style="margin-bottom: 12px"
        :title="$tp('提示：协议仿真会调用真实采集入库链路，可能更新所选设备影子、遥测与触发告警，请选择测试设备！')"
      />
      <el-form label-width="100px">
        <el-form-item :label="$tp('目标设备')" required>
          <el-select v-model="sim.deviceId" filterable style="width: 100%">
            <el-option v-for="d in devices" :key="d.deviceId" :label="`${d.deviceName} (${d.deviceId})`" :value="d.deviceId" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$tp('报文格式')">
          <el-select v-model="sim.payloadFormat" style="width: 180px">
            <el-option v-if="isSnmp" label="SNMP_JSON" value="SNMP_JSON" />
            <template v-else-if="isModbus">
              <el-option label="MODBUS_HEX" value="MODBUS_HEX" />
            </template>
            <template v-else>
              <el-option label="JSON" value="JSON" />
              <el-option label="HEX" value="HEX" />
              <el-option label="ASCII" value="ASCII" />
            </template>
          </el-select>
        </el-form-item>
        <el-form-item :label="$tp('模拟载荷')" required>
          <el-input v-model="sim.payload" type="textarea" :rows="5" :placeholder="simPlaceholder" />
        </el-form-item>
      </el-form>
      <pre v-if="sim.result" class="pro-dark-terminal" style="margin-top: 10px">{{ JSON.stringify(sim.result, null, 2) }}</pre>
      <template #footer>
        <el-button class="pro-btn-cancel" @click="sim.visible = false">{{ $tp('关闭') }}</el-button>
        <el-button class="pro-btn-confirm" :loading="sim.running" @click="runSimulation">{{ $tp('执行仿真') }}</el-button>
      </template>
    </el-dialog>

    <IotModbusWriteDialog ref="modbusWriteRef" :properties="tslProperties" />
  </section>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, RefreshRight } from '@element-plus/icons-vue'
import {
  listIotGateways,
  saveIotGateway,
  deleteIotGateway,
  startIotGateway,
  stopIotGateway,
  pollIotGatewayNow,
  simulateIotGateway
} from '@/api/proIot'
import IotPointMappings from '@/views/VideoAggregation/IotPointMappings.vue'
import IotPlazaParserPicker from '@/views/VideoAggregation/IotPlazaParserPicker.vue'
import { pointMapFields } from '@/utils/iotTemplateLibrary.mjs'
import IotModbusWriteDialog from '@/views/VideoAggregation/IotModbusWriteDialog.vue'
import { translatePhrase as tp } from '@/i18n'

const props = defineProps({
  preferThingModelUid: String,
  productId: { type: String, required: true },
  canonicalProtocol: { type: String, required: true },
  modelProtocolType: { type: String, default: '' },
  devices: { type: Array, default: () => [] },
  codecs: { type: Array, default: () => [] },
  tslProperties: { type: Array, default: () => [] }
})

const emit = defineEmits(['open-doc'])

const loading = ref(false)
const loadError = ref('')
const busyId = ref('')
const allEndpoints = ref([])
const modbusWriteRef = ref(null)

const browserOrigin = computed(() => (typeof window !== 'undefined' && window.location?.origin ? window.location.origin : 'https://<host>'))
const isModelProtocol = computed(() => {
  const m = String(props.modelProtocolType || '').toUpperCase()
  const c = String(props.canonicalProtocol || '').toUpperCase()
  return m === c || (m === 'VLS_MQTT_V2' && c === 'VLS_MQTT_V3') || (m === 'TCP_RAW' && c === 'TCP')
})
const isEndpointProtocol = computed(() =>
  ['MODBUS_TCP', 'MODBUS_RTU', 'SNMP', 'TCP', 'TCP_JSON', 'UDP', 'COAP'].includes(props.canonicalProtocol)
)
const isModbus = computed(() => ['MODBUS_TCP', 'MODBUS_RTU'].includes(props.canonicalProtocol))
const isSnmp = computed(() => props.canonicalProtocol === 'SNMP')
const isPolling = computed(() => isModbus.value || isSnmp.value)

const panelTitle = computed(() => ({
  VLS_MQTT_V3: tp('VLStream MQTT 接入说明'),
  HTTP_JSON: tp('HTTP 上报接入说明'),
  MODBUS_TCP: tp('Modbus TCP 采集配置'),
  MODBUS_RTU: tp('Modbus RTU 采集配置（串口转网口）'),
  SNMP: tp('SNMP v1/v2c 轮询配置'),
  TCP: tp('TCP 监听与分帧配置'),
  TCP_JSON: tp('TCP JSON 监听配置'),
  UDP: tp('UDP 数据报监听配置'),
  COAP: tp('CoAP 服务监听配置')
}[props.canonicalProtocol] || tp('协议接入配置')))

const createBtnLabel = computed(() => isPolling.value ? tp('新增采集任务') : tp('新增监听服务'))

const endpointBannerText = computed(() => {
  if (props.canonicalProtocol === 'MODBUS_RTU') {
    return tp('Modbus RTU 采集通过 TCP/IP 连接串口服务器 / DTU 透明转发，不支持云端直接打开本地 COM 口。')
  }
  if (props.canonicalProtocol === 'SNMP') {
    return tp('SNMP v1/v2c 仅支持只读 UDP GET 轮询（默认 161 端口），团体名由服务端加密存储，编辑时留空保持原值。')
  }
  if (props.canonicalProtocol === 'MODBUS_TCP') {
    return tp('Modbus TCP 支持 FC01–FC04 周期轮询；仅运行中且显式授权可写的寄存器支持手动写入（FC05/06/15/16）。')
  }
  return tp('支持在本页创建、启停并实时查看收包状态；若启用 Lua 上行解释器，收到的原始帧会先经过 Lua 沙箱解码。')
})

const filteredEndpoints = computed(() =>
  (allEndpoints.value || []).filter(item => String(item.protocolType || '').toUpperCase() === props.canonicalProtocol)
)

const uplinkCodecs = computed(() =>
  (props.codecs || []).filter(c => !['DOWN', 'DOWNLINK', 'ENCODE'].includes(String(c.direction || '').toUpperCase()))
)

const activeUplinkCodecLabel = computed(() => {
  const found = uplinkCodecs.value.find(c => Number(c.enabled) !== 0)
  return found ? `${found.name} (${found.codecType})` : tp('未启用（标准 JSON 直通）')
})

const activeDownlinkCodecLabel = computed(() => {
  const found = (props.codecs || []).find(
    c => Number(c.enabled) !== 0 && ['DOWN', 'DOWNLINK', 'ENCODE', 'BOTH'].includes(String(c.direction || '').toUpperCase())
  )
  return found ? `${found.name} (${found.codecType})` : tp('未启用（标准 JSON 信封）')
})

const simPlaceholder = computed(() => {
  if (isSnmp.value) return '{"1.3.6.1.2.1.1.3.0": 12345}'
  if (isModbus.value) return '03 04 01 09 02 58'
  return '{"deviceId":"<your-device-id>","properties":{"temperature":25.5}}'
})

const editor = reactive({
  visible: false,
  saving: false,
  form: {
    id: '',
    revision: null,
    name: '',
    deviceId: '',
    host: '',
    port: 502,
    slaveId: 1,
    pollIntervalSeconds: 30,
    snmpVersion: 'v2c',
    snmpCommunity: '',
    hasSnmpCommunity: false,
    frameDelimiter: '\\n',
    codecId: '',
    registerMappingJson: '[]'
  }
})

const sim = reactive({
  visible: false,
  running: false,
  endpoint: null,
  deviceId: '',
  payloadFormat: 'JSON',
  payload: '',
  result: null
})

function resolveCodecName(codecId) {
  if (!codecId) return tp('跟随当前生效上行解释器')
  const match = (props.codecs || []).find(c => c.id === codecId)
  return match ? match.name : codecId
}

async function loadEndpoints() {
  if (!props.productId) return
  loading.value = true
  loadError.value = ''
  try {
    const res = await listIotGateways(props.productId)
    allEndpoints.value = Array.isArray(res?.data) ? res.data : []
  } catch (err) {
    loadError.value = err?.response?.data?.msg || err?.message || tp('加载协议接入配置失败')
    allEndpoints.value = []
  } finally {
    loading.value = false
  }
}

const pickerOpen = ref(false)
const mapNotice = ref(null)
const pointProtocol = computed(() => isSnmp.value ? 'SNMP' : 'MODBUS')

function applyPointMap(detail) {
  const patch = pointMapFields(editor.form, detail, pointProtocol.value)
  if (!patch) return ElMessage.warning(tp('点表与当前协议不匹配'))
  Object.assign(editor.form, patch)
  const source = detail.sourceReference || detail.name
  const verified = detail.verifyStatus === 'VERIFIED'
  const label = verified ? '已核实' : detail.verifyStatus === 'TEMPLATE' ? '参考模板' : '自定义'
  mapNotice.value = {
    type: verified ? 'success' : label === '参考模板' ? 'warning' : 'info',
    title: `${tp('已选用')}${tp(label)}${tp('点表')}（${tp('来源')}：${source}）${verified ? '' : tp('，接入真机前请核对实际 OID / 寄存器地址与倍率。')}`
  }
  pickerOpen.value = false
}

function openEditor(row = null) {
  mapNotice.value = null
  const defaultPort = isSnmp.value ? 161 : (isModbus.value ? 502 : (props.canonicalProtocol === 'COAP' ? 5683 : 0))
  editor.form = row
    ? {
        id: row.id,
        revision: row.revision,
        name: row.name || '',
        deviceId: row.deviceId || '',
        host: row.host || '',
        port: row.port ?? defaultPort,
        slaveId: row.slaveId ?? 1,
        pollIntervalSeconds: row.pollIntervalSeconds ?? 30,
        snmpVersion: row.snmpVersion || 'v2c',
        snmpCommunity: '',
        hasSnmpCommunity: Boolean(row.hasSnmpCommunity),
        frameDelimiter: row.frameDelimiter || '',
        codecId: row.codecId || '',
        registerMappingJson: row.registerMappingJson || '[]'
      }
    : {
        id: '',
        revision: null,
        name: '',
        deviceId: props.devices?.[0]?.deviceId || '',
        host: '',
        port: defaultPort,
        slaveId: 1,
        pollIntervalSeconds: 30,
        snmpVersion: 'v2c',
        snmpCommunity: '',
        hasSnmpCommunity: false,
        frameDelimiter: props.canonicalProtocol.startsWith('TCP') ? '\\n' : '',
        codecId: '',
        registerMappingJson: '[]'
      }
  editor.visible = true
}

async function saveEditor() {
  if (!editor.form.name) {
    ElMessage.warning(tp('请填写配置名称'))
    return
  }
  if (isPolling.value && (!editor.form.deviceId || !editor.form.host)) {
    ElMessage.warning(tp('轮询协议请先选择绑定设备并填写目标主机 IP'))
    return
  }
  editor.saving = true
  try {
    const payload = {
      id: editor.form.id || undefined,
      revision: editor.form.revision ?? undefined,
      productId: props.productId,
      name: editor.form.name,
      protocolType: props.canonicalProtocol,
      transportMode: isPolling.value ? 'CLIENT_POLL' : 'SERVER',
      deviceId: editor.form.deviceId || undefined,
      host: isPolling.value ? editor.form.host : undefined,
      port: Number(editor.form.port ?? 0),
      slaveId: isModbus.value ? Number(editor.form.slaveId ?? 1) : undefined,
      pollIntervalSeconds: isPolling.value ? Number(editor.form.pollIntervalSeconds ?? 30) : undefined,
      snmpVersion: isSnmp.value ? editor.form.snmpVersion : undefined,
      snmpCommunity: isSnmp.value && editor.form.snmpCommunity ? editor.form.snmpCommunity : undefined,
      frameDelimiter: props.canonicalProtocol.startsWith('TCP') ? editor.form.frameDelimiter : undefined,
      codecId: !isPolling.value ? (editor.form.codecId || undefined) : undefined,
      registerMappingJson: isPolling.value ? (editor.form.registerMappingJson || '[]') : undefined
    }
    await saveIotGateway(payload)
    ElMessage.success(tp('协议接入配置已保存'))
    editor.visible = false
    await loadEndpoints()
  } finally {
    editor.saving = false
  }
}

function isEndpointIncomplete(row) {
  if (!row || !isPolling.value) return false
  if (!String(row.deviceId || '').trim() || !String(row.host || '').trim()) return true
  if (isSnmp.value && !row.hasSnmpCommunity) return true
  return false
}

function incompleteReason(row) {
  const missing = []
  if (!String(row?.deviceId || '').trim()) missing.push('绑定设备')
  if (!String(row?.host || '').trim()) missing.push('目标主机 IP')
  if (isSnmp.value && !row?.hasSnmpCommunity) missing.push('SNMP 团体名')
  return missing.length ? `缺少: ${missing.join('、')}` : ''
}

const incompleteCount = computed(() => filteredEndpoints.value.filter(isEndpointIncomplete).length)

async function handleStart(row) {
  if (isEndpointIncomplete(row)) {
    ElMessage.warning(`${tp('请先补全配置后再启动')}（${incompleteReason(row)}）`)
    openEditor(row)
    return
  }
  busyId.value = row.id
  try {
    await startIotGateway(row.id)
    ElMessage.success(tp('已启动'))
    await loadEndpoints()
  } catch (err) {
    ElMessage.error(err?.response?.data?.msg || err?.message || tp('启动失败'))
    await loadEndpoints()
  } finally {
    busyId.value = ''
  }
}

async function handleStop(row) {
  busyId.value = row.id
  try {
    await stopIotGateway(row.id)
    ElMessage.success(tp('已停止'))
    await loadEndpoints()
  } finally {
    busyId.value = ''
  }
}

async function handlePollNow(row) {
  busyId.value = row.id
  try {
    const res = await pollIotGatewayNow(row.id)
    ElMessage.success(tp('单次采集完成'))
    sim.endpoint = row
    sim.result = res?.data || null
    sim.deviceId = row.deviceId || ''
    sim.payloadFormat = isSnmp.value ? 'SNMP_JSON' : 'MODBUS_HEX'
    sim.payload = ''
    sim.visible = true
    await loadEndpoints()
  } catch (err) {
    ElMessage.error(err?.response?.data?.msg || err?.message || tp('单次采集失败'))
    await loadEndpoints()
  } finally {
    busyId.value = ''
  }
}

async function handleDelete(row) {
  try {
    await ElMessageBox.confirm(
      `${tp('确定删除配置')}「${row.name}」${tp('吗？删除前将自动停止对应监听或轮询。')}`,
      tp('删除确认'),
      { type: 'warning', confirmButtonText: tp('确认删除'), cancelButtonText: tp('取消') }
    )
  } catch {
    return
  }
  busyId.value = row.id
  try {
    await deleteIotGateway(row.id)
    ElMessage.success(tp('已删除'))
    await loadEndpoints()
  } finally {
    busyId.value = ''
  }
}

function openSimulate(row) {
  sim.endpoint = row
  sim.deviceId = row.deviceId || props.devices?.[0]?.deviceId || ''
  sim.payloadFormat = isSnmp.value ? 'SNMP_JSON' : (isModbus.value ? 'MODBUS_HEX' : 'JSON')
  sim.payload = isSnmp.value
    ? '{}'
    : (isModbus.value ? '03 04 01 09 02 58' : JSON.stringify({ deviceId: sim.deviceId || '<your-device-id>', properties: {} }, null, 2))
  sim.result = null
  sim.visible = true
}

async function runSimulation() {
  if (!sim.endpoint?.id || !sim.deviceId) {
    ElMessage.warning(tp('请选择仿真目标设备'))
    return
  }
  sim.running = true
  try {
    const res = await simulateIotGateway(sim.endpoint.id, {
      deviceId: sim.deviceId,
      payloadFormat: sim.payloadFormat,
      payload: sim.payload
    })
    sim.result = res?.data || null
    ElMessage.success(tp('仿真完成'))
    await loadEndpoints()
  } catch (err) {
    sim.result = { error: err?.response?.data?.msg || err?.message || String(err) }
  } finally {
    sim.running = false
  }
}

watch(() => props.productId, () => {
  if (props.productId && isEndpointProtocol.value) {
    void loadEndpoints()
  }
}, { immediate: true })

watch(() => props.canonicalProtocol, () => {
  if (props.productId && isEndpointProtocol.value) {
    void loadEndpoints()
  }
})
</script>

<style scoped>
.point-map-tools { display: grid; justify-items: start; gap: 8px; margin-bottom: 10px; overflow-wrap: anywhere; grid-template-columns: minmax(0, 1fr); }
.pcp-wrap {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.pcp-name-cell {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.pcp-table :deep(.cell) {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.pcp-grid-2 {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

@media (max-width: 760px) {
  .pcp-name-cell {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.pcp-table :deep(.cell) {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.pcp-grid-2 {
    grid-template-columns: 1fr;
  }
}
</style>
