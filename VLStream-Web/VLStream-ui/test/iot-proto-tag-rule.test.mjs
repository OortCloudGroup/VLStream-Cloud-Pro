import test from 'node:test'
import assert from 'node:assert/strict'
import {
  PROTO_TAG_PRESETS,
  buildTagRuleCodecPayload,
  classifyPlazaParserImport,
  filterSavedTagRuleCodecs,
  findOverlappingActiveUplinkCodec,
  formatParserMappingJson,
  formatProtoTagTokens,
  hydrateSavedTagRuleCodec,
  inferProtoTagPayloadFormat,
  isTagRuleCodec,
  parseProtoTagRule,
  partitionPlazaParsers,
  unwrapTagRuleScript
} from '../src/utils/iotProtoTagRule.mjs'

test('exposes the three built-in tag presets', () => {
  assert.deepEqual(
    PROTO_TAG_PRESETS.map(p => p.key),
    ['ASCII_DEC', 'HEX_STR', 'HEX_CRC16']
  )
})

test('parses seeded TCP hex TAG_RULE parser and infers HEX format', () => {
  const raw = '{"rule":"[HE:AA55][D[2]][D[2]]"}'
  assert.equal(unwrapTagRuleScript(raw), '[HE:AA55][D[2]][D[2]]')
  const parsed = parseProtoTagRule(raw)
  assert.equal(parsed.ok, true)
  assert.deepEqual(parsed.tokens, [
    { kind: 'head', prefix: 'HE:', suffix: '', value: 'AA55', editable: true },
    { kind: 'data', prefix: 'D[', suffix: ']', value: '2', editable: true },
    { kind: 'data', prefix: 'D[', suffix: ']', value: '2', editable: true }
  ])
  assert.equal(formatProtoTagTokens(parsed.tokens), '[HE:AA55] [D[2]] [D[2]]')
  assert.equal(inferProtoTagPayloadFormat(parsed.tokens), 'HEX')
})

test('parses seeded CSV delimiter TAG_RULE parser and infers ASCII format', () => {
  const parsed = parseProtoTagRule('{"rule":"[STR?][S:,][D?][S:,][D?]"}')
  assert.equal(parsed.ok, true)
  assert.deepEqual(parsed.tokens, [
    { kind: 'data', prefix: 'STR?', suffix: '', value: '', editable: false },
    { kind: 'sep', prefix: 'S:', suffix: '', value: ',', editable: true },
    { kind: 'data', prefix: 'D?', suffix: '', value: '', editable: false },
    { kind: 'sep', prefix: 'S:', suffix: '', value: ',', editable: true },
    { kind: 'data', prefix: 'D?', suffix: '', value: '', editable: false }
  ])
  assert.equal(formatProtoTagTokens(parsed.tokens), '[STR?] [S:,] [D?] [S:,] [D?]')
  assert.equal(inferProtoTagPayloadFormat(parsed.tokens), 'ASCII')
})

test('round-trips complex tokens with byte order, skip length, GPS, and CRC checksums', () => {
  const rule = '[HE:55 00] [DE[2]|AB] [DEC[2]|BA] [DSF[4]|ABCD] [SN[4]] [GPS] [CRC16] [TE:0D0A]'
  const parsed = parseProtoTagRule(rule)
  assert.equal(parsed.ok, true)
  assert.equal(parsed.normalizedRule, rule)
  assert.equal(formatProtoTagTokens(parsed.tokens), rule)
  assert.equal(inferProtoTagPayloadFormat(parsed.tokens), 'HEX')
})

test('rejects invalid or malformed tag rules cleanly without throwing', () => {
  assert.equal(parseProtoTagRule('').ok, false)
  assert.equal(parseProtoTagRule('plain text').ok, false)
  assert.equal(parseProtoTagRule('[H:]').ok, false)
  assert.equal(parseProtoTagRule('[UNKNOWN]').ok, false)
  assert.equal(parseProtoTagRule('[HE:AA55] trailing').ok, false)
})

test('partitions plaza parsers into TAG_RULE and script groups', () => {
  const { tagRuleParsers, scriptParsers } = partitionPlazaParsers([
    { uid: '1', codecType: 'TAG_RULE' },
    { uid: '2', codecType: 'SANDBOX_SCRIPT' },
    { uid: '3', codecType: 'JSONPATH' },
    { uid: '4', codecType: 'tag_rule' }
  ])
  assert.deepEqual(tagRuleParsers.map(r => r.uid), ['1', '4'])
  assert.deepEqual(scriptParsers.map(r => r.uid), ['2', '3'])
})

