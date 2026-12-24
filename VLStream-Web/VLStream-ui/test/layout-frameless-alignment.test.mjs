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

test('app shell stays flush without outer border/margin while rounding layout content top corners', () => {
  const layoutStyles = readStyles('../src/layout/index.vue')
  const layoutMain = layoutStyles.match(/\.layout-main\s*\{[^}]*\}/)?.[0] || ''
  assert.match(layoutMain, /align-items:\s*stretch/)
  assert.match(layoutMain, /gap:\s*0\b/)

  // line-anchored: scoped overrides such as ".cms-home-layout .layout-content" sit earlier in the file
  const layoutContent = layoutStyles.match(/^\.layout-content\s*\{[^}]*\}/m)?.[0] || ''
  assert.match(layoutContent, /border-radius:\s*var\(--common-border-radius,\s*12px\)\s+var\(--common-border-radius,\s*12px\)\s+0\s+0\b/)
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
  assert.match(globalLayoutContent, /border-radius:\s*var\(--common-border-radius,\s*12px\)\s+var\(--common-border-radius,\s*12px\)\s+0\s+0\b/)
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

test('all full-bleed menu pages share consistent rounded top corners', () => {
  const topRadiusRe = /border-radius:\s*var\(--common-border-radius,\s*12px\)\s+var\(--common-border-radius,\s*12px\)\s+0\s+0\b/

  const workspaceBlock = readStyles('../src/views/Workspace.vue').match(/\.workspace\s*\{[^}]*\}/)?.[0] || ''
  assert.match(workspaceBlock, topRadiusRe, 'Workspace .workspace must round top corners')

  const videoSquareStyles = readStyles('../src/views/VideoAggregation/VideoSquareRefactored.vue')
  const videoSquareBlock = videoSquareStyles.match(/\.video-square\s*\{[^}]*\}/)?.[0] || ''
  assert.match(videoSquareBlock, topRadiusRe, 'VideoSquareRefactored .video-square must round top corners')

  const designCss = readText('../src/views/VideoAggregation/video-square-design.css')
  const designRootBlock = designCss.match(/^\.video-square\s*\{[^}]*\}/m)?.[0] || ''
  assert.match(designRootBlock, topRadiusRe, 'video-square-design.css .video-square must round top corners')
  assert.match(designCss, /\.video-square:fullscreen\s*\{\s*border-radius:\s*0;\s*\}/, 'VideoSquare fullscreen must restore square corners')

  const serviceMallScss = readText('../src/views/ServiceMall/service-mall.scss')
  const serviceMallBlock = serviceMallScss.match(/\.pro-page\.service-mall-page\s*\{[^}]*\}/)?.[0] || ''
  assert.match(serviceMallBlock, topRadiusRe, 'service-mall.scss .pro-page.service-mall-page must round top corners')
  assert.equal(/border-radius:\s*0\b/.test(serviceMallBlock), false, '.pro-page.service-mall-page must not reset border-radius to 0')

  const dataPageBlock = readStyles('../src/views/AlgorithmTraining/DataManagement.vue').match(/\.data-page\s*\{[^}]*\}/)?.[0] || ''
  assert.match(dataPageBlock, topRadiusRe, 'DataManagement .data-page must round top corners')

  const marketBlock = readStyles('../src/views/AIComputingScheduling/ComputeMarket.vue').match(/\.compute-market\s*\{[^}]*\}/)?.[0] || ''
  assert.match(marketBlock, topRadiusRe, 'ComputeMarket .compute-market must round top corners')
  assert.match(marketBlock, /overflow:\s*hidden\b/, 'ComputeMarket .compute-market must clip overflowing children')

  const wvpCompat = readText('../src/assets/wvp/compat.scss')
  const wvpBlock = wvpCompat.match(/\.wvp-protocol-page,\s*\.app-container\s*\{[^}]*\}/)?.[0] || ''
  assert.match(wvpBlock, topRadiusRe, 'wvp compat .wvp-protocol-page, .app-container must round top corners')
})
