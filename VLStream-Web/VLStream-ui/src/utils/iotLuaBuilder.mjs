function crc16Bytes(bytes) {
  let c = 0xFFFF
  for (const v of bytes) {
    c ^= v & 0xFF
    for (let i = 0; i < 8; i++) c = (c & 1) ? ((c >>> 1) ^ 0xA001) : (c >>> 1)
  }
  return [c & 0xFF, (c >>> 8) & 0xFF]
}

export const HEX_TYPES = [
  { value: 'uint8', label: 'UINT8 无符号', bytes: 1 },
  { value: 'int8', label: 'INT8 有符号', bytes: 1 },
  { value: 'uint16be', label: 'UINT16 大端 AB', bytes: 2 },
  { value: 'uint16le', label: 'UINT16 小端 BA', bytes: 2 },
  { value: 'int16be', label: 'INT16 大端 AB', bytes: 2 },
  { value: 'int16le', label: 'INT16 小端 BA', bytes: 2 },
  { value: 'uint32be', label: 'UINT32 大端 ABCD', bytes: 4 },
  { value: 'uint32le', label: 'UINT32 小端 DCBA', bytes: 4 },
  { value: 'int32be', label: 'INT32 大端 ABCD', bytes: 4 },
  { value: 'int32le', label: 'INT32 小端 DCBA', bytes: 4 },
  { value: 'float32be', label: 'FLOAT32 大端 ABCD', bytes: 4 },
  { value: 'float32le', label: 'FLOAT32 小端 DCBA', bytes: 4 },
  { value: 'float32badc', label: 'FLOAT32 BADC', bytes: 4 },
  { value: 'float32cdab', label: 'FLOAT32 CDAB', bytes: 4 },
  { value: 'bit', label: 'BIT 状态位', bytes: 1 }
]

export const ENCODE_TYPES = [
  { value: 'uint8', label: 'UINT8 (1字节)' },
  { value: 'int8', label: 'INT8 (1字节)' },
  { value: 'uint16be', label: 'UINT16 大端 (2字节)' },
  { value: 'uint16le', label: 'UINT16 小端 (2字节)' },
  { value: 'int16be', label: 'INT16 大端 (2字节)' },
  { value: 'int16le', label: 'INT16 小端 (2字节)' },
  { value: 'uint32be', label: 'UINT32 大端 (4字节)' },
  { value: 'uint32le', label: 'UINT32 小端 (4字节)' },
  { value: 'float32be', label: 'FLOAT32 大端 (4字节)' },
  { value: 'float32le', label: 'FLOAT32 小端 (4字节)' }
]

export const LUA_PRESETS = [
  {
    key: 'HEX_SENSOR',
    label: 'HEX 二进制帧（温湿度 + 告警位）',
    direction: 'DECODE',
    sourceFormat: 'HEX',
    codecName: '温湿度二进制 Lua 解析',
    checkHeader: true,
    headerHex: '55 00',
    checkCrc16: true,
    delimiter: ',',
    headerText: '',
    blocks: [
      { uid: 'b1', kind: 'extract', identifier: 'temperature', label: '温度', dataType: 'int16be', offset: 3, bitIndex: 0, scale: 0.1, offsetVal: 0, decimals: 1 },
      { uid: 'b2', kind: 'extract', identifier: 'humidity', label: '湿度', dataType: 'uint16be', offset: 5, bitIndex: 0, scale: 0.1, offsetVal: 0, decimals: 1 },
      { uid: 'b3', kind: 'extract', identifier: 'status_raw', label: '状态字', dataType: 'uint8', offset: 7, bitIndex: 0, scale: 1, offsetVal: 0, decimals: 0 },
      { uid: 'b4', kind: 'condition', sourceField: 'status_raw', op: '==', compareValue: '1', targetField: 'alarm_flag', thenValue: 'true', elseValue: 'false' }
    ]
  },
  {
    key: 'ASCII_CSV',
    label: 'ASCII 分隔帧（逗号报文）',
    direction: 'DECODE',
    sourceFormat: 'ASCII',
    codecName: 'ASCII 分隔帧 Lua 解析',
    checkHeader: false,
    headerHex: '',
    checkCrc16: false,
    delimiter: ',',
    headerText: '#AA',
    blocks: [
      { uid: 'a1', kind: 'extract', identifier: 'temperature', label: '温度', valueType: 'number', index: 2, scale: 1, offsetVal: 0, decimals: 1 },
      { uid: 'a2', kind: 'extract', identifier: 'humidity', label: '湿度', valueType: 'number', index: 3, scale: 1, offsetVal: 0, decimals: 1 },
      { uid: 'a3', kind: 'condition', sourceField: 'temperature', op: '>', compareValue: '35', targetField: 'overheat', thenValue: 'true', elseValue: 'false' }
    ]
  },
  {
    key: 'JSON_PAYLOAD',
    label: 'JSON 报文字段映射',
    direction: 'DECODE',
    sourceFormat: 'JSON',
    codecName: 'JSON 报文 Lua 解析',
    checkHeader: false,
    headerHex: '',
    checkCrc16: false,
    delimiter: ',',
    headerText: '',
    blocks: [
      { uid: 'j1', kind: 'extract', identifier: 'temperature', label: '温度', jsonPath: 'payload.temp', valueType: 'number', scale: 1, offsetVal: 0, decimals: 1 },
      { uid: 'j2', kind: 'extract', identifier: 'humidity', label: '湿度', jsonPath: 'payload.hum', valueType: 'number', scale: 1, offsetVal: 0, decimals: 1 }
    ]
  },
  {
    key: 'DOWNLINK_HEX_CMD',
    label: '下行控制指令 HEX 编码',
    direction: 'ENCODE',
    targetFormat: 'HEX',
    codecName: '下行控制指令 HEX 编码',
    headerHex: '55 00',
    appendCrc16: true,
    encodeBlocks: [
      { uid: 'e1', identifier: 'cmd_code', label: '命令码', dataType: 'uint8', defaultValue: '1', scale: 1 },
      { uid: 'e2', identifier: 'target_temp', label: '目标温度', dataType: 'int16be', defaultValue: '26.5', scale: 10 }
    ]
  }
]

