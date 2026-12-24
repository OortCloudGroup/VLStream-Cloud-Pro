import { test } from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import {
  buildCollapsedDetailSummary,
  buildMainDetailSnapshot,
  buildWorkingModelSnapshot,
  computeVisibleSubModelChips,
  filterAttachableSubModels,
  isMainDetailDirty,
  isWorkingModelDirty,
  normalizeEditorTab,
  resolveActiveBizTarget,
  resolveSubModelLabel
} from '../src/utils/bizSubModelStrip.mjs'
import {
  countCodecLines,
  formatCodecDirection,
  summarizeCodecScript
} from '../src/utils/proLabels.js'

test('resolveSubModelLabel prefers displayAlias, then subProduct.name, then subProductId', () => {
  assert.equal(resolveSubModelLabel({ displayAlias: ' 打印机 ', subProduct: { name: '网络打印机' }, subProductId: 'p1' }), '打印机')
  assert.equal(resolveSubModelLabel({ displayAlias: '   ', subProduct: { name: '温湿度探头' }, subProductId: 'p2' }), '温湿度探头')
  assert.equal(resolveSubModelLabel({ subProductId: 'p3' }), 'p3')
  assert.equal(resolveSubModelLabel(null), '')
})

test('computeVisibleSubModelChips caps visible items and promotes active overflow chip', () => {
  const items = Array.from({ length: 8 }, (_, idx) => ({
    subProductId: `sub-${idx + 1}`,
    subProduct: { name: `子模型${idx + 1}` }
  }))

  const normal = computeVisibleSubModelChips(items, 'sub-2', 6)
  assert.equal(normal.hasMore, true)
  assert.equal(normal.overflowCount, 2)
  assert.deepEqual(normal.visibleChips.map(i => i.subProductId), ['sub-1', 'sub-2', 'sub-3', 'sub-4', 'sub-5', 'sub-6'])

  const promoted = computeVisibleSubModelChips(items, 'sub-8', 6)
  assert.equal(promoted.hasMore, true)
  assert.equal(promoted.overflowCount, 2)
  assert.deepEqual(promoted.visibleChips.map(i => i.subProductId), ['sub-1', 'sub-2', 'sub-3', 'sub-4', 'sub-5', 'sub-8'])

  const small = computeVisibleSubModelChips(items.slice(0, 4), '', 6)
  assert.equal(small.hasMore, false)
  assert.equal(small.overflowCount, 0)
  assert.equal(small.visibleChips.length, 4)
})

test('filterAttachableSubModels excludes self and attached items, sorts SUB_DEVICE first, and filters keyword', () => {
  const rows = [
    { product: { id: 'main', name: '主机', productKey: 'MAIN-1', nodeType: 'DIRECT', vendor: 'A' } },
    { product: { id: 'attached', name: '已挂传感器', productKey: 'SUB-0', nodeType: 'SUB_DEVICE', vendor: 'A' } },
    { product: { id: 'direct-1', name: '直连电表', productKey: 'MTR-1', nodeType: 'DIRECT', vendor: 'VendorB' } },
    { id: 'sub-1', name: '温湿度传感器', productKey: 'TH-1', nodeType: 'SUB_DEVICE', vendor: 'VendorC' },
    { id: 'sub-1', name: '重复条目', productKey: 'TH-1', nodeType: 'SUB_DEVICE', vendor: 'VendorC' }
  ]

  const all = filterAttachableSubModels(rows, 'main', [{ subProductId: 'attached' }])
  assert.deepEqual(all.map(p => p.id), ['sub-1', 'direct-1'])

  const filtered = filterAttachableSubModels(rows, 'main', [{ subProductId: 'attached' }], 'vendorb')
  assert.deepEqual(filtered.map(p => p.id), ['direct-1'])
})

test('resolveActiveBizTarget falls back to main productId when no sub-model is selected', () => {
  assert.equal(resolveActiveBizTarget('main-1', ''), 'main-1')
  assert.equal(resolveActiveBizTarget('main-1', '   '), 'main-1')
  assert.equal(resolveActiveBizTarget('main-1', 'sub-9'), 'sub-9')
})