test('classifies plaza parser imports for both raw detail and picker shapes', () => {
  const tagRoute = classifyPlazaParserImport({
    uid: 'p-tag',
    version: '1.2.0',
    name: '工业串口 TCP 定长 Hex',
    protocol: 'TCP',
    codecType: 'TAG_RULE',
    scriptContent: '[HE:AA55][D[2]][D[2]]',
    mappingJson: '{"field0":{"identifier":"voltage","scale":0.1}}'
  })
  assert.equal(tagRoute.action, 'LOAD_TAGS')
  assert.equal(tagRoute.payloadFormat, 'HEX')
  assert.equal(tagRoute.source.uid, 'p-tag')
  assert.equal(tagRoute.source.version, '1.2.0')
  assert.equal(
    tagRoute.mappingJson,
    JSON.stringify({ field0: { identifier: 'voltage', scale: 0.1 } }, null, 2)
  )

  const luaRoute = classifyPlazaParserImport({
    sourceParserUid: 'p-lua',
    sourceParserVersion: '1.0.0',
    name: '温湿度 Modbus RTU',
    codecType: 'SANDBOX_SCRIPT',
    direction: 'UP',
    scriptContent: 'function decode(hex, text, bytes) return {} end',
    mappingJson: ''
  })
  assert.equal(luaRoute.action, 'OPEN_CODEC_DIALOG')
  assert.equal(luaRoute.showAdvanced, false)
  assert.equal(luaRoute.fields.sourceParserUid, 'p-lua')
  assert.equal(luaRoute.fields.sourceParserVersion, '1.0.0')

  const jsonPathRoute = classifyPlazaParserImport({
    uid: 'p-jp',
    version: '2.0.0',
    name: 'MQTT JSONPath 映射',
    codecType: 'JSONPATH',
    direction: 'UP',
    scriptContent: '{"temperature":"$.data.temperature"}',
    mappingJson: ''
  })
  assert.equal(jsonPathRoute.action, 'OPEN_CODEC_DIALOG')
  assert.equal(jsonPathRoute.showAdvanced, true)
  assert.equal(jsonPathRoute.fields.codecType, 'JSONPATH')

  const fallbackRoute = classifyPlazaParserImport({
    uid: 'p-bad-tag',
    version: '1.0.0',
    name: '坏标签规则',
    codecType: 'TAG_RULE',
    scriptContent: '[BAD]'
  })
  assert.equal(fallbackRoute.action, 'OPEN_CODEC_DIALOG')
  assert.equal(fallbackRoute.showAdvanced, true)
  assert.ok(fallbackRoute.fallbackReason)

  assert.equal(formatParserMappingJson('{}'), '')
  assert.equal(formatParserMappingJson(''), '')
})

test('filters saved TAG_RULE and PROTO_TAG codecs and detects overlapping active uplink codecs', () => {
  const list = [
    { id: 'c-lua', name: 'Camera V2.2 Lua', codecType: 'SANDBOX_SCRIPT', direction: 'BOTH', enabled: 1 },
    { id: 'c-down', name: 'Downlink Encoder', codecType: 'SANDBOX_SCRIPT', direction: 'DOWNLINK', enabled: 1 },
    { id: 'c-tag-1', name: 'TCP Hex Rule', codecType: 'TAG_RULE', direction: 'UPLINK', enabled: 0 },
    { id: 'c-tag-2', name: 'Legacy Proto Tag', codecType: 'proto_tag', direction: 'UP', enabled: 0 },
    { id: 'c-jp', name: 'JSONPath Rule', codecType: 'JSONPATH', direction: 'UPLINK', enabled: 0 }
  ]
  assert.equal(isTagRuleCodec(list[2]), true)
  assert.equal(isTagRuleCodec(list[3]), true)
  assert.equal(isTagRuleCodec(list[0]), false)
  assert.equal(isTagRuleCodec(list[4]), false)
  assert.deepEqual(filterSavedTagRuleCodecs(list).map(c => c.id), ['c-tag-1', 'c-tag-2'])

  assert.equal(findOverlappingActiveUplinkCodec(list)?.id, 'c-lua')
  assert.equal(findOverlappingActiveUplinkCodec(list, 'c-lua'), null)
  assert.equal(findOverlappingActiveUplinkCodec([list[1], list[2]]), null)
})

