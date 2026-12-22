import { test } from 'node:test'
import assert from 'node:assert/strict'
import {
  LUA_PRESETS,
  applyLuaPreset,
  buildSampleInputForState,
  compileProtoTagsPreviewLua,
  createConditionBlock,
  createDefaultLuaBuilderState,
  createEncodeBlock,
  createExtractBlock,
  formatLuaCode,
  generateLuaFromBlocks,
  isLuaCodecScript
} from '../src/utils/iotLuaBuilder.mjs'

test('default HEX preset generates valid Lua decode script with header check, CRC16, and condition', () => {
  const state = createDefaultLuaBuilderState([])
  const lua = generateLuaFromBlocks(state)
  assert.match(lua, /function decode\(hex, text, bytes\)/)
  assert.match(lua, /bytes\[1\] ~= 0x55 or bytes\[2\] ~= 0x00/)
  assert.match(lua, /bit\.crc16\(bytes, 1, #bytes - 2\)/)
  assert.match(lua, /bit\.int16be\(bytes, 3\)/)
  assert.match(lua, /bit\.uint16be\(bytes, 5\)/)
  assert.match(lua, /if status_raw == 1 then/)
  const sample = buildSampleInputForState(state)
  assert.equal(sample.format, 'HEX')
  assert.ok(sample.payload.startsWith('55 00 '))
  // Header(2) + int16(2) + uint16(2) + uint8(1) + crc16(2) = 9 bytes
  assert.equal(sample.payload.split(/\s+/).length, 9)
})

test('ASCII, JSON, and ENCODE presets generate matching scripts and samples', () => {
  const state = createDefaultLuaBuilderState([])

  applyLuaPreset(state, 'ASCII_CSV')
  const asciiLua = generateLuaFromBlocks(state)
  assert.match(asciiLua, /string\.split\(clean, ','\)/)
  assert.match(asciiLua, /parts\[1\] ~= '#AA'/)
  const asciiSample = buildSampleInputForState(state)
  assert.equal(asciiSample.format, 'ASCII')
  assert.ok(asciiSample.payload.startsWith('#AA,'))

  applyLuaPreset(state, 'JSON_PAYLOAD')
  const jsonLua = generateLuaFromBlocks(state)
  assert.match(jsonLua, /json\.decode\(text\)/)
  assert.match(jsonLua, /data\.payload\.temp/)
  const jsonSample = buildSampleInputForState(state)
  assert.equal(jsonSample.format, 'JSON')
  assert.equal(JSON.parse(jsonSample.payload).payload.temp, 26.5)

  applyLuaPreset(state, 'DOWNLINK_HEX_CMD')
  const encLua = generateLuaFromBlocks(state)
  assert.match(encLua, /function encode\(command\)/)
  assert.match(encLua, /bit\.packInt16be/)
  assert.match(encLua, /bit\.crc16\(frame\)/)
  assert.match(encLua, /return \{ hex = bit\.tohex\(frame\) \}/)
  const encSample = buildSampleInputForState(state)
  assert.equal(encSample.format, 'JSON')
  assert.equal(JSON.parse(encSample.payload).params.target_temp, 26.5)

  state.targetFormat = 'JSON'
  assert.match(generateLuaFromBlocks(state), /return \{ text = json\.encode\(out\) \}/)
  assert.equal(LUA_PRESETS.length, 4)
})

test('block helpers, formatter, and Lua script detection work cleanly', () => {
  const state = createDefaultLuaBuilderState([])
  const ext = createExtractBlock({ identifier: 'cpu_usage', name: 'CPU使用率', dataType: 'DOUBLE' }, 'HEX', state.blocks)
  assert.equal(ext.identifier, 'cpu_usage')
  assert.equal(ext.offset, 8)
  const cond = createConditionBlock([ext])
  assert.equal(cond.sourceField, 'cpu_usage')
  const enc = createEncodeBlock({ identifier: 'power', name: '开关', dataType: 'INT' }, [])
  assert.equal(enc.dataType, 'int16be')

  const formatted = formatLuaCode('function decode(h,t,b)\nlocal x=1\nif x==1 then\nreturn {\na=x\n}\nend\nend')
  assert.equal(
    formatted,
    'function decode(h,t,b)\n  local x=1\n  if x==1 then\n    return {\n      a=x\n    }\n  end\nend'
  )

  assert.equal(isLuaCodecScript({ codecType: 'SANDBOX_SCRIPT', scriptContent: 'function decode(h,t,b)\n  local x = bit.int16be(b, 1)\n  return { x = x }\nend' }), true)
  assert.equal(isLuaCodecScript({ codecType: 'SANDBOX_SCRIPT', scriptContent: 'function decode(h,t,b){return {x:1};}' }), false)
  assert.equal(isLuaCodecScript({ codecType: 'TAG_RULE', scriptContent: '[D[2]]' }), false)
})

test('compileProtoTagsPreviewLua compiles tag sequence into readable Lua decode code', () => {
  const lua = compileProtoTagsPreviewLua(
    '[HE:55 00] [DE[2]|AB] [DE[2]|AB] [CRC16]',
    '{"field0":{"identifier":"temperature","scale":0.1}}'
  )
  assert.match(lua, /function decode\(hex, text, bytes\)/)
  assert.match(lua, /local lit_0 = \{ 85, 0 \}/)
  assert.match(lua, /bit\.bytesMatch\(bytes, pos, lit_0\)/)
  assert.match(lua, /bit\.readInt\(bytes, pos, 2, 'AB', false\)/)
  assert.match(lua, /bit\.crc16\(bytes, 1, pos - 1\)/)
  assert.match(lua, /identifier = 'temperature'/)
})