test('normalizeEditorTab maps legacy info tab to tsl with expanded details', () => {
  assert.deepEqual(normalizeEditorTab('info'), { tab: 'tsl', expandDetails: true })
  assert.deepEqual(normalizeEditorTab('biz'), { tab: 'biz', expandDetails: false })
  assert.deepEqual(normalizeEditorTab('shadow'), { tab: 'shadow', expandDetails: false })
  assert.deepEqual(normalizeEditorTab('control'), { tab: 'control', expandDetails: false })
  assert.deepEqual(normalizeEditorTab('tsl'), { tab: 'tsl', expandDetails: false })
  assert.deepEqual(normalizeEditorTab('unknown'), { tab: 'tsl', expandDetails: false })
  assert.deepEqual(normalizeEditorTab(''), { tab: 'tsl', expandDetails: false })
})

test('working model and main detail dirty snapshots ignore trait ordering and detect edits', () => {
  const tsl = { properties: [{ identifier: 'temp', name: '温度' }], events: [], services: [] }
  const base = buildWorkingModelSnapshot(tsl, ['b', 'a', 'a'])
  assert.equal(isWorkingModelDirty('', tsl, ['a', 'b']), false)
  assert.equal(isWorkingModelDirty(base, tsl, ['a', 'b']), false)
  assert.equal(isWorkingModelDirty(base, tsl, ['a', 'b', 'c']), true)
  assert.equal(isWorkingModelDirty(base, { ...tsl, properties: [] }, ['a', 'b']), true)

  const prod = { name: 'AI 摄像机', vendor: 'VLStream', nodeType: 'GATEWAY', protocolType: 'VLS_MQTT_V3', iconUrl: 'icon:camera', description: 'desc' }
  const detailBase = buildMainDetailSnapshot(prod, ['img1'])
  assert.equal(isMainDetailDirty(detailBase, { ...prod }, ['img1']), false)
  assert.equal(isMainDetailDirty(detailBase, { ...prod, name: '新名称' }, ['img1']), true)
  assert.equal(isMainDetailDirty(detailBase, { ...prod }, ['img1', 'img2']), true)
})

test('buildCollapsedDetailSummary produces concise read-only detail indicators', () => {
  const full = buildCollapsedDetailSummary(
    { nodeType: 'GATEWAY', protocolType: 'VLS_MQTT_V3', iconUrl: 'icon:camera', description: 'ready' },
    [],
    { formatNodeType: () => '网关主设备', formatProtocol: () => 'VLStream MQTT' }
  )
  assert.deepEqual(full, ['网关主设备', 'VLStream MQTT', '图标/简介已配置'])

  const partial = buildCollapsedDetailSummary(
    { nodeType: 'DIRECT', protocolType: 'MODBUS_TCP', iconUrl: 'icon:cpu', description: '' },
    [],
    { formatNodeType: () => '联网主设备', formatProtocol: () => 'Modbus TCP' }
  )
  assert.deepEqual(partial, ['联网主设备', 'Modbus TCP', '详情已部分配置'])

  const empty = buildCollapsedDetailSummary(
    { nodeType: 'DIRECT', protocolType: '', iconUrl: '', description: '' },
    [],
    { formatNodeType: () => '联网主设备' }
  )
  assert.deepEqual(empty, ['联网主设备', '待完善详情'])
})

