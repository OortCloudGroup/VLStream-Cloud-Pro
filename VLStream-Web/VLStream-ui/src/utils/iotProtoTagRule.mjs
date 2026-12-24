export const PROTO_TAG_PRESETS = [
  { key: 'ASCII_DEC', label: 'ASCII 十进制报文 ([H:#AA])' },
  { key: 'HEX_STR', label: '16 进制整形字符串 ([H:+NVn:])' },
  { key: 'HEX_CRC16', label: '16 进制整形 + CRC16 ([HE:5500])' }
]

const TOKEN_RE = /\[((?:[A-Z]+\[\d+\](?:\|[A-Z]+)?)|(?:[^\[\]]+))\]/g
const FIXED_ORDER_RE = /^(D|DE|DEC|DSF)\[(\d{1,5})\]\|([A-Z]+)$/
const FIXED_PLAIN_RE = /^(D|DE|DEC|DSF)\[(\d{1,5})\]$/
const SKIP_FIXED_RE = /^SN\[(\d{1,5})\]$/
const LITERAL_RE = /^(H|HE|S|SE|T|TE):([\s\S]+)$/

export function unwrapTagRuleScript(rawScript) {
  const trimmed = String(rawScript ?? '').trim()
  if (!trimmed) return ''
  if (trimmed.startsWith('{') && trimmed.endsWith('}')) {
    try {
      const parsed = JSON.parse(trimmed)
      if (parsed && typeof parsed === 'object' && !Array.isArray(parsed) && typeof parsed.rule === 'string') {
        return parsed.rule.trim()
      }
    } catch {
      return trimmed
    }
  }
  return trimmed
}

function classifySingleToken(rawToken) {
  if (rawToken === 'S?') {
    return { kind: 'sep', prefix: 'S?', suffix: '', value: '', editable: false }
  }
  if (rawToken === 'D?') {
    return { kind: 'data', prefix: 'D?', suffix: '', value: '', editable: false }
  }
  if (rawToken === 'STR?') {
    return { kind: 'data', prefix: 'STR?', suffix: '', value: '', editable: false }
  }
  if (rawToken === 'GPS') {
    return { kind: 'data', prefix: 'GPS', suffix: '', value: '', editable: false }
  }
  if (rawToken === 'CRC16' || rawToken === 'CRC8') {
    return { kind: 'tail', prefix: rawToken, suffix: '', value: '', editable: false }
  }

  const skipMatch = SKIP_FIXED_RE.exec(rawToken)
  if (skipMatch) {
    return { kind: 'sep', prefix: 'SN[', suffix: ']', value: skipMatch[1], editable: true }
  }

  const fixedOrderMatch = FIXED_ORDER_RE.exec(rawToken)
  if (fixedOrderMatch) {
    return {
      kind: 'data',
      prefix: `${fixedOrderMatch[1]}[`,
      suffix: '',
      value: `${fixedOrderMatch[2]}]|${fixedOrderMatch[3]}`,
      editable: true
    }
  }

  const fixedPlainMatch = FIXED_PLAIN_RE.exec(rawToken)
  if (fixedPlainMatch) {
    return {
      kind: 'data',
      prefix: `${fixedPlainMatch[1]}[`,
      suffix: ']',
      value: fixedPlainMatch[2],
      editable: true
    }
  }

  const litMatch = LITERAL_RE.exec(rawToken)
  if (litMatch) {
    const tag = litMatch[1]
    const value = litMatch[2]
    if (!value) return null
    const kind = tag === 'H' || tag === 'HE'
      ? 'head'
      : (tag === 'S' || tag === 'SE' ? 'sep' : 'tail')
    return {
      kind,
      prefix: `${tag}:`,
      suffix: '',
      value,
      editable: true
    }
  }

  return null
}

export function formatProtoTagTokens(tokens = []) {
  return tokens
    .map(tok => (tok.editable ? `[${tok.prefix}${tok.value ?? ''}${tok.suffix ?? ''}]` : `[${tok.prefix}]`))
    .join(' ')
}