let uidCounter = 1
function nextUid(prefix = 'blk') {
  return `${prefix}-${Date.now()}-${uidCounter++}`
}

function sanitizeIdent(raw, fallback = 'field_1') {
  const cleaned = String(raw || '').trim().replace(/[^A-Za-z0-9_]/g, '_')
  if (!cleaned) return fallback
  return /^[0-9]/.test(cleaned) ? `f_${cleaned}` : cleaned
}

function luaString(str) {
  return `'${String(str ?? '').replace(/\\/g, '\\\\').replace(/'/g, "\\'").replace(/\r/g, '\\r').replace(/\n/g, '\\n')}'`
}

function parseHexBytes(hexStr) {
  const clean = String(hexStr || '').replace(/[^0-9a-fA-F]/g, '')
  if (!clean || clean.length % 2 !== 0) return []
  const out = []
  for (let i = 0; i < clean.length; i += 2) {
    out.push(parseInt(clean.slice(i, i + 2), 16))
  }
  return out
}

function bytesToSpacedHex(bytes) {
  return bytes.map(b => (b & 0xFF).toString(16).toUpperCase().padStart(2, '0')).join(' ')
}

function mapTslDataTypeToHex(dataType) {
  const t = String(dataType || '').toUpperCase()
  if (t === 'BOOL') return 'bit'
  if (t === 'FLOAT' || t === 'DOUBLE') return 'float32be'
  if (t === 'INT') return 'int16be'
  return 'uint16be'
}

export function createDefaultLuaBuilderState(tslProperties = []) {
  const preset = LUA_PRESETS[0]
  return {
    codecId: '',
    codecName: preset.codecName,
    direction: preset.direction,
    sourceFormat: preset.sourceFormat,
    targetFormat: 'HEX',
    checkHeader: preset.checkHeader,
    headerHex: preset.headerHex,
    checkCrc16: preset.checkCrc16,
    delimiter: preset.delimiter,
    headerText: preset.headerText,
    appendCrc16: true,
    blocks: preset.blocks.map(b => ({ ...b })),
    encodeBlocks: LUA_PRESETS[3].encodeBlocks.map(b => ({ ...b })),
    availableProps: Array.isArray(tslProperties) ? tslProperties : []
  }
}

export function applyLuaPreset(state, presetKey) {
  const preset = LUA_PRESETS.find(p => p.key === presetKey)
  if (!preset) return state
  state.codecName = preset.codecName
  state.direction = preset.direction
  if (preset.direction === 'ENCODE') {
    state.targetFormat = preset.targetFormat || 'HEX'
    state.headerHex = preset.headerHex || '55 00'
    state.appendCrc16 = preset.appendCrc16 !== false
    state.encodeBlocks = (preset.encodeBlocks || []).map(b => ({ ...b, uid: nextUid('enc') }))
  } else {
    state.sourceFormat = preset.sourceFormat || 'HEX'
    state.checkHeader = Boolean(preset.checkHeader)
    state.headerHex = preset.headerHex || ''
    state.checkCrc16 = Boolean(preset.checkCrc16)
    state.delimiter = preset.delimiter || ','
    state.headerText = preset.headerText || ''
    state.blocks = (preset.blocks || []).map(b => ({ ...b, uid: nextUid('blk') }))
  }
  return state
}

