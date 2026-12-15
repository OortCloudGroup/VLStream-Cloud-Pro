export const SNMP_TYPES = ['INT', 'DOUBLE', 'FLOAT', 'NUMERIC', 'BOOL', 'STRING', 'ENUM']
export const MODBUS_TYPES = ['UINT16', 'INT16', 'UINT32', 'INT32', 'FLOAT32', 'BOOL']
export const BYTE_ORDERS = ['ABCD', 'BADC', 'CDAB', 'DCBA']
export const READ_FUNCTIONS = { 1: '线圈', 2: '离散输入', 3: '保持寄存器', 4: '输入寄存器' }
export const isModbus = type => type === 'MODBUS_TCP' || type === 'MODBUS_RTU'
export const isPolling = type => isModbus(type) || type === 'SNMP'

const nativeReference = /\.(?:so|dll|dylib|exe)\b/i

export function isSafeCodecText(text) {
  return typeof text === 'string' && text.length <= 16384 && !nativeReference.test(text) &&
    !/[\x00-\x08\x0b\x0c\x0e-\x1f\x7f]/.test(text)
}

export async function readCodecText(file) {
  if (!/\.(?:json|js|lua|txt)$/i.test(file.name) || nativeReference.test(file.name) || file.size > 65536) return null
  try {
    const text = new TextDecoder('utf-8', { fatal: true }).decode(await file.arrayBuffer())
    return isSafeCodecText(text) ? text : null
  } catch {
    return null
  }
}

export function needsConfiguration(gateway) {
  if (!gateway.host?.trim()) return true
  if (!isPolling(gateway.protocolType)) return false
  return !gateway.deviceId || !gateway.port || (gateway.protocolType === 'SNMP' && !gateway.hasSnmpCommunity)
}

// Explicit fields only. Never copy runtime counters, tenant data or returned secrets to an edit form.
export function gatewayForm(type, row = {}) {
  const poll = isPolling(type)
  const defaultPort = type === 'SNMP' ? 161 : isModbus(type) ? 502 : type === 'COAP' ? 5683 : 0
  return {
    id: row.id || undefined,
    revision: row.revision,
    name: row.name || '',
    protocolType: type,
    transportMode: poll ? 'CLIENT_POLL' : 'SERVER',
    host: row.host || (poll || row.id ? '' : '127.0.0.1'),
    port: Number(row.port ?? defaultPort),
    deviceId: row.deviceId || '',
    codecId: row.codecId || '',
    slaveId: Number(row.slaveId ?? 1),
    pollIntervalSeconds: Number(row.pollIntervalSeconds ?? 30),
    snmpVersion: row.snmpVersion || 'v2c',
    snmpCommunity: '',
    frameDelimiter: row.frameDelimiter ?? (type === 'TCP' ? '\\r\\n' : ''),
    registerMappingJson: poll ? row.registerMappingJson || '[]' : ''
  }
}

export function canKeepCommunity(form, previous) {
  return form.protocolType === 'SNMP' && previous?.protocolType === 'SNMP' &&
    previous.hasSnmpCommunity === true && previous.id === form.id &&
    form.host.trim() === previous.host && form.port === previous.port
}

export function gatewayPayload(form, productId) {
  const { snmpVersion, snmpCommunity, ...rest } = form
  const payload = { ...rest, productId, host: form.host.trim(), name: form.name.trim() }
  if (form.protocolType === 'SNMP') {
    payload.snmpVersion = snmpVersion
    if (snmpCommunity) payload.snmpCommunity = snmpCommunity
  }
  return payload
}

function integer(value, min, max) {
  return Number.isInteger(value) && value >= min && value <= max
}

export function writeOptions(point, property) {
  if (property?.accessMode !== 'rw' || point.bit != null || point.enumMap != null || point.scale === 0) return []
  if (point.functionCode === 1 && property.dataType === 'BOOL' && (point.scale ?? 1) === 1 && (point.offset ?? 0) === 0) return [5, 15]
  if ((point.functionCode ?? 3) !== 3 || point.dataType === 'BOOL' || !['INT', 'DOUBLE', 'NUMERIC', 'FLOAT'].includes(property.dataType)) return []
  return point.dataType?.endsWith('32') ? [16] : [6, 16]
}

export function parsePoints(json) {
  try {
    const points = JSON.parse(json)
    if (!Array.isArray(points) || !points.every(p => p && typeof p === 'object' && !Array.isArray(p))) return null
    // Legacy point lists can contain numeric strings and lower-case type codes.
    for (const point of points) {
      for (const key of ['address', 'functionCode', 'bit', 'writeFunctionCode', 'scale', 'offset']) {
        if (typeof point[key] === 'string' && point[key].trim() && Number.isFinite(Number(point[key]))) point[key] = Number(point[key])
      }
      if (typeof point.dataType === 'string') point.dataType = point.dataType.toUpperCase()
      if (typeof point.byteOrder === 'string') point.byteOrder = point.byteOrder.toUpperCase()
    }
    return points
  } catch {
    return null
  }
}

export function writablePoints(gateway, properties) {
  if (!isModbus(gateway.protocolType)) return []
  return (parsePoints(gateway.registerMappingJson) || []).filter(point =>
    point.writeFunctionCode && writeOptions(point, properties.find(p => p.identifier === point.identifier)).includes(point.writeFunctionCode))
}

export function canWriteGateway(gateway, product, permissions) {
  return isModbus(gateway.protocolType) && gateway.status === 'RUNNING' && gateway.slaveId > 0 &&
    !!gateway.deviceId && product.status === 'PUBLISHED' && Array.isArray(permissions) &&
    (permissions.includes('*:*:*') || ['vls:iot:device:edit', 'vls:iot:product:edit'].every(p => permissions.includes(p)))
}

