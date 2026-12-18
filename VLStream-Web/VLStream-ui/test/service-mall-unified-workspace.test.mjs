import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { parse } from 'vue/compiler-sfc'

const readText = relPath => readFileSync(new URL(relPath, import.meta.url), 'utf8')

const SERVICE_MALL_PAGES = [
  '../src/views/ServiceMall/CloudStorage.vue',
  '../src/views/ServiceMall/TrafficPlan.vue',
  '../src/views/ServiceMall/SmartServices.vue'
]

test('Service Mall pages parse cleanly and wire unified workspace styling', () => {
  for (const relPath of SERVICE_MALL_PAGES) {
    const source = readText(relPath)
    const { descriptor, errors } = parse(source)
    assert.deepEqual(errors, [], `SFC parse errors in ${relPath}`)

    const scriptContent = descriptor.scriptSetup?.content || descriptor.script?.content || ''
    assert.match(scriptContent, /import\s+['"]\.\/service-mall\.scss['"]/, `${relPath} must import ./service-mall.scss`)

    const templateContent = descriptor.template?.content || ''
    assert.match(templateContent, /^[\s\r\n]*<div[^>]*class="[^"]*\bpro-page\b[^"]*\bservice-mall-page\b[^"]*"/, `${relPath} root must include pro-page and service-mall-page classes`)
  }
})

test('Workspace home uses the same unified white, frameless sheet', () => {
  const { descriptor, errors } = parse(readText('../src/views/Workspace.vue'))
  assert.deepEqual(errors, [])
  const styles = descriptor.styles.map(style => style.content).join('\n')

  const root = styles.match(/\n\.workspace\s*\{[^}]*\}/)?.[0] || ''
  assert.match(root, /background-color:\s*#ffffff/)

  for (const cls of ['functions-panel', 'devices-panel', 'approval-panel']) {
    const block = styles.match(new RegExp(`\\n\\.${cls}\\s*\\{[^}]*\\}`))?.[0] || ''
    assert.match(block, /background:\s*transparent/, `.${cls} must drop its white card floor`)
    assert.equal(/box-shadow:\s*0 2px 8px/.test(block), false, `.${cls} must drop its card shadow`)
  }

  const banner = styles.match(/\n\.ws-banner\s*\{[^}]*\}/)?.[0] || ''
  assert.match(banner, /background:\s*#eef3fd/, 'home banner is the single tinted brand moment')
  assert.match(descriptor.template.content, /class="ws-banner"/)
  assert.match(descriptor.template.content, /v-for="stat in approvalStats"/)

  const deviceItem = styles.match(/\n\.device-item\s*\{[^}]*\}/)?.[0] || ''
  assert.match(deviceItem, /border-bottom:\s*none/)

  assert.match(styles, /\.approval-table th\.is-right\.el-table-fixed-column--right\.el-table__cell\)[\s\S]*?background:\s*#ffffff\s*!important/)
  assert.match(styles, /\.approval-table td\.el-table__cell\)\s*\{[^}]*border-bottom:\s*none\s*!important/)
  assert.match(styles, /@media\s*\(max-width:\s*1480px\)/)
})