export function createExtractBlock(prop = null, sourceFormat = 'HEX', existingBlocks = []) {
  const identifier = sanitizeIdent(prop?.identifier || `field_${existingBlocks.length + 1}`)
  const label = prop?.name || identifier
  if (sourceFormat === 'ASCII') {
    const used = existingBlocks.filter(b => b.kind === 'extract').map(b => Number(b.index) || 0)
    const nextIdx = (used.length ? Math.max(...used) : 1) + 1
    return {
      uid: nextUid('blk'),
      kind: 'extract',
      identifier,
      label,
      valueType: prop?.dataType === 'STRING' ? 'string' : (prop?.dataType === 'BOOL' ? 'bool' : 'number'),
      index: nextIdx,
      scale: 1,
      offsetVal: 0,
      decimals: 1
    }
  }
  if (sourceFormat === 'JSON') {
    return {
      uid: nextUid('blk'),
      kind: 'extract',
      identifier,
      label,
      jsonPath: `payload.${identifier}`,
      valueType: prop?.dataType === 'STRING' ? 'string' : (prop?.dataType === 'BOOL' ? 'bool' : 'number'),
      scale: 1,
      offsetVal: 0,
      decimals: 1
    }
  }
  let nextOffset = 1
  for (const b of existingBlocks) {
    if (b.kind !== 'extract') continue
    const meta = HEX_TYPES.find(t => t.value === b.dataType) || HEX_TYPES[0]
    nextOffset = Math.max(nextOffset, (Number(b.offset) || 1) + meta.bytes)
  }
  return {
    uid: nextUid('blk'),
    kind: 'extract',
    identifier,
    label,
    dataType: mapTslDataTypeToHex(prop?.dataType),
    offset: nextOffset,
    bitIndex: 0,
    scale: prop?.dataType === 'BOOL' ? 1 : 0.1,
    offsetVal: 0,
    decimals: prop?.dataType === 'INT' ? 0 : 1
  }
}

export function createConditionBlock(existingBlocks = []) {
  const firstExtract = existingBlocks.find(b => b.kind === 'extract')
  return {
    uid: nextUid('cond'),
    kind: 'condition',
    sourceField: firstExtract ? sanitizeIdent(firstExtract.identifier) : 'status_raw',
    op: '==',
    compareValue: '1',
    targetField: 'alarm_flag',
    thenValue: 'true',
    elseValue: 'false'
  }
}

export function createEncodeBlock(prop = null, existingBlocks = []) {
  const identifier = sanitizeIdent(prop?.identifier || `param_${existingBlocks.length + 1}`)
  return {
    uid: nextUid('enc'),
    identifier,
    label: prop?.name || identifier,
    dataType: prop?.dataType === 'FLOAT' || prop?.dataType === 'DOUBLE' ? 'float32be' : (prop?.dataType === 'INT' ? 'int16be' : 'uint16be'),
    defaultValue: '0',
    scale: 1
  }
}

function buildScaleExpr(rawExpr, scale, offsetVal, decimals) {
  let expr = rawExpr
  const s = Number(scale)
  const o = Number(offsetVal)
  const hasScale = Number.isFinite(s) && s !== 1
  const hasOffset = Number.isFinite(o) && o !== 0
  if (hasScale) expr = `(${expr}) * ${s}`
  if (hasOffset) expr = `(${expr}) ${o > 0 ? '+' : '-'} ${Math.abs(o)}`
  const dec = Number(decimals)
  if ((hasScale || hasOffset) && Number.isFinite(dec) && dec >= 0) {
    expr = `math.round(${expr}, ${Math.floor(dec)})`
  }
  return expr
}

function formatLuaLiteral(raw) {
  const text = String(raw ?? '').trim()
  if (text === 'true' || text === 'false' || text === 'nil') return text
  if (/^-?\d+(?:\.\d+)?$/.test(text) || /^0x[0-9a-fA-F]+$/i.test(text)) return text
  return luaString(text)
}

