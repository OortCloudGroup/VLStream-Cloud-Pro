export const TEMPLATE_PAGE_SIZE = 20
export const PLAZA_PAGE_SIZES = [20, 50, 100]

export function templatePageParams(
  { keyword, category, protocolType, mappedOnly, source, nodeScope: filterScope } = {},
  pageNum = 1,
  nodeScope = '',
  pageSize = TEMPLATE_PAGE_SIZE
) {
  const scope = String(nodeScope || filterScope || '').trim()
  const size = Number.isInteger(Number(pageSize)) && Number(pageSize) > 0 ? Math.min(100, Number(pageSize)) : TEMPLATE_PAGE_SIZE
  return {
    source: source === 'TENANT' ? 'TENANT' : 'PLAZA',
    keyword: keyword?.trim() || undefined,
    category: category || undefined,
    protocolType: protocolType || undefined,
    ...(mappedOnly ? { mappedOnly: true } : {}),
    ...(scope ? { nodeScope: scope } : {}),
    pageNum,
    pageSize: size
  }
}

export const scriptTypes = ['SANDBOX_SCRIPT', 'JSONPATH', 'TAG_RULE']

export function matchesPlazaKind(type, protocol) {
  return protocol ? type === (protocol === 'SNMP' ? 'SNMP_OID' : 'MODBUS_MAP') : scriptTypes.includes(type)
}

export function pointMapFields(form, detail, protocol) {
  const map = detail.pointMap
  if (!matchesPlazaKind(detail.codecType, protocol) || !map?.register_mappings?.length) return null
  const patch = { registerMappingJson: detail.registerMappingJson || JSON.stringify(map.register_mappings) }
  const snmp = protocol === 'SNMP'
  function fill(key, value, initial, max) {
    if ((!form[key] || Number(form[key]) === initial) && Number.isInteger(value) && value > 0 && value <= max) patch[key] = value
  }
  fill('port', map.port, snmp ? 161 : 502, 65535)
  fill('pollIntervalSeconds', map.poll_interval_seconds, 30, 86400)
  if (!snmp) fill('slaveId', map.slave_id, 1, 247)
  if (snmp && (!form.snmpVersion || form.snmpVersion === 'v2c') && ['v1', 'v2c'].includes(map.snmp_version)) {
    patch.snmpVersion = map.snmp_version
  }
  return patch
}

export function plazaCodecFields(parser) {
  return {
    name: parser.name,
    codecType: parser.codecType,
    direction: parser.direction || 'BOTH',
    scriptContent: parser.scriptContent,
    mappingJson: parser.mappingJson || '',
    sourceParserUid: parser.uid,
    sourceParserVersion: parser.version
  }
}

export function templateCapabilities(row) {
  const labels = []
  if (row.hasModbus) labels.push('寄存器映射')
  if (row.hasSnmp) labels.push('OID 映射')
  if (!labels.length && row.verifiedCodecCount > 0) labels.push('已核实解析器')
  if (row.templateSource === 'TENANT' && row.verifiedCodecCount == null && row.codecCount > 0) labels.push('解析规则')
  return labels
}

export function referenceOnly(row) {
  return !templateCapabilities(row).length && (row.templateCodecCount > 0 || row.parserVerifyStatus === 'TEMPLATE')
}