test('hydrates saved tag rule codec for round-trip block editing', () => {
  const raw = hydrateSavedTagRuleCodec({
    id: 'tag-1',
    name: '电表定长帧',
    enabled: 0,
    scriptContent: '[HE:AA55] [D[2]] [D[2]]',
    mappingJson: '{"field0":{"identifier":"voltage","scale":0.1}}',
    sourceParserUid: 'parser-tcp-hex-tag-rule',
    sourceParserVersion: '1.0.0'
  })
  assert.equal(raw.ok, true)
  assert.equal(raw.id, 'tag-1')
  assert.equal(raw.name, '电表定长帧')
  assert.equal(raw.enabled, false)
  assert.equal(raw.payloadFormat, 'HEX')
  assert.equal(raw.normalizedRule, '[HE:AA55] [D[2]] [D[2]]')
  assert.equal(raw.tokens.length, 3)
  assert.equal(raw.source.uid, 'parser-tcp-hex-tag-rule')
  assert.equal(raw.source.version, '1.0.0')
  assert.equal(
    raw.mappingJson,
    JSON.stringify({ field0: { identifier: 'voltage', scale: 0.1 } }, null, 2)
  )

  const wrapped = hydrateSavedTagRuleCodec({
    id: 'tag-2',
    name: 'CSV Frame',
    enabled: 1,
    scriptContent: '{"rule":"[STR?][S:,][D?]"}',
    mappingJson: '{}'
  })
  assert.equal(wrapped.ok, true)
  assert.equal(wrapped.enabled, true)
  assert.equal(wrapped.payloadFormat, 'ASCII')
  assert.equal(wrapped.mappingJson, '')
  assert.equal(wrapped.source, null)

  assert.equal(hydrateSavedTagRuleCodec({ id: 'bad', scriptContent: '[INVALID]' }).ok, false)
  assert.equal(hydrateSavedTagRuleCodec(null).ok, false)
})

test('builds TAG_RULE codec payload for create and update with validation', () => {
  const created = buildTagRuleCodecPayload({
    name: 'TCP Hex Standby',
    rule: '[HE:55 00][DE[2]|AB][CRC16]',
    mappingJson: '{"field0":"temp"}',
    enabled: false,
    source: { uid: 'p-1', name: 'Plaza Tag', version: '1.2.0' }
  })
  assert.equal(created.ok, true)
  assert.equal('id' in created.payload, false)
  assert.equal(created.payload.name, 'TCP Hex Standby')
  assert.equal(created.payload.codecType, 'TAG_RULE')
  assert.equal(created.payload.direction, 'UPLINK')
  assert.equal(created.payload.enabled, 0)
  assert.equal(created.payload.scriptContent, '[HE:55 00] [DE[2]|AB] [CRC16]')
  assert.equal(created.payload.mappingJson, '{"field0":"temp"}')
  assert.equal(created.payload.sourceParserUid, 'p-1')
  assert.equal(created.payload.sourceParserVersion, '1.2.0')

  const updated = buildTagRuleCodecPayload({
    id: 'tag-existing',
    name: '',
    fallbackName: 'Fallback Rule',
    rule: '[H:#AA] [S:,] [D?]',
    mappingJson: '',
    enabled: true
  })
  assert.equal(updated.ok, true)
  assert.equal(updated.payload.id, 'tag-existing')
  assert.equal(updated.payload.name, 'Fallback Rule')
  assert.equal(updated.payload.enabled, 1)
  assert.equal(updated.payload.mappingJson, '{}')

  assert.equal(buildTagRuleCodecPayload({ rule: '' }).ok, false)
  assert.equal(buildTagRuleCodecPayload({ rule: '[BAD]' }).ok, false)
  assert.equal(buildTagRuleCodecPayload({ rule: '[H:#AA]', mappingJson: '[]' }).ok, false)
  assert.equal(buildTagRuleCodecPayload({ rule: '[H:#AA]', mappingJson: '{bad' }).ok, false)
})