function buildJsonPathExpr(path) {
  const parts = String(path || '')
    .replace(/^\$\./, '')
    .split('.')
    .map(p => p.trim())
    .filter(Boolean)
  if (!parts.length) return 'data'
  return parts.reduce((acc, key) => {
    return /^[A-Za-z_][A-Za-z0-9_]*$/.test(key) ? `${acc}.${key}` : `${acc}[${luaString(key)}]`
  }, 'data')
}

function generateDecodeHex(state) {
  const lines = [
    '-- 上行解码：HEX 字节流 -> 物模型属性（由可视化积木自动生成）',
    'function decode(hex, text, bytes)'
  ]
  const headerBytes = state.checkHeader ? parseHexBytes(state.headerHex) : []
  if (headerBytes.length) {
    const checks = headerBytes.map((b, i) => `bytes[${i + 1}] ~= 0x${b.toString(16).toUpperCase().padStart(2, '0')}`).join(' or ')
    lines.push(`  if #bytes < ${headerBytes.length} or ${checks} then`)
    lines.push("    error('帧头校验失败')")
    lines.push('  end')
  }
  if (state.checkCrc16) {
    lines.push('  if #bytes < 4 then error(\'帧长度不足，无法校验 CRC16\') end')
    lines.push('  local expected_crc = bit.crc16(bytes, 1, #bytes - 2)')
    lines.push('  local actual_crc = bit.uint16le(bytes, #bytes - 1)')
    lines.push("  assert(expected_crc == actual_crc, 'CRC16 校验失败')")
  }
  const returnKeys = []
  for (const blk of state.blocks || []) {
    if (blk.kind === 'extract') {
      const id = sanitizeIdent(blk.identifier)
      const offset = Math.max(1, Math.floor(Number(blk.offset) || 1))
      let rawExpr
      if (blk.dataType === 'bit') {
        const bitIdx = Math.max(0, Math.min(7, Math.floor(Number(blk.bitIndex) || 0)))
        rawExpr = `bit.getbit(bytes[${offset}], ${bitIdx}) == 1`
      } else {
        const fnName = HEX_TYPES.some(t => t.value === blk.dataType) ? blk.dataType : 'uint16be'
        rawExpr = `bit.${fnName}(bytes, ${offset})`
        rawExpr = buildScaleExpr(rawExpr, blk.scale, blk.offsetVal, blk.decimals)
      }
      lines.push(`  local ${id} = ${rawExpr}`)
      returnKeys.push(id)
    } else if (blk.kind === 'condition') {
      const src = sanitizeIdent(blk.sourceField, 'status_raw')
      const target = sanitizeIdent(blk.targetField, 'alarm_flag')
      const op = ['==', '~=', '>', '>=', '<', '<='].includes(blk.op) ? blk.op : '=='
      const cmp = formatLuaLiteral(blk.compareValue)
      const tVal = formatLuaLiteral(blk.thenValue)
      const eVal = formatLuaLiteral(blk.elseValue)
      lines.push(`  local ${target} = ${eVal}`)
      lines.push(`  if ${src} ${op} ${cmp} then`)
      lines.push(`    ${target} = ${tVal}`)
      lines.push('  end')
      returnKeys.push(target)
    }
  }
  const uniqueKeys = [...new Set(returnKeys)]
  lines.push('  return {')
  uniqueKeys.forEach((k, idx) => {
    lines.push(`    ${k} = ${k}${idx < uniqueKeys.length - 1 ? ',' : ''}`)
  })
  lines.push('  }')
  lines.push('end')
  return lines.join('\n')
}

