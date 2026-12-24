export const PROTOCOL_OPTIONS = [
  { label: 'VLStream MQTT', value: 'VLS_MQTT_V3' },
  { label: 'HTTP', value: 'HTTP_JSON' },
  { label: 'Modbus TCP', value: 'MODBUS_TCP' },
  { label: 'Modbus RTU（串口转网口）', value: 'MODBUS_RTU' },
  { label: 'SNMP', value: 'SNMP' },
  { label: 'TCP', value: 'TCP' },
  { label: 'TCP JSON', value: 'TCP_JSON' },
  { label: 'UDP', value: 'UDP' },
  { label: 'CoAP', value: 'COAP' },
  { label: 'GB/T 28181 国标', value: 'GB28181' },
  { label: 'RTSP', value: 'RTSP' },
  { label: 'ONVIF', value: 'ONVIF' },
  { label: 'RTMP', value: 'RTMP' }
]

const SIDEBAR_TO_CANONICAL = {
  mqtt: 'VLS_MQTT_V3',
  mb_rtu: 'MODBUS_RTU',
  mb_tcp: 'MODBUS_TCP',
  snmp: 'SNMP',
  coap: 'COAP',
  tcp: 'TCP',
  http: 'HTTP_JSON',
  udp: 'UDP',
  tcp_json: 'TCP_JSON',
  av_vlstream: 'VLS_MQTT_V3',
  av_gb28181: 'GB28181',
  av_rtsp: 'RTSP',
  av_onvif: 'ONVIF',
  av_rtmp: 'RTMP'
}

export function mapSidebarProtocolToCanonical(sidebarKey) {
  return SIDEBAR_TO_CANONICAL[sidebarKey] || 'VLS_MQTT_V3'
}

export function mapCanonicalToSidebarProtocol(code) {
  const upper = String(code || '').trim().toUpperCase()
  return {
    VLS_MQTT_V3: 'mqtt',
    VLS_MQTT_V2: 'mqtt',
    MQTT: 'mqtt',
    HTTP_JSON: 'http',
    HTTP: 'http',
    MODBUS_TCP: 'mb_tcp',
    MODBUS_RTU: 'mb_rtu',
    MODBUS: 'mb_tcp',
    SNMP: 'snmp',
    COAP: 'coap',
    TCP: 'tcp',
    TCP_RAW: 'tcp',
    TCP_JSON: 'tcp_json',
    UDP: 'udp'
  }[upper] || 'mqtt'
}

export function normalizeProtocolValue(code) {
  if (!code) return 'VLS_MQTT_V3'
  if (code === 'TCP_RAW') return 'TCP'
  return code
}

export function getAllowedProtocolOptions(nodeType) {
  const norm = String(nodeType || 'DIRECT').trim().toUpperCase()
  if (norm === 'GATEWAY') {
    return PROTOCOL_OPTIONS.filter(option => !['GB28181', 'RTSP'].includes(option.value))
  }
  return PROTOCOL_OPTIONS
}

export function getProtocolDownlinkCapabilities(protocolType) {
  const code = String(protocolType || 'VLS_MQTT_V3').trim().toUpperCase()
  if (['VLS_MQTT_V3', 'VLS_MQTT_V2', 'MQTT'].includes(code)) {
    return {
      canWriteProperty: true,
      canInvokeService: true,
      tone: 'is-green',
      label: '支持双向控制',
      note: 'VLStream MQTT 支持可写属性下发与服务调用（离线时暂存待上线自动重发）。'
    }
  }
  if (['MODBUS', 'MODBUS_TCP', 'MODBUS_RTU'].includes(code)) {
    return {
      canWriteProperty: true,
      canInvokeService: false,
      tone: 'is-amber',
      label: '仅支持寄存器手动写入',
      note: 'Modbus 仅支持在网关运行且已授权单点 writeFunctionCode 时手动写入属性，不支持服务调用。'
    }
  }
  if (['HTTP_JSON', 'HTTP', 'SNMP'].includes(code)) {
    return {
      canWriteProperty: false,
      canInvokeService: false,
      tone: 'is-gray',
      label: '只读 / 不支持主动下行',
      note: `${code === 'SNMP' ? 'SNMP' : 'HTTP'} 仅支持只读采集或设备上行上报，平台无法主动下发属性或调用服务。`
    }
  }
  return {
    canWriteProperty: false,
    canInvokeService: false,
    tone: 'is-gray',
    label: '当前通用控制通道未接入',
    note: `${code} 协议目前仅支持上行接入/媒体适配，通用属性下发与服务调用未接入。`
  }
}

