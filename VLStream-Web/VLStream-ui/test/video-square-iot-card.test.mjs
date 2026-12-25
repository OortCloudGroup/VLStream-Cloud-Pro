import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import * as THREE from 'three'
import { parse } from 'vue/compiler-sfc'
import { baseParse } from '@vue/compiler-dom'
import { createPinLayer } from '../src/utils/bim3d/pinLayer.js'

const readSfc = relPath => {
  const source = readFileSync(new URL(relPath, import.meta.url), 'utf8')
  const { descriptor, errors } = parse(source)
  assert.deepEqual(errors, [], `SFC parse errors in ${relPath}`)
  return { source, descriptor, ast: baseParse(descriptor.template.content) }
}

const collectNodes = ast => {
  const nodes = []
  const visit = node => {
    if (node.type === 1) nodes.push(node)
    for (const child of node.children || []) visit(child)
  }
  visit(ast)
  return nodes
}

const getProp = (node, name) =>
  node.props?.find(p => p.name === name || (p.name === 'bind' && p.arg?.content === name))

test('VideoSquareSceneWorkspace renders VideoSquareIotDeviceCard instead of IotDeviceControlDrawer', () => {
  const { source, ast } = readSfc('../src/views/VideoAggregation/components/VideoSquareSceneWorkspace.vue')
  const nodes = collectNodes(ast)

  assert.ok(nodes.some(n => n.tag === 'VideoSquareIotDeviceCard'), 'must render VideoSquareIotDeviceCard')
  assert.equal(nodes.some(n => n.tag === 'IotDeviceControlDrawer'), false, 'must not render IotDeviceControlDrawer')
  assert.equal(source.includes('/iot-devices/'), false, 'must not navigate to /iot-devices/')

  const card = nodes.find(n => n.tag === 'VideoSquareIotDeviceCard')
  assert.equal(getProp(card, 'portal')?.exp?.content, 'portal', 'card must teleport to fullscreen-aware portal')
  assert.equal(getProp(card, 'theme')?.exp?.content, 'theme', 'card must inherit workspace theme')
})

test('VideoSquareIotDeviceCard is strictly in-place with zero router navigation and toggles control/detail inside the card', () => {
  const { source, descriptor, ast } = readSfc('../src/views/VideoAggregation/components/VideoSquareIotDeviceCard.vue')
  const nodes = collectNodes(ast)
  const script = descriptor.scriptSetup?.content || ''

  assert.equal(/\buseRouter\b/.test(script), false, 'card must not import/use vue-router')
  assert.equal(/\brouter\.push\b|\bwindow\.open\b/.test(script), false, 'card must not trigger route navigation')
  assert.equal(source.includes('/iot-devices/'), false, 'card must not reference /iot-devices/ route')
  assert.equal(source.includes('打开完整设备详情'), false, 'card must not show jump-out detail link')

  const teleport = nodes.find(n => n.tag === 'Teleport')
  assert.ok(teleport, 'card must use Teleport')
  assert.equal(getProp(teleport, 'to')?.exp?.content, 'portal')

  const detailPanel = nodes.find(n => n.tag === 'UnifiedDeviceDetailPanel')
  assert.ok(detailPanel, 'card must embed UnifiedDeviceDetailPanel for in-place full detail')
  assert.equal(getProp(detailPanel, 'allow-navigation')?.exp?.content, 'false', 'embedded detail panel must disable navigation')

  const styles = descriptor.styles.map(s => s.content).join('\n')
  const zIndexMatch = styles.match(/\.vls-iot-card-overlay\s*\{[^}]*z-index:\s*(\d+)/s)
  assert.ok(zIndexMatch, 'overlay must declare explicit z-index')
  assert.ok(Number(zIndexMatch[1]) < 2000, 'overlay z-index must stay below Element Plus poppers/dialogs (2000+)')
})