function generateDecodeAscii(state) {
  const delim = state.delimiter || ','
  const lines = [
    '-- 上行解码：ASCII 分隔文本 -> 物模型属性（由可视化积木自动生成）',
    'function decode(hex, text, bytes)',
    '  local clean = string.trim(text)',
    `  local parts = string.split(clean, ${luaString(delim)})`
  ]
  if (String(state.headerText || '').trim()) {
    lines.push(`  if parts[1] ~= ${luaString(state.headerText.trim())} then`)
    lines.push("    error('文本帧头不匹配')")
    lines.push('  end')
  }
  const returnKeys = []
  for (const blk of state.blocks || []) {
    if (blk.kind === 'extract') {
      const id = sanitizeIdent(blk.identifier)
      const idx = Math.max(1, Math.floor(Number(blk.index) || 1))
      let expr = `parts[${idx}]`
      if (blk.valueType === 'bool') {
        expr = `(${expr} == '1' or ${expr} == 'true')`
      } else if (blk.valueType === 'string') {
        expr = `string.trim(${expr} or '')`
      } else {
        expr = buildScaleExpr(`tonumber(${expr}) or 0`, blk.scale, blk.offsetVal, blk.decimals)
      }
      lines.push(`  local ${id} = ${expr}`)
      returnKeys.push(id)
    } else if (blk.kind === 'condition') {
      const src = sanitizeIdent(blk.sourceField, 'temperature')
      const target = sanitizeIdent(blk.targetField, 'alarm_flag')
      const op = ['==', '~=', '>', '>=', '<', '<='].includes(blk.op) ? blk.op : '>'
      lines.push(`  local ${target} = ${formatLuaLiteral(blk.elseValue)}`)
      lines.push(`  if ${src} ${op} ${formatLuaLiteral(blk.compareValue)} then`)
      lines.push(`    ${target} = ${formatLuaLiteral(blk.thenValue)}`)
      lines.push('  end')
      returnKeys.push(target)
    }
  }
  const uniqueKeys = [...new Set(returnKeys)]
  lines.push('  return {')
  uniqueKeys.forEach((k, idx) => {
    lines.push(`    ${k} = ${k}${idx < uniqueKeys.length - 1 ? ',' : ''}`)
  })
  lines.push('  }')
  lines.push('end')
  return lines.join('\n')
}

function generateDecodeJson(state) {
  const lines = [
    '-- 上行解码：JSON 报文 -> 物模型属性（由可视化积木自动生成）',
    'function decode(hex, text, bytes)',
    '  local data = json.decode(text)'
  ]
  const returnKeys = []
  for (const blk of state.blocks || []) {
    if (blk.kind === 'extract') {
      const id = sanitizeIdent(blk.identifier)
      const pathExpr = buildJsonPathExpr(blk.jsonPath || id)
      let expr = pathExpr
      if (blk.valueType === 'number') {
        expr = buildScaleExpr(`tonumber(${pathExpr}) or 0`, blk.scale, blk.offsetVal, blk.decimals)
      } else if (blk.valueType === 'bool') {
        expr = `(${pathExpr} == true or ${pathExpr} == 1)`
      }
      lines.push(`  local ${id} = ${expr}`)
      returnKeys.push(id)
    } else if (blk.kind === 'condition') {
      const src = sanitizeIdent(blk.sourceField, 'temperature')
      const target = sanitizeIdent(blk.targetField, 'alarm_flag')
      const op = ['==', '~=', '>', '>=', '<', '<='].includes(blk.op) ? blk.op : '>'
      lines.push(`  local ${target} = ${formatLuaLiteral(blk.elseValue)}`)
      lines.push(`  if ${src} ${op} ${formatLuaLiteral(blk.compareValue)} then`)
      lines.push(`    ${target} = ${formatLuaLiteral(blk.thenValue)}`)
      lines.push('  end')
      returnKeys.push(target)
    }
  }
  const uniqueKeys = [...new Set(returnKeys)]
  lines.push('  return {')
  uniqueKeys.forEach((k, idx) => {
    lines.push(`    ${k} = ${k}${idx < uniqueKeys.length - 1 ? ',' : ''}`)
  })
  lines.push('  }')
  lines.push('end')
  return lines.join('\n')
}

function generateEncodeHex(state) {
  const headerBytes = parseHexBytes(state.headerHex)
  const initBytes = headerBytes.length
    ? `{ ${headerBytes.map(b => `0x${b.toString(16).toUpperCase().padStart(2, '0')}`).join(', ')} }`
    : '{}'
  const lines = [
    '-- 下行编码：物模型控制指令 -> HEX 字节流（由可视化积木自动生成）',
    'function encode(command)',
    '  local p = command.params or command',
    `  local frame = ${initBytes}`
  ]
  for (const blk of state.encodeBlocks || []) {
    const id = sanitizeIdent(blk.identifier)
    const defVal = formatLuaLiteral(blk.defaultValue || '0')
    const scale = Number(blk.scale)
    const packFnMap = {
      uint8: 'packUint8',
      int8: 'packInt8',
      uint16be: 'packUint16be',
      uint16le: 'packUint16le',
      int16be: 'packInt16be',
      int16le: 'packInt16le',
      uint32be: 'packUint32be',
      uint32le: 'packUint32le',
      float32be: 'packFloat32be',
      float32le: 'packFloat32le'
    }
    const packFn = packFnMap[blk.dataType] || 'packUint16be'
    const valExpr = Number.isFinite(scale) && scale !== 1
      ? `math.round((tonumber(p.${id}) or ${defVal}) * ${scale}, 0)`
      : `(tonumber(p.${id}) or ${defVal})`
    lines.push(`  table.append(frame, bit.${packFn}(${valExpr}))`)
  }
  if (state.appendCrc16) {
    lines.push('  local crc = bit.crc16(frame)')
    lines.push('  table.insert(frame, bit.band(crc, 0xFF))')
    lines.push('  table.insert(frame, bit.band(bit.rshift(crc, 8), 0xFF))')
  }
  lines.push('  return { hex = bit.tohex(frame) }')
  lines.push('end')
  return lines.join('\n')
}