export function formatProtocol(code) {
  return {
    VLS_MQTT_V3: 'VLStream MQTT',
    VLS_MQTT_V2: 'VLStream MQTT (v2.2 兼容)',
    GB28181: 'GB/T 28181 国标',
    RTSP: 'RTSP',
    ONVIF: 'ONVIF',
    RTMP: 'RTMP',
    HTTP_JSON: 'HTTP',
    TCP_RAW: 'TCP',
    TCP: 'TCP',
    TCP_JSON: 'TCP JSON',
    UDP: 'UDP',
    COAP: 'CoAP',
    MODBUS: 'Modbus（请确认 TCP/RTU）',
    MODBUS_TCP: 'Modbus TCP',
    MODBUS_RTU: 'Modbus RTU（串口转网口）',
    SNMP: 'SNMP',
    SERIAL: '串口透传（需串口服务器）'
  }[code] || (code || '-')
}

export function formatNodeType(code) {
  return {
    DIRECT: '联网主设备',
    GATEWAY: '网关主设备',
    SUB_DEVICE: '子设备'
  }[code] || (code || '-')
}

export function formatOnlineStatus(code) {
  return {
    ONLINE: '在线',
    OFFLINE: '离线',
    UNKNOWN: '未知'
  }[code] || '未知'
}

export function formatDataType(code) {
  return {
    DOUBLE: '数值',
    FLOAT: '数值',
    NUMERIC: '数值',
    INT: '整数',
    BOOL: '开关',
    STRING: '文本',
    ENUM: '枚举',
    JSON: '对象'
  }[String(code || '').toUpperCase()] || (code || '-')
}

export function formatAccessMode(code) {
  return code === 'rw' ? '可读写' : '只读'
}

export function formatCallType(code) {
  return code === 'async' ? '异步调用' : '同步调用'
}

export function formatCycleType(code) {
  return {
    DAILY: '每天',
    EVERY_N_DAYS: '隔天',
    WEEKLY: '每周',
    MONTHLY: '每月'
  }[code] || (code || '-')
}

export function formatExecMode(code) {
  return code === 'IMMEDIATE' ? '即时任务' : '循环任务'
}

export function formatCondition(op) {
  return {
    GT: '数值高于',
    GTE: '数值高于或等于',
    LT: '数值低于',
    LTE: '数值低于或等于',
    EQ: '等于',
    NEQ: '不等于',
    CONTAINS: '包含文本',
    NOT_CONTAINS: '不包含文本',
    OUT_OF_RANGE: '超出区间'
  }[op] || (op || '-')
}

export function formatNotifyChannel(code) {
  return {
    WEB_INBOX: '站内信',
    WEBHOOK: 'Webhook',
    WECOM: '企业微信',
    DINGTALK: '钉钉机器人',
    SMTP_EMAIL: '邮件 SMTP',
    UNIFIED_MSG: '统一消息中心',
    PHONE: '电话提醒',
    SMS: '短信提醒',
    APP_MSG: '应用号消息提醒',
    TOP_BAR: '顶部通知栏消息提醒'
  }[code] || code
}

export function formatCodecType(code) {
  return {
    JSONPATH: '字段映射',
    SANDBOX_SCRIPT: '脚本解析',
    TAG_RULE: '协议标签规则',
    PROTO_TAG: '协议标签规则'
  }[code] || (code || '-')
}

export function formatCodecDirection(code) {
  return {
    BOTH: '双向',
    UP: '上行',
    UPLINK: '上行',
    DECODE: '上行',
    DOWN: '下行',
    DOWNLINK: '下行',
    ENCODE: '下行'
  }[String(code || '').toUpperCase()] || (code || '-')
}

export function countCodecLines(script) {
  const text = String(script || '').trim()
  if (!text) return 0
  return text.split(/\r?\n/).filter(line => line.trim().length > 0).length
}

export function summarizeCodecScript(script, maxLen = 110) {
  const compact = String(script || '').replace(/\s+/g, ' ').trim()
  if (!compact) return '-'
  if (compact.length <= maxLen) return compact
  return `${compact.slice(0, maxLen).trimEnd()}…`
}