test('UnifiedDeviceDetailPanel gates route-leaving links behind allowNavigation (default true)', () => {
  const { descriptor, ast } = readSfc('../src/components/UnifiedDeviceDetailPanel.vue')
  const script = descriptor.scriptSetup?.content || ''
  assert.match(script, /allowNavigation\s*:\s*\{\s*type:\s*Boolean,\s*default:\s*true\s*\}/)
  assert.match(script, /function\s+openModelEditor\s*\(\)\s*\{\s*if\s*\(!props\.allowNavigation\b/)

  const template = descriptor.template.content
  assert.equal((template.match(/openModelEditor/g) || []).length, 2)
  assert.equal((template.match(/allowNavigation\s*&&\s*(?:\(mode === 'modal' \|\| mode === 'drawer'\) && )?isBound && activeDeviceId/g) || []).length, 2)
  const nodes = collectNodes(ast)
  const modelEditBtns = nodes.filter(n => n.props?.some(p => p.name === 'on' && p.arg?.content === 'click' && p.exp?.content === 'openModelEditor'))
  assert.equal(modelEditBtns.length, 2)
  for (const btn of modelEditBtns) {
    assert.equal(getProp(btn, 'if')?.exp?.content, 'allowNavigation', 'model editor link must require allowNavigation')
  }
})

test('BimStudio3D and VideoSquareTopology resolve playable video devices and visual metadata via shared helpers', () => {
  for (const relPath of [
    '../src/views/VideoAggregation/components/BimStudio3D.vue',
    '../src/views/VideoAggregation/components/VideoSquareTopology.vue'
  ]) {
    const { descriptor } = readSfc(relPath)
    const script = descriptor.scriptSetup?.content || ''
    assert.match(script, /\bresolvePlayableVideoDevice\b/, `${relPath} must use resolvePlayableVideoDevice`)
    assert.match(script, /\bresolveDeviceVisualMeta\b/, `${relPath} must use resolveDeviceVisualMeta`)
  }
  const bimScript = readSfc('../src/views/VideoAggregation/components/BimStudio3D.vue').descriptor.scriptSetup?.content || ''
  assert.match(bimScript, /const inspectedPin = computed\(\(\) => hoveredPin\.value \|\| null\)/)
})

test('createPinLayer renders non-camera typed icons for sub-devices and unbound gateways and camera only for playable streams', context => {
  const makeEl = () => {
    const el = {
      className: '',
      title: '',
      textContent: '',
      style: { setProperty() {} },
      attrs: {},
      children: [],
      setAttribute(name, val) { this.attrs[name] = val },
      append(...nodes) { this.children.push(...nodes) },
      remove() {}
    }
    return el
  }
  const prevDoc = globalThis.document
  globalThis.document = { createElement: makeEl, createElementNS: (_, tag) => ({ ...makeEl(), tag }) }
  context.after(() => {
    if (prevDoc === undefined) delete globalThis.document
    else globalThis.document = prevDoc
  })

  const scene = new THREE.Scene()
  const layer = createPinLayer({ scene, callbacks: {}, surfaceAt: () => ({ height: 4, floorIndex: 0 }) })
  context.after(() => layer.dispose())

  layer.setPins({
    pins: [
      {
        deviceId: 'phase-a-sub-01',
        deviceName: 'RS485温湿度探头',
        nodeType: 'SUB_DEVICE',
        parentDeviceId: 'phase-a-main-01',
        isVideoDevice: true,
        category: 'VIDEO',
        videoDevice: null,
        x: 200,
        y: 200,
        floorIndex: 0,
        onlineStatus: 'ONLINE'
      },
      {
        deviceId: 'phase-a-main-01',
        deviceName: '配电房主控盒',
        nodeType: 'GATEWAY',
        isVideoDevice: true,
        category: 'VIDEO',
        videoDevice: null,
        x: 320,
        y: 200,
        floorIndex: 0,
        onlineStatus: 'ONLINE'
      },
      {
        deviceId: 'ONVIF:13',
        deviceName: '摄像头-onvif-13',
        nodeType: 'DIRECT',
        isVideoDevice: true,
        category: 'VIDEO',
        videoDevice: { id: 'ONVIF:13' },
        x: 440,
        y: 200,
        floorIndex: 0,
        onlineStatus: 'ONLINE'
      }
    ]
  })

  const buttons = []
  scene.traverse(node => {
    if (node.isCSS2DObject) buttons.push(node.element)
  })
  const byTitle = name => buttons.find(btn => btn.title === name)
  const pathOf = btn => btn?.children?.[0]?.children?.[0]?.attrs?.d || ''

  const probe = byTitle('RS485温湿度探头')
  assert.match(probe.className, /\bb3-sub\b/)
  assert.match(probe.className, /\bb3-icon-sensor\b/)
  assert.equal(probe.className.includes('b3-video'), false)
  assert.notEqual(pathOf(probe), 'M3 7h12v10H3z M15 10l6-3v10l-6-3z')

  const box = byTitle('配电房主控盒')
  assert.match(box.className, /\bb3-gateway\b/)
  assert.match(box.className, /\bb3-icon-gateway\b/)
  assert.equal(box.className.includes('b3-video'), false)
  assert.notEqual(pathOf(box), 'M3 7h12v10H3z M15 10l6-3v10l-6-3z')

  const cam = byTitle('摄像头-onvif-13')
  assert.match(cam.className, /\bb3-video\b/)
  assert.match(cam.className, /\bb3-icon-video\b/)
  assert.equal(pathOf(cam), 'M3 7h12v10H3z M15 10l6-3v10l-6-3z')
})

test('OtherDevices and SubDeviceManagerDrawer keep IotDeviceControlDrawer unchanged', () => {
  for (const relPath of [
    '../src/views/VideoAggregation/OtherDevices.vue',
    '../src/components/SubDeviceManagerDrawer.vue'
  ]) {
    const { ast } = readSfc(relPath)
    assert.ok(collectNodes(ast).some(n => n.tag === 'IotDeviceControlDrawer'), `${relPath} should keep IotDeviceControlDrawer`)
  }
})