function generateEncodeJson(state) {
  const lines = [
    '-- 下行编码：物模型控制指令 -> 设备 JSON 报文（由可视化积木自动生成）',
    'function encode(command)',
    '  local p = command.params or command',
    '  local out = {'
  ]
  const blocks = state.encodeBlocks || []
  blocks.forEach((blk, idx) => {
    const id = sanitizeIdent(blk.identifier)
    const defVal = formatLuaLiteral(blk.defaultValue || '0')
    lines.push(`    ${id} = p.${id} or ${defVal}${idx < blocks.length - 1 ? ',' : ''}`)
  })
  lines.push('  }')
  lines.push('  return { text = json.encode(out) }')
  lines.push('end')
  return lines.join('\n')
}

export function generateLuaFromBlocks(state) {
  if (!state) return ''
  if (state.direction === 'ENCODE') {
    return state.targetFormat === 'JSON' ? generateEncodeJson(state) : generateEncodeHex(state)
  }
  if (state.sourceFormat === 'ASCII') return generateDecodeAscii(state)
  if (state.sourceFormat === 'JSON') return generateDecodeJson(state)
  return generateDecodeHex(state)
}

export function buildSampleInputForState(state) {
  if (state.direction === 'ENCODE') {
    const params = {}
    for (const blk of state.encodeBlocks || []) {
      const id = sanitizeIdent(blk.identifier)
      const num = Number(blk.defaultValue)
      params[id] = Number.isFinite(num) ? num : (blk.defaultValue || '1')
    }
    return {
      format: 'JSON',
      payload: JSON.stringify({ action: 'property.set', params }, null, 2)
    }
  }
  if (state.sourceFormat === 'ASCII') {
    const delim = state.delimiter || ','
    const cols = []
    if (String(state.headerText || '').trim()) cols.push(state.headerText.trim())
    const extracts = (state.blocks || []).filter(b => b.kind === 'extract')
    const maxIdx = extracts.reduce((m, b) => Math.max(m, Number(b.index) || 1), cols.length || 1)
    while (cols.length < maxIdx) cols.push('0')
    extracts.forEach((b, idx) => {
      const pos = Math.max(0, (Number(b.index) || 1) - 1)
      cols[pos] = b.valueType === 'string' ? 'OK' : (b.valueType === 'bool' ? '1' : String(idx === 0 ? 26.5 : 60))
    })
    return { format: 'ASCII', payload: cols.join(delim) }
  }
  if (state.sourceFormat === 'JSON') {
    const root = { payload: {} }
    for (const b of (state.blocks || []).filter(x => x.kind === 'extract')) {
      const keys = String(b.jsonPath || `payload.${b.identifier}`).replace(/^\$\./, '').split('.').filter(Boolean)
      let cur = root
      keys.forEach((k, i) => {
        if (i === keys.length - 1) {
          cur[k] = b.valueType === 'string' ? 'OK' : (b.valueType === 'bool' ? true : (i === 1 && k === 'temp' ? 26.5 : 60))
        } else {
          if (!cur[k] || typeof cur[k] !== 'object') cur[k] = {}
          cur = cur[k]
        }
      })
    }
    return { format: 'JSON', payload: JSON.stringify(root, null, 2) }
  }
  // HEX sample matching offsets & header & CRC16
  const headerBytes = state.checkHeader ? parseHexBytes(state.headerHex) : []
  let maxLen = Math.max(headerBytes.length, 2)
  for (const b of (state.blocks || []).filter(x => x.kind === 'extract')) {
    const meta = HEX_TYPES.find(t => t.value === b.dataType) || HEX_TYPES[0]
    maxLen = Math.max(maxLen, (Number(b.offset) || 1) + meta.bytes - 1)
  }
  const bytes = new Array(maxLen).fill(0)
  headerBytes.forEach((v, i) => { bytes[i] = v })
  for (const b of (state.blocks || []).filter(x => x.kind === 'extract')) {
    const pos = Math.max(0, (Number(b.offset) || 1) - 1)
    if (b.dataType === 'int16be' || b.dataType === 'uint16be') {
      const sample = b.identifier === 'humidity' ? 600 : 265
      bytes[pos] = (sample >>> 8) & 0xFF
      bytes[pos + 1] = sample & 0xFF
    } else if (b.dataType === 'int16le' || b.dataType === 'uint16le') {
      const sample = b.identifier === 'humidity' ? 600 : 265
      bytes[pos] = sample & 0xFF
      bytes[pos + 1] = (sample >>> 8) & 0xFF
    } else if (b.dataType === 'float32be') {
      // 1.5f
      bytes[pos] = 0x3F; bytes[pos + 1] = 0xC0; bytes[pos + 2] = 0x00; bytes[pos + 3] = 0x00
    } else if (b.dataType === 'float32le') {
      bytes[pos] = 0x00; bytes[pos + 1] = 0x00; bytes[pos + 2] = 0xC0; bytes[pos + 3] = 0x3F
    } else {
      bytes[pos] = 1
    }
  }
  if (state.checkCrc16) {
    const [lo, hi] = crc16Bytes(bytes)
    bytes.push(lo, hi)
  }
  return { format: 'HEX', payload: bytesToSpacedHex(bytes) }
}