export function formatDispatchStatus(code) {
  return {
    READY: '就绪',
    PUSHING: '推流中',
    STOPPED: '已停止',
    ERROR: '异常',
    PROVISIONED: '已下发生效',
    QUEUED: '排队下发中',
    QUEUED_OFFLINE: '设备离线待同步',
    PENDING_GPU_BINDING: '待分配算力',
    DISPATCHED: '已下发',
    SUCCESS: '执行成功',
    ACKED: '执行成功',
    ACTIVE: '执行成功',
    SYNCED: '已同步',
    PENDING: '待同步（设备离线）',
    UNKNOWN: '结果未确认',
    PARTIAL_FAILED: '部分失败',
    FAILED: '执行失败',
    TIMEOUT: '已超时'
  }[code] || (code || '-')
}

export function formatArchiveStatus(code) {
  return {
    ARCHIVED: '已归档',
    SKIPPED_NO_LOCAL_FILE: '无本地录像文件',
    FAILED: '归档失败'
  }[code] || (code || '-')
}

export function formatCommandType(code) {
  return {
    SERVICE_INVOKE: '远程指令',
    PROPERTY_SET: '属性设置',
    MODBUS_WRITE: 'Modbus 写入',
    SHADOW_DELTA: '状态同步'
  }[code] || (code || '-')
}

export function formatSmartRouteMode(code) {
  return {
    EDGE_OM: '端侧设备推理',
    EDGE_EVENT: '端侧事件联动',
    CLOUD_AI: '云端 AI 分析'
  }[code] || (code || '-')
}

export function formatTraitLabel(code) {
  return {
    basic_hardware: '基础硬件',
    video_stream: '音视频流',
    ptz_control: '云台控制',
    recording: '录像存储',
    edge_ai: '端侧 AI',
    ota: '远程升级'
  }[code] || code
}

export function formatMqType(type) {
  return {
    RABBITMQ: 'RabbitMQ',
    KAFKA: 'Kafka',
    MQTT: 'MQTT 桥接'
  }[String(type || '').toUpperCase()] || (type || '-')
}

export function formatExternalDbType(type) {
  return {
    MYSQL: 'MySQL',
    POSTGRESQL: 'PostgreSQL',
    SQLSERVER: 'SQL Server',
    ORACLE: 'Oracle'
  }[String(type || '').toUpperCase()] || (type || '-')
}

export function formatDbWriteMode(mode) {
  return {
    STANDARD_JSON: '标准 JSON 宽表',
    FIELD_MAPPING: '物模型字段映射'
  }[String(mode || '').toUpperCase()] || (mode || '-')
}

export function extractRouteTarget(configJson) {
  if (!configJson) return '-'
  try {
    const obj = typeof configJson === 'string' ? JSON.parse(configJson) : configJson
    if (obj?.url) return obj.url
    if (obj?.pathSuffix) return `平台存储 / ${obj.pathSuffix}`
    if (obj?.mqType) {
      const mqType = String(obj.mqType).toUpperCase()
      if (mqType === 'KAFKA') {
        return `Kafka · ${obj.bootstrapServers || '-'} / ${obj.topic || '-'}`
      }
      if (mqType === 'MQTT') {
        const scheme = obj.useTls ? 'ssl' : 'tcp'
        const port = obj.port || (obj.useTls ? 8883 : 1883)
        return `MQTT · ${scheme}://${obj.host || '-'}:${port} / ${obj.topic || '-'}`
      }
      const vhost = obj.virtualHost && obj.virtualHost !== '/' ? ` (${obj.virtualHost})` : ''
      const dest = [obj.exchange, obj.routingKey].filter(Boolean).join(' -> ') || '-'
      return `RabbitMQ · ${obj.host || '-'}:${obj.port || (obj.useTls ? 5671 : 5672)}${vhost} / ${dest}`
    }
    if (obj?.dbType) {
      const port = obj.port ? `:${obj.port}` : ''
      return `${formatExternalDbType(obj.dbType)} · ${obj.host || '-'}${port}/${obj.database || '-'} -> ${obj.tableName || '-'}`
    }
    return '-'
  } catch {
    return String(configJson)
  }
}

export function formatGatewayProtocol(type) {
  return {
    TCP: 'TCP 透传 / 分帧',
    TCP_JSON: 'TCP JSON',
    MODBUS_TCP: 'Modbus TCP',
    MODBUS_RTU: 'Modbus RTU (TCP)',
    SNMP: 'SNMP (UDP)',
    COAP: 'CoAP (UDP)',
    UDP: 'UDP 数据报网关'
  }[String(type || '').toUpperCase()] || (type || '-')
}

export function formatGatewayStatus(status, transportMode) {
  return {
    RUNNING: transportMode === 'CLIENT_POLL' ? '轮询中' : '监听中',
    STOPPED: '已停止',
    ERROR: '异常'
  }[String(status || '').toUpperCase()] || (status || '-')
}
