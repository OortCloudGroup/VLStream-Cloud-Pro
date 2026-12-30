import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import * as Vue from 'vue'
import { compileScript, parse } from 'vue/compiler-sfc'
import { baseParse } from '@vue/compiler-dom'

const readSfc = relPath => {
  const source = readFileSync(new URL(relPath, import.meta.url), 'utf8')
  const { descriptor, errors } = parse(source)
  assert.deepEqual(errors, [], `SFC parse errors in ${relPath}`)
  return { source, descriptor, ast: baseParse(descriptor.template.content) }
}

const collectNodes = ast => {
  const nodes = []
  const visit = (node, ancestors = []) => {
    if (node.type === 1) nodes.push({ node, ancestors })
    for (const child of node.children || []) visit(child, [...ancestors, node])
  }
  visit(ast)
  return nodes
}

const getStaticClassList = node => {
  const prop = node.props?.find(p => p.name === 'class' && p.type === 6)
  return prop?.value?.content?.split(/\s+/).filter(Boolean) || []
}

const getAttr = (node, name) =>
  node.props?.find(p => p.name === name && p.type === 6)?.value?.content

const getProp = (node, name) =>
  node.props?.find(p => p.name === name || (p.name === 'bind' && p.arg?.content === name))

const getBoundProp = (node, name) =>
  node.props?.find(p => p.name === 'bind' && p.arg?.content === name)

test('VideoSquareSceneWorkspace removes top inset strip and forwards active & themeMode to both views', () => {
  const { descriptor, ast } = readSfc('../src/views/VideoAggregation/components/VideoSquareSceneWorkspace.vue')
  const nodes = collectNodes(ast)

  const stageCanvas = nodes.find(({ node }) => getStaticClassList(node).includes('stage-canvas'))?.node
  assert.ok(stageCanvas, 'stage-canvas element should exist')
  const stageStyle = getProp(stageCanvas, 'style')
  assert.ok(stageStyle?.exp?.content.includes('--toolbar-inset'), 'stage-canvas must bind --toolbar-inset')
  assert.equal(stageStyle.exp.content.includes("mode === 'bim'"), false, '--toolbar-inset must apply to topology too')

  const unifiedStage = nodes.find(({ node }) => getStaticClassList(node).includes('unified-stage'))?.node
  assert.ok(unifiedStage, 'unified-stage element should exist')
  assert.equal(getProp(unifiedStage, 'style'), undefined, 'unified-stage must not apply top padding')

  const inUnifiedStage = ({ ancestors }) =>
    ancestors.some(a => getStaticClassList(a).includes('unified-stage'))

  const topoNode = nodes.find(item => item.node.tag === 'VideoSquareTopology' && inUnifiedStage(item))?.node
  assert.ok(topoNode, 'VideoSquareTopology should be rendered inside unified-stage')
  assert.equal(getProp(topoNode, 'active')?.exp?.content, 'active')
  assert.equal(getProp(topoNode, 'theme-mode')?.exp?.content, 'theme')

  const bimNode = nodes.find(item => item.node.tag === 'VideoSquareBim' && inUnifiedStage(item))?.node
  assert.ok(bimNode, 'VideoSquareBim should be rendered inside unified-stage')
  assert.equal(getProp(bimNode, 'active')?.exp?.content, 'active')
  assert.equal(getProp(bimNode, 'theme-mode')?.exp?.content, 'theme')

  const styles = descriptor.styles.map(s => s.content).join('\n')
  assert.equal(/\.unified-stage\s*\{[^}]*padding-top/i.test(styles), false)
})

test('VideoSquareBim declares active prop and passes it to BimStudio3D', () => {
  const { descriptor, ast } = readSfc('../src/views/VideoAggregation/components/VideoSquareBim.vue')
  const nodes = collectNodes(ast)
  assert.match(descriptor.scriptSetup.content, /\bactive\s*:/)
  const studioNode = nodes.find(({ node }) => node.tag === 'BimStudio3D')?.node
  assert.ok(studioNode)
  assert.equal(getProp(studioNode, 'active')?.exp?.content, 'active')
})