function validOid(value) {
  const oid = String(value || '').replace(/^\./, '')
  const parts = oid.split('.')
  return parts.length >= 2 && parts.length <= 128 && parts[0] <= 2 &&
    (parts[0] === '2' || parts[1] < 40) &&
    parts.every(n => /^(0|[1-9]\d{0,9})$/.test(n) && Number(n) <= 4294967295)
}

export function pointError(point, snmp, properties) {
  const keys = ['identifier', 'dataType', 'scale', 'offset', 'enumMap',
    ...(snmp ? ['oid'] : ['address', 'functionCode', 'byteOrder', 'bit', 'writeFunctionCode'])]
  if (Object.keys(point).some(k => !keys.includes(k))) return '点位包含不支持的字段'
  if (!/^[A-Za-z][A-Za-z0-9_]{0,63}$/.test(point.identifier || '')) return '属性标识无效'
  const prop = properties.find(p => p.identifier === point.identifier)
  if (!prop) return '请先在主表中定义该属性'
  if (['scale', 'offset'].some(k => k in point && !Number.isFinite(point[k]))) return '倍率和偏移必须为数值'
  const map = point.enumMap
  if ('enumMap' in point && (!map || typeof map !== 'object' || Array.isArray(map) ||
      Object.values(map).some(v => !['string', 'number', 'boolean'].includes(typeof v)))) return '枚举映射必须为 JSON 键值对象'
  if (snmp) {
    if (!validOid(point.oid)) return '请填写有效的数字 OID，包含实例后缀'
    if (!SNMP_TYPES.includes(point.dataType ?? 'DOUBLE')) return 'SNMP 数据类型无效'
    return ''
  }
  const fc = point.functionCode ?? 3
  if (!integer(fc, 1, 4)) return '读取功能码必须为 01 至 04'
  const type = point.dataType ?? (fc <= 2 ? 'BOOL' : 'UINT16')
  if (!MODBUS_TYPES.includes(type) || (fc <= 2 && type !== 'BOOL')) return '线圈与离散输入仅支持 BOOL，请检查数据类型'
  if (!integer(point.address, 0, type.endsWith('32') ? 65534 : 65535)) return '寄存器或开关地址超出范围'
  if (!BYTE_ORDERS.includes(point.byteOrder ?? 'ABCD')) return '字节序无效'
  if ('bit' in point && (fc <= 2 || type === 'FLOAT32' || !integer(point.bit, 0, type.endsWith('32') ? 31 : 15))) return '位号与数据类型不匹配'
  if ('writeFunctionCode' in point && point.writeFunctionCode !== 0 && !writeOptions(point, prop).includes(point.writeFunctionCode)) return '写入功能码与读写权限或映射不匹配'
  return ''
}

export function mappingError(form, properties) {
  const points = parsePoints(form.registerMappingJson)
  if (!points || !integer(points.length, 1, 256)) return '请配置 1 到 256 个点位，格式为 JSON 对象数组'
  const identifiers = new Set()
  for (const [i, point] of points.entries()) {
    const message = identifiers.has(point.identifier) ? '属性标识重复' : pointError(point, form.protocolType === 'SNMP', properties)
    if (message) return '#' + (i + 1) + ' ' + message
    identifiers.add(point.identifier)
  }
  return ''
}

export function gatewayError(form, previous, properties) {
  if (!form.name.trim()) return '请输入通道名称'
  const poll = isPolling(form.protocolType)
  if (!form.host.trim()) return '请填写主机地址'
  if (!integer(form.port, poll ? 1 : 0, 65535)) return '端口号无效'
  if (!poll) return ''
  if (!form.deviceId) return '请先绑定当前模型下的设备'
  if (!integer(form.pollIntervalSeconds, 1, 86400)) return '轮询周期应为 1 至 86400 秒'
  if (form.protocolType === 'SNMP') {
    if (!['v1', 'v2c'].includes(form.snmpVersion)) return '请选择 SNMP v1 或 v2c'
    if (!form.snmpCommunity && !canKeepCommunity(form, previous)) return '新增或更换目标时请填写 SNMP 只读团体名'
    if (form.snmpCommunity && (!form.snmpCommunity.trim() || form.snmpCommunity.startsWith('ENC:') ||
        form.snmpCommunity === '******' || new TextEncoder().encode(form.snmpCommunity).length > 255)) return '团体名无效或超过 255 字节'
  } else if (!integer(form.slaveId, 0, 255)) return '从站地址应为 0 至 255'
  return mappingError(form, properties)
}

export function simulationSample(gateway) {
  const points = parsePoints(gateway.registerMappingJson) || []
  if (gateway.protocolType === 'SNMP') {
    const values = Object.fromEntries(points.map(p => [p.oid, Object.keys(p.enumMap || {})[0] ?? (p.dataType === 'STRING' ? 'sample' : 1)]))
    return JSON.stringify(values, null, 2)
  }
  // Modbus responses contain a function code and byte count, without an address or unit ID.
  if (!points.length) return ''
  const fc = points[0].functionCode ?? 3
  const same = points.filter(p => (p.functionCode ?? 3) === fc)
  const first = Math.min(...same.map(p => p.address))
  const last = Math.max(...same.map(p => p.address + (p.dataType?.endsWith('32') ? 2 : 1)))
  const count = fc <= 2 ? Math.ceil((last - first) / 8) : (last - first) * 2
  if (!integer(count, 1, 250)) return ''
  return [fc, count, ...Array(count).fill(0)].map(n => n.toString(16).padStart(2, '0')).join(' ')
}