export function parseProtoTagRule(rawRule) {
  const normalizedInput = unwrapTagRuleScript(rawRule)
  if (!normalizedInput) {
    return { ok: false, error: '协议标签规则为空', tokens: [] }
  }

  const tokens = []
  TOKEN_RE.lastIndex = 0
  let cursor = 0
  let match = TOKEN_RE.exec(normalizedInput)
  while (match !== null) {
    if (normalizedInput.slice(cursor, match.index).trim() !== '') {
      return { ok: false, error: '协议标签规则包含无法识别的文本', tokens: [] }
    }
    if (tokens.length >= 256) {
      return { ok: false, error: '协议标签数量超出上限', tokens: [] }
    }
    const tokenObj = classifySingleToken(match[1])
    if (!tokenObj) {
      return { ok: false, error: `不支持的协议标签：[${match[1]}]`, tokens: [] }
    }
    tokens.push(tokenObj)
    cursor = TOKEN_RE.lastIndex
    match = TOKEN_RE.exec(normalizedInput)
  }

  if (!tokens.length || normalizedInput.slice(cursor).trim() !== '') {
    return { ok: false, error: '协议标签规则格式无效', tokens: [] }
  }

  return {
    ok: true,
    tokens,
    normalizedRule: formatProtoTagTokens(tokens)
  }
}

export function inferProtoTagPayloadFormat(tokens = []) {
  const hasHexMarker = tokens.some(tok =>
    ['HE:', 'SE:', 'TE:', 'DE[', 'DEC[', 'DSF[', 'CRC16', 'CRC8'].includes(tok?.prefix)
  )
  return hasHexMarker ? 'HEX' : 'ASCII'
}

export function formatParserMappingJson(rawMapping) {
  const trimmed = String(rawMapping ?? '').trim()
  if (!trimmed || trimmed === '{}') return ''
  try {
    const parsed = JSON.parse(trimmed)
    if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
      if (!Object.keys(parsed).length) return ''
      return JSON.stringify(parsed, null, 2)
    }
  } catch {
    return trimmed
  }
  return trimmed
}

export function partitionPlazaParsers(rows = []) {
  const tagRuleParsers = []
  const scriptParsers = []
  for (const row of Array.isArray(rows) ? rows : []) {
    if (!row) continue
    if (String(row.codecType || '').toUpperCase() === 'TAG_RULE') {
      tagRuleParsers.push(row)
    } else {
      scriptParsers.push(row)
    }
  }
  return { tagRuleParsers, scriptParsers }
}

export function classifyPlazaParserImport(parser) {
  const safe = parser || {}
  const uid = safe.sourceParserUid || safe.uid || ''
  const version = safe.sourceParserVersion || safe.version || ''
  const name = safe.name || ''
  const protocol = safe.protocol || ''
  const codecType = String(safe.codecType || 'SANDBOX_SCRIPT').toUpperCase()
  const direction = safe.direction || 'BOTH'
  const rawScript = safe.scriptContent ?? safe.script ?? ''
  const rawMapping = safe.mappingJson ?? safe.mapping_json ?? ''
  const source = { uid, name, version, protocol }

  if (codecType === 'TAG_RULE') {
    const parsed = parseProtoTagRule(rawScript)
    if (parsed.ok) {
      return {
        action: 'LOAD_TAGS',
        tokens: parsed.tokens,
        normalizedRule: parsed.normalizedRule,
        payloadFormat: inferProtoTagPayloadFormat(parsed.tokens),
        mappingJson: formatParserMappingJson(rawMapping),
        source
      }
    }
    return {
      action: 'OPEN_CODEC_DIALOG',
      fallbackReason: parsed.error,
      fields: {
        name,
        codecType,
        direction,
        scriptContent: String(rawScript),
        mappingJson: String(rawMapping || ''),
        sourceParserUid: uid,
        sourceParserVersion: version
      },
      source,
      showAdvanced: true
    }
  }

  return {
    action: 'OPEN_CODEC_DIALOG',
    fields: {
      name,
      codecType,
      direction,
      scriptContent: String(rawScript),
      mappingJson: String(rawMapping || ''),
      sourceParserUid: uid,
      sourceParserVersion: version
    },
    source,
    showAdvanced: codecType !== 'SANDBOX_SCRIPT'
  }
}