test('DeviceModelEditor.vue enforces 3-tier layout and routes all 4 working tabs to activeWorkingProductId', () => {
  const source = readFileSync(
    new URL('../src/views/VideoAggregation/DeviceModelEditor.vue', import.meta.url),
    'utf8'
  )

  assert.equal(source.includes('biz-scope-bar'), false)
  assert.equal(source.includes('模型通用规则'), false)
  assert.equal(source.includes('按主设备实例调试'), false)
  assert.equal(source.includes('SubDeviceManagerDrawer'), false)
  assert.equal(source.includes("key: 'info'"), false)

  // Verify 3-tier DOM order: collapsible details card -> main/sub switcher -> 4 working tabs
  const detailPos = source.indexOf('class="dme-detail-card"')
  const stripPos = source.indexOf('class="biz-model-strip"')
  const tabsPos = source.indexOf('class="pro-underline-tabs"')
  assert.ok(detailPos > 0 && stripPos > detailPos && tabsPos > stripPos, 'expected 3-tier order: details -> strip -> 4 tabs')

  assert.ok(source.includes("const activeTab = ref('tsl')"))
  assert.ok(source.includes('const detailsExpanded = ref(false)'))
  assert.ok(source.includes('const traitsExpanded = ref(false)'))
  assert.equal(source.includes('dme-detail-meta'), false)
  assert.equal(source.includes('dme-basic-tag'), false)
  assert.equal(source.includes('网关接入'), false)
  assert.equal(source.includes('gateway-panel'), false)
  assert.equal(source.includes('gatewayDialog'), false)
  assert.equal(source.includes('协议接入配置'), false)
  assert.equal(source.includes('Lua 可视化编辑器'), false)
  assert.ok(source.includes("const recordFromSubTab = ref('codec')"))
  assert.ok(source.includes('selectedProtocolSupportsConnection'))
  assert.ok(source.includes('采集连接配置'))
  assert.ok(source.includes('IotLuaVisualEditor'))
  assert.ok(source.includes('v-model:view-mode="codecDialog.editorView"'))
  assert.ok(source.includes("codecDialog.visible && codecDialog.mode === 'online'"))
  assert.ok(source.includes('v-else-if="codecDialog.mode === \'upload\'"'))
  assert.ok(source.includes("v-else-if=\"codecDialog.visible && codecDialog.mode === 'plaza'\""))
  const basicTabsPos = source.indexOf('class="pro-underline-tabs dme-basic-tabs"')
  assert.ok(basicTabsPos > detailPos && basicTabsPos < stripPos, 'expected 基础信息 underline tab inside dme-detail-card')
  assert.ok(source.slice(basicTabsPos, basicTabsPos + 180).includes('基础信息'))
  const toolbarPos = source.indexOf('class="pro-toolbar"')
  const moreTraitsPos = source.indexOf('dme-more-traits-btn')
  const traitPanelPos = source.indexOf('class="trait-bar dme-trait-panel"')
  assert.ok(toolbarPos > tabsPos && moreTraitsPos > toolbarPos && traitPanelPos > moreTraitsPos, 'expected 预置能力 panel collapsed behind 更多 button after toolbar')
  assert.ok(source.includes('activeWorkingProductId.value'))
  assert.ok(source.includes('requestSwitchDevice'))
  assert.ok(source.includes('IotTemplateLibraryPanel'))
  assert.ok(source.includes('node-scope="SUB_DEVICE"'))
  assert.ok(source.includes('onSubModelAttachedFromTemplate'))

  // Guard buildTslPersistPayload so mainProduct never overwrites a sub-model
  const persistStart = source.indexOf('function buildTslPersistPayload(')
  const persistBlock = source.slice(persistStart, source.indexOf('\nfunction ', persistStart + 10))
  assert.ok(persistBlock.includes('isEditingSubModel.value'))
  assert.ok(persistBlock.includes('mainProduct.value'))

  for (const fn of [
    'saveAllDraft',
    'handlePublish',
    'runAiGenerateTsl',
    'undoAiGenerateTsl',
    'reloadTriggers',
    'submitTrigger',
    'toggleTriggerEnabled',
    'batchToggleTriggers',
    'batchDeleteTriggers',
    'removeTrigger',
    'openAlarmLogsDrawer',
    'reloadSchedules',
    'submitSchedule',
    'toggleScheduleEnabled',
    'batchToggleSchedules',
    'batchDeleteSchedules',
    'removeSchedule',
    'handleRunScheduleNow',
    'openScheduleLogsDrawer',
    'submitWebhook',
    'submitOssRoute',
    'handleTestMqForm',
    'submitMq',
    'handleTestDbForm',
    'submitDb',
    'handleTestSavedRoute',
    'removeRoute',
    'saveProtoTagsAsCodec',
    'toggleCodecEnabled',
    'submitCodec',
    'removeCodec',
    'executeCodecDryRun',
    'runFeedSimulation',
    'loadDoc',
    'submitRestream'
  ]) {
    const start = source.indexOf(`function ${fn}(`)
    assert.ok(start >= 0, `expected function ${fn}`)
    const snippet = source.slice(start, start + 1400)
    const nextFn = snippet.indexOf('\nfunction ', 12)
    const nextAsyncFn = snippet.indexOf('\nasync function ', 12)
    const endCandidates = [nextFn, nextAsyncFn].filter(idx => idx > 0)
    const body = endCandidates.length ? snippet.slice(0, Math.min(...endCandidates)) : snippet
    assert.equal(
      /\bproductId\.value\b/.test(body),
      false,
      `${fn} must use activeWorkingProductId.value instead of productId.value`
    )
  }
})