export function formatLuaCode(source) {
  const lines = String(source || '').replace(/\r\n/g, '\n').split('\n')
  const out = []
  let indent = 0
  for (const raw of lines) {
    const line = raw.trim()
    if (!line) {
      if (out.length && out[out.length - 1] !== '') out.push('')
      continue
    }
    if (/^(?:end|else|elseif|\})\b/.test(line) || line === '}') {
      indent = Math.max(0, indent - 1)
    }
    out.push(`${'  '.repeat(indent)}${line}`)
    const opensBlock = /^(?:function\b|local\s+function\b|if\b.*\bthen$|elseif\b.*\bthen$|else$|for\b.*\bdo$|while\b.*\bdo$)/.test(line)
      || (line.endsWith('{') && !line.startsWith('--'))
    if (opensBlock && !/\bend$/.test(line)) {
      indent++
    }
  }
  return out.join('\n').trim()
}

export function isLuaCodecScript(codec) {
  if (!codec) return false
  const type = String(codec.codecType || '').toUpperCase()
  if (type === 'LUA' || type === 'LUA_SCRIPT') return true
  if (type !== 'SANDBOX_SCRIPT') return false
  const src = String(codec.scriptContent || '')
  if (/function\s+\w+\s*\([^)]*\)\s*\{|\b(?:var|const|let)\b|=>/.test(src)) return false
  return /^\s*(?:--|local\s)|\b(?:function\s+(?:decode|encode)\s*\(|then\b|end\b|bit\.|json\.|string\.|tonumber\s*\()|\breturn\s*\{\s*[A-Za-z_]\w*\s*=(?!=)/m.test(src)
}

function tagLiteralToBytes(token) {
  const colon = token.indexOf(':')
  const kind = token.slice(0, colon)
  const raw = token.slice(colon + 1)
  if (kind.endsWith('E')) {
    return parseHexBytes(raw)
  }
  return Array.from(raw).map(ch => ch.charCodeAt(0) & 0xFF)
}

function formatByteArr(bytes) {
  return `{ ${bytes.join(', ')} }`
}

function emitMappingPreview(mappingJson) {
  if (!mappingJson || !String(mappingJson).trim()) return '{}'
  try {
    const obj = JSON.parse(mappingJson)
    const parts = Object.entries(obj).map(([k, v]) => {
      if (v && typeof v === 'object') {
        const inner = []
        if (v.identifier != null) inner.push(`identifier = ${luaString(v.identifier)}`)
        if (v.scale != null) inner.push(`scale = ${luaString(String(v.scale))}`)
        return `[${luaString(k)}] = { ${inner.join(', ')} }`
      }
      return `[${luaString(k)}] = ${luaString(String(v))}`
    })
    return parts.length ? `{ ${parts.join(', ')} }` : '{}'
  } catch {
    return '{}'
  }
}

export function compileProtoTagsPreviewLua(tagRule, mappingJson = '') {
  const rule = String(tagRule || '').trim()
  const tokens = []
  const re = /\[((?:[A-Z]+\[\d+\](?:\|[A-Z]+)?)|(?:[^\[\]]+))\]/g
  let m
  while ((m = re.exec(rule)) !== null) {
    tokens.push(m[1])
  }
  if (!tokens.length) {
    return '-- 请先添加有效的协议标签序列'
  }
  const lines = [
    '-- 协议标签自动编译为 Lua 脚本（预览，保存与运行以服务端编译结果为准）',
    `-- 协议标签规则: ${rule.replace(/[\r\n]+/g, ' ')}`,
    'function decode(hex, text, bytes)',
    '  local pos = 1',
    '  local sep = nil',
    '  local fields = {}',
    '  local fieldIdx = 0',
    `  local mapping = ${emitMappingPreview(mappingJson)}`
  ]
  const isLit = tok => /^(?:H|HE|S|SE|T|TE):/.test(tok)
  tokens.forEach((tok, idx) => {
    const next = idx + 1 < tokens.length ? tokens[idx + 1] : ''
    if (isLit(tok)) {
      const litBytes = tagLiteralToBytes(tok)
      lines.push(`  local lit_${idx} = ${formatByteArr(litBytes)}`)
      lines.push(`  if not bit.bytesMatch(bytes, pos, lit_${idx}) then error(${luaString(`Mismatch: [${tok}]`)}) end`)
      if (tok.startsWith('S')) lines.push(`  sep = lit_${idx}`)
      lines.push(`  pos = pos + ${litBytes.length}`)
    } else if (tok === 'S?') {
      lines.push("  if pos > #bytes or not bit.isAutoSep(bytes[pos]) then error('Expected ASCII separator') end")
      lines.push('  sep = { bytes[pos] }')
      lines.push('  pos = pos + 1')
    } else if (tok === 'CRC16') {
      lines.push("  if pos + 1 > #bytes or bit.crc16(bytes, 1, pos - 1) ~= bit.uint16le(bytes, pos) then error('CRC16 校验失败') end")
      lines.push('  pos = pos + 2')
    } else if (tok === 'CRC8') {
      lines.push("  if pos > #bytes or bit.crc8(bytes, 1, pos - 1) ~= bytes[pos] then error('CRC8 校验失败') end")
      lines.push('  pos = pos + 1')
    } else if (tok === 'D?' || tok === 'STR?' || tok === 'GPS') {
      if (next.startsWith('CRC')) {
        lines.push(`  local stop_${idx} = #bytes - ${next === 'CRC16' ? 2 : 1}`)
      } else if (isLit(next)) {
        lines.push(`  local hit_${idx} = bit.findBytes(bytes, pos, ${formatByteArr(tagLiteralToBytes(next))})`)
        lines.push(`  local stop_${idx} = (hit_${idx} or (#bytes + 1)) - 1`)
      } else if (next === 'S?') {
        lines.push(`  local hit_${idx} = bit.findAutoSep(bytes, pos)`)
        lines.push(`  local stop_${idx} = (hit_${idx} or (#bytes + 1)) - 1`)
      } else {
        lines.push(`  local stop_${idx} = #bytes`)
      }
      if (tok === 'GPS') {
        lines.push(`  fields['field' .. fieldIdx] = bit.parseGps(bit.sliceStr(bytes, pos, stop_${idx}))`)
      } else {
        const fn = tok === 'STR?' ? 'segStr' : 'bit.parseNumber(segStr)'
        lines.push(`  -- 切分变长字段 [${tok}] (${fn})`)
      }
      lines.push(`  pos = stop_${idx} + 1`)
    } else {
      const fm = /^(SN|D|DE|DEC|DSF)\[(\d{1,5})\](?:\|([A-Z]+))?$/.exec(tok)
      if (fm) {
        const [, kind, wStr, order = ''] = fm
        const w = Number(wStr)
        if (kind === 'SN') {
          lines.push(`  pos = pos + ${w}`)
        } else if (kind === 'DSF') {
          const fn = order === 'DCBA' ? 'float32le' : (order === 'BADC' ? 'float32badc' : (order === 'CDAB' ? 'float32cdab' : 'float32be'))
          lines.push(`  putField(bit.${fn}(bytes, pos))`)
          lines.push(`  pos = pos + ${w}`)
        } else {
          lines.push(`  putField(bit.readInt(bytes, pos, ${w}, ${luaString(order)}, ${kind === 'D' ? 'true' : 'false'}))`)
          lines.push(`  pos = pos + ${w}`)
        }
      }
    }
  })
  lines.push("  if pos ~= #bytes + 1 then error('Unconsumed payload bytes') end")
  lines.push('  return fields')
  lines.push('end')
  return lines.join('\n')
}