export function isTagRuleCodec(codec) {
  const type = String(codec?.codecType || '').trim().toUpperCase()
  return type === 'TAG_RULE' || type === 'PROTO_TAG'
}

export function filterSavedTagRuleCodecs(codecs = []) {
  return (Array.isArray(codecs) ? codecs : []).filter(isTagRuleCodec)
}

export function findOverlappingActiveUplinkCodec(codecs = [], excludeId = '') {
  const excluded = String(excludeId || '').trim()
  for (const codec of Array.isArray(codecs) ? codecs : []) {
    if (!codec || (excluded && String(codec.id || '').trim() === excluded)) continue
    if (Number(codec.enabled) === 0) continue
    const dir = String(codec.direction || 'BOTH').trim().toUpperCase()
    if (dir === 'DOWN' || dir === 'DOWNLINK' || dir === 'ENCODE') continue
    return codec
  }
  return null
}

export function hydrateSavedTagRuleCodec(codec) {
  if (!codec || typeof codec !== 'object') {
    return { ok: false, error: '协议标签规则为空' }
  }
  const parsed = parseProtoTagRule(codec.scriptContent)
  if (!parsed.ok) {
    return { ok: false, error: parsed.error }
  }
  return {
    ok: true,
    id: String(codec.id || ''),
    name: String(codec.name || ''),
    enabled: Number(codec.enabled) !== 0,
    tokens: parsed.tokens,
    normalizedRule: parsed.normalizedRule,
    payloadFormat: inferProtoTagPayloadFormat(parsed.tokens),
    mappingJson: formatParserMappingJson(codec.mappingJson),
    source: codec.sourceParserUid
      ? {
          uid: String(codec.sourceParserUid),
          name: String(codec.name || ''),
          version: String(codec.sourceParserVersion || ''),
          protocol: ''
        }
      : null
  }
}

export function buildTagRuleCodecPayload({
  id = '',
  name = '',
  fallbackName = '协议标签解析规则',
  rule = '',
  mappingJson = '',
  enabled = false,
  source = null
} = {}) {
  const cleanRule = unwrapTagRuleScript(rule)
  if (!cleanRule) {
    return { ok: false, error: '请先添加协议标签序列' }
  }
  const parsed = parseProtoTagRule(cleanRule)
  if (!parsed.ok) {
    return { ok: false, error: parsed.error }
  }
  const trimmedMapping = String(mappingJson ?? '').trim()
  let cleanMapping = '{}'
  if (trimmedMapping) {
    try {
      const obj = JSON.parse(trimmedMapping)
      if (!obj || typeof obj !== 'object' || Array.isArray(obj)) {
        return { ok: false, error: '字段映射 JSON 必须是合法的 JSON 对象' }
      }
      cleanMapping = trimmedMapping
    } catch {
      return { ok: false, error: '字段映射 JSON 必须是合法的 JSON 对象' }
    }
  }
  const finalName = String(name || '').trim()
    || String(source?.name || '').trim()
    || String(fallbackName || '').trim()
    || '协议标签解析规则'
  const cleanId = String(id || '').trim()
  const payload = {
    ...(cleanId ? { id: cleanId } : {}),
    name: finalName,
    codecType: 'TAG_RULE',
    direction: 'UPLINK',
    enabled: enabled ? 1 : 0,
    scriptContent: parsed.normalizedRule,
    mappingJson: cleanMapping,
    ...(source?.uid ? { sourceParserUid: String(source.uid), sourceParserVersion: String(source.version || '') } : {})
  }
  return { ok: true, payload }
}