test('pro underline tabs and DeviceModelEditor remove section divider lines', () => {
  const proDesign = readFileSync(
    new URL('../src/assets/style/pro-design.scss', import.meta.url),
    'utf8'
  )
  const tabsBlock = proDesign.match(/\.pro-underline-tabs\s*\{[\s\S]*?\}/)?.[0] || ''
  assert.ok(tabsBlock, 'expected .pro-underline-tabs block in pro-design.scss')
  assert.ok(tabsBlock.includes('border-bottom: none;'), 'expected border-bottom: none on .pro-underline-tabs')
  assert.equal(/border-bottom:\s*1px\b/.test(tabsBlock), false)

  const editor = readFileSync(
    new URL('../src/views/VideoAggregation/DeviceModelEditor.vue', import.meta.url),
    'utf8'
  )
  for (const selector of ['.dme-detail-card', '.dme-detail-body', '.dme-detail-footer', '.m2m-ref-panel']) {
    const escaped = selector.replace(/\./g, '\\.')
    const block = editor.match(new RegExp(`${escaped}\\s*\\{[\\s\\S]*?\\}`))?.[0] || ''
    assert.ok(block, `expected ${selector} block in DeviceModelEditor.vue`)
    assert.equal(/border-(top|bottom):\s*1px\b/.test(block), false, `${selector} should not define 1px divider border`)
  }
  const protoTreeBlock = editor.match(/\.dme-page\s+\.pro-proto-tree\s*\{[\s\S]*?\}/)?.[0] || ''
  assert.ok(protoTreeBlock.includes('border-right: none;'), 'expected border-right: none on .dme-page .pro-proto-tree')
})

test('codec helpers and DeviceModelEditor prevent double spinner, blocking ZLM probe, and bloated codec row', () => {
  assert.equal(formatCodecDirection('UPLINK'), '上行')
  assert.equal(formatCodecDirection('up'), '上行')
  assert.equal(formatCodecDirection('DOWNLINK'), '下行')
  assert.equal(formatCodecDirection('down'), '下行')
  assert.equal(formatCodecDirection('BOTH'), '双向')
  assert.equal(formatCodecDirection(''), '-')

  assert.equal(countCodecLines(''), 0)
  assert.equal(countCodecLines('line1\n\n  \nline2\r\nline3'), 3)

  assert.equal(summarizeCodecScript(''), '-')
  assert.equal(summarizeCodecScript('local a = 1\n  return   { a = a }'), 'local a = 1 return { a = a }')
  const truncated = summarizeCodecScript('a'.repeat(150), 110)
  assert.equal(truncated.length, 111)
  assert.ok(truncated.endsWith('…'))

  const editor = readFileSync(
    new URL('../src/views/VideoAggregation/DeviceModelEditor.vue', import.meta.url),
    'utf8'
  )
  assert.ok(editor.includes('workingSwitching && !loading'))
  assert.ok(editor.includes('bizBucketsLoading && !loading && !workingSwitching'))

  const bgStart = editor.indexOf('async function loadWorkingBusinessBuckets(')
  assert.ok(bgStart > 0, 'expected loadWorkingBusinessBuckets')
  const bgBody = editor.slice(bgStart, editor.indexOf('\nasync function ', bgStart + 20))
  assert.equal(bgBody.includes('getIotVideoIntegration'), false)
  assert.equal(bgBody.includes('getIotIntegrationDoc'), false)

  const rowStart = editor.indexOf('class="pro-codec-row"')
  assert.ok(rowStart > 0, 'expected .pro-codec-row')
  const rowEnd = editor.indexOf('<div class="codec-actions">', rowStart)
  const rowBlock = editor.slice(rowStart, rowEnd > rowStart ? rowEnd : rowStart + 1400)
  assert.ok(rowBlock.includes('summarizeCodecScript(codec.scriptContent)'))
  assert.equal(rowBlock.includes('{{ codec.scriptContent }}'), false)
})