test('VideoLayoutControls exposes #square-scene-tools-slot inside .layout-button-group and collapses when empty', () => {
  const { descriptor, ast } = readSfc('../src/components/VideoLayoutControls.vue')
  const nodes = collectNodes(ast)

  const slotEntry = nodes.find(({ node }) => getAttr(node, 'id') === 'square-scene-tools-slot')
  assert.ok(slotEntry, '#square-scene-tools-slot must exist')
  assert.ok(
    slotEntry.ancestors.some(a => getStaticClassList(a).includes('layout-button-group')),
    '#square-scene-tools-slot must be inside .layout-button-group'
  )

  const styles = descriptor.styles.map(s => s.content).join('\n')
  assert.match(styles, /\.scene-tools-slot:empty\s*\{\s*display:\s*none;\s*\}/s)
})

test('BimStudio3D and VideoSquareTopology collapse toolbars into SceneFloatingTools and preserve scoped themes across Teleport', () => {
  for (const [name, relPath] of [
    ['BimStudio3D', '../src/views/VideoAggregation/components/BimStudio3D.vue'],
    ['VideoSquareTopology', '../src/views/VideoAggregation/components/VideoSquareTopology.vue'],
  ]) {
    const { descriptor, ast } = readSfc(relPath)
    const nodes = collectNodes(ast)
    assert.match(descriptor.scriptSetup.content, /const\s+toolsOpen\s*=\s*ref\(\s*false\s*\)/, `${name} must start collapsed`)

    const floatingTools = nodes.find(({ node }) => node.tag === 'SceneFloatingTools')?.node
    assert.ok(floatingTools, `${name} must render SceneFloatingTools`)
    assert.equal(getProp(floatingTools, 'active')?.exp?.content, 'active')

    for (const forbiddenClass of ['studio-toolbar', 'topo-toolbar', 'camera-strip', 'bim-legend']) {
      const found = nodes.some(({ node }) => getStaticClassList(node).includes(forbiddenClass))
      assert.equal(found, false, `${name} must not render ${forbiddenClass} directly on the stage`)
    }
  }

  // Verify GLB file input stays outside SceneFloatingTools and BIM wraps teleported slots with theme & accent.
  const bim = readSfc('../src/views/VideoAggregation/components/BimStudio3D.vue')
  const bimNodes = collectNodes(bim.ast)
  const glbInput = bimNodes.find(
    ({ node }) => node.tag === 'input' && node.props?.some(p => p.name === 'ref' && p.value?.content === 'glbInputRef')
  )
  assert.ok(glbInput, 'glbInputRef input must exist')
  assert.equal(
    glbInput.ancestors.some(a => a.tag === 'SceneFloatingTools'),
    false,
    'glbInputRef must stay outside SceneFloatingTools'
  )

  const bimContentWrap = bimNodes.find(
    ({ node, ancestors }) =>
      getStaticClassList(node).includes('bim-tools-content') &&
      ancestors.some(a => a.tag === 'SceneFloatingTools')
  )?.node
  assert.ok(bimContentWrap, 'BimStudio3D must wrap default slot content in .bim-tools-content')
  assert.match(getBoundProp(bimContentWrap, 'class')?.exp?.content || '', /theme-/)
  assert.doesNotMatch(bim.descriptor.template.content, /--bim-accent.*effectiveTemplate\.accent/)
  const styles = bim.descriptor.styles.map(s => s.content).join('\n')
  assert.match(styles, /\.bim-head-wrap,\s*\.bim-tools-content\s*\{\s*--bim-accent:\s*var\(--sw-accent/)
  assert.match(styles, /\.seg-btn\.is-active\s*\{\s*background:\s*var\(--bim-accent\)/)
  assert.match(styles, /\.action-pill\.is-editing,\s*\.action-pill\.is-primary\s*\{\s*background:\s*var\(--bim-accent\)/)

  // Verify Topology wraps teleported slots with .is-dark.
  const topoNodes = collectNodes(readSfc('../src/views/VideoAggregation/components/VideoSquareTopology.vue').ast)
  const topoContentWrap = topoNodes.find(
    ({ node, ancestors }) =>
      getStaticClassList(node).includes('topo-tools-content') &&
      ancestors.some(a => a.tag === 'SceneFloatingTools')
  )?.node
  assert.ok(topoContentWrap, 'VideoSquareTopology must wrap default slot content in .topo-tools-content')
  assert.match(getBoundProp(topoContentWrap, 'class')?.exp?.content || '', /is-dark/)
})

test('video-square-design.css keeps fullscreen floating toolbar visible while SceneFloatingTools panel is open', () => {
  const designCss = readFileSync(new URL('../src/views/VideoAggregation/video-square-design.css', import.meta.url), 'utf8')
  assert.match(designCss, /\.square-floating-tools:has\(\.scene-tools-dock\.is-open\)/)
  assert.match(designCss, /\.square-floating-tools:has\(\.scene-tools-dock\.is-open\)\s*\*/)
})

test('SceneFloatingTools teleports into shared toolbar slot, clamps inline panel bounds, and handles outside click, Escape, and active reset', async context => {
  const { descriptor, ast } = readSfc('../src/views/VideoAggregation/components/SceneFloatingTools.vue')
  const teleportNode = collectNodes(ast).find(({ node }) => node.tag === 'Teleport')?.node
  assert.ok(teleportNode, 'SceneFloatingTools must render inside Teleport')
  assert.equal(getProp(teleportNode, 'if')?.exp?.content, 'active', 'Teleport must only mount when active')

  const styles = descriptor.styles.map(s => s.content).join('\n')
  assert.match(styles, /\.scene-tools-dock\.is-inline\s*\{[^}]*position:\s*relative/s)
  assert.match(styles, /\.scene-tools-dock\.is-inline\s+\.scene-tools-trigger\s*\{[^}]*width:\s*24px/s)
  assert.match(styles, /\.scene-tools-dock\.is-inline\s+\.scene-tools-panel\s*\{[^}]*--panel-shift-x/s)

  const compiled = compileScript(descriptor, { id: 'scene-floating-tools-test' })
  const code = compiled.content
    .replace(/^import .*$/gm, '')
    .replace('export default', 'return')

  const listeners = new Map()
  const overlayEl = { nodeType: 1 }
  const slotEl = { id: 'square-scene-tools-slot' }
  let modalOpen = false
  let focused = 0

  const prevWindow = globalThis.window
  const prevDocument = globalThis.document
  const prevGetComputedStyle = globalThis.getComputedStyle

  globalThis.window = {
    innerWidth: 1200,
    addEventListener(type, fn) {
      if (!listeners.has(type)) listeners.set(type, new Set())
      listeners.get(type).add(fn)
    },
    removeEventListener(type, fn) {
      listeners.get(type)?.delete(fn)
    },
  }
  globalThis.document = {
    getElementById(id) {
      return id === 'square-scene-tools-slot' ? slotEl : null
    },
    querySelectorAll(selector) {
      if (selector.includes('el-overlay-dialog') && modalOpen) return [overlayEl]
      return []
    },
  }
  globalThis.getComputedStyle = () => ({ display: modalOpen ? 'block' : 'none' })
  overlayEl.closest = () => overlayEl

  context.after(() => {
    if (prevWindow === undefined) delete globalThis.window
    else globalThis.window = prevWindow
    if (prevDocument === undefined) delete globalThis.document
    else globalThis.document = prevDocument
    if (prevGetComputedStyle === undefined) delete globalThis.getComputedStyle
    else globalThis.getComputedStyle = prevGetComputedStyle
  })

  const deps = {
    ...Object.fromEntries(
      Object.entries(Vue).filter(([k]) => /^[$A-Za-z_][\w$]*$/.test(k) && k !== 'default')
    ),
    Close: {},
  }
  const Component = new Function(...Object.keys(deps), code)(...Object.values(deps))

  const props = Vue.reactive({
    modelValue: false,
    title: '工具栏',
    tone: 'light',
    active: true,
    hasIndicator: false,
    indicatorTone: 'accent',
    toolbarSlotId: 'square-scene-tools-slot',
  })

  const scope = Vue.effectScope()
  const state = scope.run(() =>
    Component.setup(props, {
      emit(event, val) {
        if (event === 'update:modelValue') props.modelValue = val
      },
      expose() {},
    })
  )

  state.syncToolbarTarget()
  assert.equal(state.isInline.value, true)

  const dockTarget = { id: 'inside-dock' }
  const modalTarget = { closest: sel => (sel.includes('.el-overlay') ? {} : null) }
  const outsideTarget = { closest: () => null }
  state.dockRef.value = { contains: target => target === dockTarget }
  state.triggerRef.value = { focus() { focused++ } }

  let mockRect = { left: -20, right: 372, width: 392 }
  state.panelRef.value = {
    offsetWidth: 392,
    getBoundingClientRect: () => mockRect,
  }

  // Toggle open and verify left-overflow clamping + listener setup
  state.toggle()
  await Vue.nextTick()
  await Vue.nextTick()
  assert.equal(props.modelValue, true)
  assert.equal(state.panelShiftStyle.value?.['--panel-shift-x'], '32px')
  assert.equal(listeners.get('pointerdown')?.size, 1)
  assert.equal(listeners.get('keydown')?.size, 1)
  assert.equal(listeners.get('resize')?.size, 1)

  // Verify right-overflow clamping on resize
  mockRect = { left: 828, right: 1220, width: 392 }
  for (const fn of listeners.get('resize')) fn()
  await Vue.nextTick()
  assert.equal(state.panelShiftStyle.value?.['--panel-shift-x'], '-32px')

  // Click inside dock or Element Plus overlay does NOT close
  for (const target of [dockTarget, modalTarget]) {
    for (const fn of listeners.get('pointerdown')) fn({ target })
  }
  await Vue.nextTick()
  assert.equal(props.modelValue, true)

  // Click outside closes and resets shift
  for (const fn of listeners.get('pointerdown')) fn({ target: outsideTarget })
  await Vue.nextTick()
  assert.equal(props.modelValue, false)
  assert.equal(state.panelShiftStyle.value, undefined)
  assert.equal(listeners.get('pointerdown')?.size, 0)

  // Reopen, Escape ignored when IME composing or modal open, otherwise closes and restores focus
  state.toggle()
  await Vue.nextTick()
  for (const fn of listeners.get('keydown')) fn({ key: 'Escape', isComposing: true, preventDefault() {} })
  assert.equal(props.modelValue, true)

  modalOpen = true
  for (const fn of listeners.get('keydown')) fn({ key: 'Escape', isComposing: false, preventDefault() {} })
  assert.equal(props.modelValue, true)

  modalOpen = false
  let prevented = false
  for (const fn of listeners.get('keydown')) fn({ key: 'Escape', isComposing: false, preventDefault() { prevented = true } })
  await Vue.nextTick()
  assert.equal(prevented, true)
  assert.equal(props.modelValue, false)
  assert.equal(focused, 1)

  // Leaving view (active = false) closes an open panel
  state.toggle()
  await Vue.nextTick()
  assert.equal(props.modelValue, true)
  props.active = false
  await Vue.nextTick()
  assert.equal(props.modelValue, false)

  scope.stop()
  assert.equal(listeners.get('pointerdown')?.size, 0)
  assert.equal(listeners.get('keydown')?.size, 0)
  assert.equal(listeners.get('resize')?.size, 0)
})