test('mall pages open with a hero, metrics and plan cards; the recommended plan is the navy one', async () => {
  for (const relPath of SERVICE_MALL_PAGES) {
    const template = parse(readText(relPath)).descriptor.template?.content || ''
    assert.match(template, /class="mall-hero"/, `${relPath} needs the hero header`)
    assert.match(template, /class="mall-metrics"/, `${relPath} needs the metric strip`)
    assert.equal(/pro-kpi-card/.test(template), false, `${relPath} must not use the old KPI boxes`)
  }
  for (const relPath of SERVICE_MALL_PAGES.slice(0, 2)) {
    const template = parse(readText(relPath)).descriptor.template?.content || ''
    assert.match(template, /class="mall-plans"/, `${relPath} needs plan cards`)
    assert.match(template, /'is-featured': idx === featuredIndex/)
  }

  const scss = readText('../src/views/ServiceMall/service-mall.scss')
  assert.match(scss, /\.mall-plan\.is-featured\s*\{[^}]*background:\s*var\(--mall-ink\)/)
  assert.match(scss, /--mall-ink:\s*#0e2a5a/)

  const plans = await import('../src/views/ServiceMall/mallPlans.js')
  assert.equal(plans.planTitle('7天循环云存储（1080P全天录像）'), '7天循环云存储')
  assert.equal(plans.priceYuan(1900), '19')
  assert.equal(plans.priceYuan(1950), '19.50')
  assert.deepEqual(plans.parseSpec({ specJson: '{"quotaMb":10240}' }), { quotaMb: 10240 })
  assert.deepEqual(plans.parseSpec({ specJson: 'oops' }), {})
  assert.equal(plans.featuredPlanIndex([1, 2, 3]), 1)
  assert.equal(plans.featuredPlanIndex([1, 2]), -1)
  assert.deepEqual(plans.activePlans([{ status: 'ACTIVE' }, { status: 'COMING_SOON' }, {}]).length, 2)
})

test('service-mall.scss unifies workspace into one white surface and removes card/table floors and lines', () => {
  const scss = readText('../src/views/ServiceMall/service-mall.scss')

  const pageBlock = scss.match(/\.pro-page\.service-mall-page\s*\{[^}]*\}/)?.[0] || ''
  assert.match(pageBlock, /background:\s*#ffffff/)
  assert.match(pageBlock, /border:\s*none/)

  for (const selector of ['\\.pro-surface', '\\.pro-kpi-card']) {
    const block = scss.match(new RegExp(`\\.service-mall-page\\s+${selector}\\s*\\{[^}]*\\}`))?.[0] || ''
    assert.match(block, /background:\s*transparent/, `${selector} must remove floor color`)
    assert.match(block, /border:\s*none/, `${selector} must remove border`)
    assert.match(block, /box-shadow:\s*none/, `${selector} must remove shadow`)
  }

  const layoutRoot = scss.match(/\.service-mall-page\s+\.classification-layout\.tenant_Page\s*\{[^}]*\}/)?.[0] || ''
  assert.match(layoutRoot, /background:\s*transparent\s*!important/)

  const layoutBox = scss.match(/\.service-mall-page\s+\.classification-layout\.tenant_Page\s+\.tableTenBox\s*\{[^}]*\}/)?.[0] || ''
  assert.match(layoutBox, /background:\s*transparent\s*!important/)
  assert.match(layoutBox, /padding:\s*0\s*!important/)

  const aside = scss.match(/\.service-mall-page\s+\.classification-layout\.tenant_Page\s+\.police_aside_use\s*\{[^}]*\}/)?.[0] || ''
  assert.match(aside, /border-inline-end:\s*none\s*!important/)

  assert.match(
    scss,
    /\.service-mall-page\s+\.pro-table\.el-table\s+\.el-table__header\s+\.el-table__cell[\s\S]*?th\.is-right\.el-table-fixed-column--right\.el-table__cell[\s\S]*?\{[^}]*background:\s*#ffffff\s*!important/
  )
  assert.match(
    scss,
    /\.service-mall-page\s+\.pro-table\.el-table\s+\.el-table__header\s+\.el-table__cell\s+\.cell[\s\S]*?\{[^}]*background:\s*transparent\s*!important/
  )
  assert.match(
    scss,
    /\.service-mall-page\s+\.pro-table\.el-table\s+td\.el-table__cell[\s\S]*?\{[^}]*border-bottom:\s*none\s*!important/
  )

  const compactMedia = scss.match(/@media\s*\(max-width:\s*1480px\)\s*\{[\s\S]*?\n\}/)?.[0] || ''
  assert.match(compactMedia, /\.police_aside_use\s*\{[^}]*width:\s*196px/)
  assert.match(scss, /\.pro-smart-grid\s*\{[^}]*grid-template-columns:\s*repeat\(auto-fill,\s*minmax\(260px,\s*1fr\)\)/)
})
