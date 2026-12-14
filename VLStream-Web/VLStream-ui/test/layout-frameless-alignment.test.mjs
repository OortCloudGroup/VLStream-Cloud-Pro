import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { parse } from 'vue/compiler-sfc'

const readText = relPath => readFileSync(new URL(relPath, import.meta.url), 'utf8')

const readStyles = relPath => {
  const { descriptor, errors } = parse(readText(relPath))
  assert.deepEqual(errors, [], `SFC parse errors in ${relPath}`)
  return descriptor.styles.map(style => style.content).join('\n')
}

test('app shell removes outer rounded card frame and flush-aligns layout content', () => {
  const layoutStyles = readStyles('../src/layout/index.vue')
  const layoutMain = layoutStyles.match(/\.layout-main\s*\{[^}]*\}/)?.[0] || ''
  assert.match(layoutMain, /align-items:\s*stretch/)
  assert.match(layoutMain, /gap:\s*0\b/)

  const layoutContent = layoutStyles.match(/\.layout-content\s*\{[^}]*\}/)?.[0] || ''
  assert.match(layoutContent, /border-radius:\s*0\b/)
  assert.match(layoutContent, /border:\s*none\b/)
  assert.match(layoutContent, /box-shadow:\s*none\b/)
  assert.match(layoutContent, /margin:\s*0\b/)
  assert.match(layoutContent, /height:\s*100%/)

  const compactContent = layoutStyles.match(/\.compact-video-nav\s+\.layout-content\s*\{[^}]*\}/)?.[0] || ''
  assert.match(compactContent, /margin:\s*0\b/)
  assert.match(compactContent, /height:\s*100%/)

  const globalCss = readText('../src/style.css')
  const globalLayoutContent = globalCss.match(/\.layout-content\s*\{[^}]*\}/)?.[0] || ''
  assert.match(globalLayoutContent, /padding:\s*0\b/)
})

test('Workspace and wide pages expand full-width and align columns flush', () => {
  const workspaceStyles = readStyles('../src/views/Workspace.vue')
  const mainContent = workspaceStyles.match(/\.main-content\s*\{[^}]*\}/)?.[0] || ''
  assert.equal(/min\(1320px/i.test(mainContent), false, 'Workspace .main-content must not cap width at 1320px')
  assert.match(mainContent, /width:\s*100%/)
  assert.match(mainContent, /max-width:\s*none/)
  assert.match(mainContent, /margin:\s*0\b/)

  const contentSection = workspaceStyles.match(/\n\.content-section\s*\{[^}]*\}/)?.[0] || ''
  assert.match(contentSection, /display:\s*grid/)
  assert.match(contentSection, /grid-template-columns:\s*minmax\(0,\s*1fr\)\s*minmax\(320px,\s*32%\)/)

  const billingStyles = readStyles('../src/views/AIComputingScheduling/components/ComputeBillingPanel.vue')
  assert.equal(/\.billing-panel\s*\{[^}]*max-width:\s*1280px/i.test(billingStyles), false)
  assert.match(billingStyles, /\.billing-panel\.compact\s*\{[^}]*max-width:\s*440px/i)

  const datasetStyles = readStyles('../src/views/AlgorithmTraining/DatasetAnnotation.vue')
  assert.match(datasetStyles, /\.annotation-page\{[^}]*max-width:none/)

  const smartStyles = readStyles('../src/views/AlgorithmTraining/SmartAnnotation.vue')
  assert.match(smartStyles, /\.smart-page\{[^}]*max-width:none/)

  const proDesign = readText('../src/assets/style/pro-design.scss')
  assert.match(proDesign, /\.pro-page\s*\{[^}]*padding:\s*16px 16px 24px/)
})

test('BIM 3D container chain enforces non-collapsing sizing and active resize recovery', () => {
  const designCss = readText('../src/views/VideoAggregation/video-square-design.css')
  assert.match(designCss, /\.video-square\s+\.map-area\s*>\s*:deep\(\.scene-workspace\)\s*\{[^}]*height:\s*100%/s)

  const workspaceStyles = readStyles('../src/views/VideoAggregation/components/VideoSquareSceneWorkspace.vue')
  for (const cls of ['scene-workspace', 'scene-studio', 'scene-stage', 'stage-canvas', 'unified-stage']) {
    const block = workspaceStyles.match(new RegExp(`\\.${cls}\\s*\\{[^}]*\\}`))?.[0] || ''
    assert.match(block, /width:\s*100%/, `.${cls} should set width: 100%`)
    assert.match(block, /height:\s*100%/, `.${cls} should set height: 100%`)
  }

  const bimHostStyles = readStyles('../src/views/VideoAggregation/components/VideoSquareBim.vue')
  assert.match(bimHostStyles, /\.bim-studio-host\s*\{[^}]*height:\s*100%/s)

  const bimStudioSource = readText('../src/views/VideoAggregation/components/BimStudio3D.vue')
  assert.match(bimStudioSource, /props\.active[\s\S]*engine\?\.resize\?\.\(\)/)
  assert.match(bimStudioSource, /\.bim-studio\s*\{[^}]*height:\s*100%/s)
  assert.match(bimStudioSource, /\.studio-viewport\s*\{[^}]*height:\s*100%/s)

  const engineSource = readText('../src/utils/bim3d/BimSceneEngine.js')
  assert.match(engineSource, /return\s*\{[\s\S]*resize[\s\S]*\}/)
  assert.match(engineSource, /function loadTemplate[\s\S]*resize\(\)/)

  const gallerySource = readText('../src/views/VideoAggregation/components/BimTemplateGalleryDialog.vue')
  assert.match(gallerySource, /if\s*\(!props\.modelValue\)\s*\{\s*dispose\(\{\s*clearCache:\s*false\s*\}\)/)

  const waterSource = readText('../src/utils/bim3d/waterSystem.js')
  assert.match(waterSource, /mirrorSampler\?\.value\?\.renderTarget/)
  assert.match(waterSource, /target\?\.dispose\?\.\(\)/)
})
