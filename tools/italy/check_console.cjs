// Headless regression suite for the disposable lab. Never sends credentials to a remote origin.
const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const { chromium } = require('playwright')

const root = 'http://127.0.0.1:23085/bus/vls-ui/'
const output = path.resolve(__dirname, '../../codex/italy-acceptance')
const admin = process.env.TEST_PASSWORD
assert(admin, 'Set TEST_PASSWORD for the local admin only')
const desktop = { width: 1600, height: 900 }
const compact = { width: 1366, height: 768 }
const nameIs = name => ({ name, exact: true })
const route = id => root + 'iot-devices/' + id
const shots = []
let phase = 'start'
async function step(name, action) {
  phase = name
  await action()
  console.log('ok', name)
}

async function check(browser) {
  const context = await browser.newContext({ viewport: desktop, locale: 'zh-CN', reducedMotion: 'reduce' })
  const media = []
  const errors = []
  const page = await context.newPage()
  page.setDefaultTimeout(25000)
  await context.route('**/*', r => {
    const u = new URL(r.request().url())
    if (u.origin !== new URL(root).origin) return r.abort()
    if (!/\.(vue|js|mjs|svg|css|woff2?)$/i.test(u.pathname)
      && /\/(preview|square-preview|play|playback|thumbnail|snapshot|streams|stream-info|reference|capture|rtc|webrtc)(\/|$)|\.(flv|m3u8)$/i.test(u.pathname)
      && !/71003|cam-demo-03/.test(u.pathname)) media.push(u.pathname)
    return r.continue()
  })
  page.on('pageerror', error => {
    if (!error.message.includes('ResizeObserver loop')) errors.push(error.name)
  })
  const button = name => page.getByRole('button', nameIs(name))
  const tab = name => page.getByRole('tab', nameIs(name))
  const obs = page.getByRole('region', nameIs('设备观测'))
  const login = async user => {
    await page.goto(root + 'login')
    await page.getByPlaceholder('请输入用户名').fill(user)
    await page.getByPlaceholder('请输入密码').fill(admin)
    await button('登录').click()
    await page.waitForURL(url => !url.pathname.endsWith('/login'))
  }
  const photo = async (file, target) => {
    if (target) await target.evaluate(el => el.scrollIntoView({ block: 'center' }))
    await page.mouse.move(2, 2)
    await page.evaluate(() => document.fonts.ready)
    assert(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 1))
    await page.screenshot({ path: path.join(output, file + '.png'), animations: 'disabled' })
    shots.push(file)
  }
  const open = async id => {
    await page.goto(route(id))
    await obs.getByRole('button', nameIs('历史记录')).waitFor()
  }
  const closeDialog = async () => {
    await page.keyboard.press('Escape')
    await page.locator('.obs-history').waitFor({ state: 'hidden' })
  }
  await step('login', async () => login('admin'))
  await step('restricted / regular actions', async () => {
    await page.goto(root + 'vlstream/device')
    const one = page.getByRole('row', { name: /步行街 · 1/ })
    await one.getByText('纯统计模式').waitFor()
    assert.equal(await one.getByRole('button').count(), 1)
    await page.getByRole('row', { name: /常规相机 · 3/ }).getByRole('button', nameIs('播放')).waitFor()
    await photo('01-devices')
  })
  await step('only the regular camera is listed in the video square', async () => {
    await page.goto(root + 'video-square')
    await page.getByText('常规相机 · 3', { exact: true }).first().waitFor()
    assert.equal(await page.getByText(/步行街 · [12]/).count(), 0)
    await photo('18-square')
  })
  await step('interval totals, parent and child', async () => {
    await open('cam-demo-01')
    await obs.getByText('区间上报').waitFor()
    assert.equal(await obs.locator('.enter b').innerText(), '2')
    assert.equal(await obs.locator('.leave b').innerText(), '1')
    await photo('02-flow', obs)
    await page.getByRole('tab', { name: /子设备/ }).click()
    await obs.getByText('MIC 7').waitFor()
    await page.getByRole('tab', { name: /^主设备/ }).click()
    await obs.getByText('区间上报').waitFor()
    assert.equal(await obs.getByText('MIC 7').count(), 0)
  })
  await step('runtime snapshot deltas', async () => {
    await open('cam-demo-02')
    await obs.getByText('快照差值').waitFor()
    assert.equal(await obs.locator('.enter b').innerText(), '2')
    assert.equal(await obs.locator('.leave b').innerText(), '1')
    await button('历史记录').click()
    await page.locator('.obs-history tbody').getByText('快照差值').first().waitFor()
    await photo('03-snapshot')
    await closeDialog()
  })
  await page.setViewportSize(compact)
  await step('rule coordinates, no video', async () => {
    await page.goto(root + 'vlstream/device')
    await page.getByRole('row', { name: /步行街 · 1/ }).getByRole('button', nameIs('详情')).click()
    await button('高级功能').click()
    await page.getByRole('button', { name: /Smart 智能事件/ }).click()
    await page.getByRole('article').filter({ hasText: '人员进出统计' }).getByRole('button', nameIs('配置')).click()
    await page.getByRole('spinbutton', nameIs('x1')).waitFor()
    await page.locator('.srg-rule-id').filter({ hasText: 'gate-01' }).waitFor()
    assert.equal(await page.locator('video').count(), 0)
    await photo('04-smart')
  })
  await step('seven channels, direction, valid zero', async () => {
    await open('mic-demo-01')
    await obs.getByRole('img', nameIs('90°')).waitFor()
    const rows = obs.locator('tbody tr')
    assert.equal(await rows.count(), 7)
    assert.match(await rows.nth(1).innerText(), /未校准/)
    assert.match(await rows.nth(4).innerText(), /故障/)
    assert.equal(await rows.nth(6).locator('td').nth(1).innerText(), '0')
    await photo('05-array', obs)
    await tab('实时属性').click()
    await obs.getByRole('img', nameIs('90°')).waitFor()
    // The raw shadow comparison tab remains mounted but hidden.
    assert.equal(await page.getByText('mic1_dbfs', { exact: true }).filter({ visible: true }).count(), 0)
    assert.equal(await rows.count(), 7)
    await photo('17-real', obs)
  })
  await step('independent trends and unit switch', async () => {
    await button('历史记录').click()
    await page.getByRole('img', nameIs('通道 1 dBFS')).waitFor()
    await page.locator('.obs-trend').getByText('dB(A)', { exact: true }).click()
    await page.getByRole('img', nameIs('通道 1 dB(A)')).waitFor()
    await photo('06-levels')
  })
  await step('DOA history', async () => {
    await tab('声源方向').click()
    await page.locator('.obs-history tbody').getByText('90°').first().waitFor()
    await photo('07-direction')
  })
  await step('classification and alarm history', async () => {
    await tab('声音分类').click()
    await page.locator('.obs-history tbody').getByText('Music', { exact: true }).first().waitFor()
    const row = page.locator('.obs-history tbody tr').first()
    assert.match(await row.innerText(), /90°/)
    assert.match(await row.innerText(), /86\.0%/)
    await photo('08-sound')
    await closeDialog()
    await button('阵列配置').click()
    await page.locator('.obs-settings .el-switch').first().waitFor()
    assert.equal(await page.getByRole('switch', nameIs('告警 music')).count(), 1)
    await photo('09-settings')
    await button('取消').click()
  })
  await step('empty level history', async () => {
    await open('mic-demo-02')
    await button('历史记录').click()
    await page.getByText('该时段无有效采样').waitFor()
    await photo('10-empty')
    await closeDialog()
  })
  await step('channel validation, settings save and readback', async () => {
    await button('阵列配置').click()
    const input = page.locator('.obs-param input').first()
    const original = await input.inputValue()
    await input.fill('1,1,3,4,5,6')
    await button('保存配置').click()
    await page.getByText('请填写六个不同的通道号', { exact: true }).waitFor()
    const edit = async value => {
      await input.fill(value)
      const done = page.waitForResponse(r => r.url().includes('/observations/mic-demo-02/settings') && r.request().method() === 'PUT')
      await button('保存配置').click()
      assert.equal((await (await done).json()).code, 200)
      await page.locator('.obs-settings').waitFor({ state: 'detached' })
      await open('mic-demo-02')
      await button('阵列配置').click()
      assert.equal(await input.inputValue(), value)
    }
    await edit(original === '7,2,3,4,5,6' ? '1,2,3,4,5,6' : '7,2,3,4,5,6')
    await edit(original)
    await button('取消').click()
  })
  await step('offline camera takes the array offline and recovers', async () => {
    const marker = path.resolve(output, '../italy-pro/wvp-state.json')
    fs.writeFileSync(marker, JSON.stringify({ 'cam-demo-01': { online: false } }), { flag: 'wx' })
    try {
      await open('mic-demo-01')
      await obs.getByRole('img', nameIs('离线')).waitFor()
      await page.locator('.udd-online-pill').filter({ hasText: '离线' }).waitFor()
      assert.equal(await obs.locator('tbody tr').getByText('离线').count(), 7)
      await photo('15-offline', obs)
    } finally { fs.unlinkSync(marker) }
    await obs.getByRole('img', nameIs('90°')).waitFor()
  })
  await step('Italian readings and orientation', async () => {
    await page.evaluate(() => localStorage.setItem('language', 'it-IT'))
    await page.goto(route('mic-demo-01'))
    const readings = page.getByRole('region', nameIs('Misure del dispositivo'))
    await readings.getByText('Non calibrato').waitFor()
    await readings.getByText('Fronte', { exact: true }).waitFor()
    await readings.getByText('Retro', { exact: true }).waitFor()
    await readings.getByRole('img', nameIs('90°')).waitFor()
    const clipped = await readings.locator('.obs-direction svg').evaluate(svg => {
      const bounds = svg.getBoundingClientRect()
      return [...svg.querySelectorAll('text')].filter(el => {
        const box = el.getBoundingClientRect()
        return box.left < bounds.left || box.right > bounds.right || box.top < bounds.top || box.bottom > bounds.bottom
      }).map(el => el.textContent)
    })
    assert.deepEqual(clipped, [])
    await photo('16-italian', readings)
  })
  await step('English readings and direction timeout', async () => {
    await page.evaluate(() => localStorage.setItem('language', 'en-US'))
    await page.goto(route('mic-demo-01'))
    const readings = page.getByRole('region', nameIs('Device readings'))
    await readings.getByText('Uncalibrated').waitFor()
    await readings.getByText('Music', { exact: true }).waitFor()
    await readings.getByRole('img', nameIs('90°')).waitFor()
    await photo('13-english', readings)
    let release
    const pause = new Promise(resolve => { release = resolve })
    await page.route('**/observations/mic-demo-01/latest*', async r => { await pause; await r.continue() }, { times: 1 })
    try {
      await readings.getByRole('img', nameIs('90°')).waitFor({ state: 'hidden', timeout: 7000 })
      assert.equal(await readings.locator('.obs-direction svg path[stroke="#206cdb"]').count(), 0)
      assert.equal(await readings.locator('tbody tr').nth(6).locator('td').nth(1).innerText(), '—')
      await photo('14-timeout', readings)
    } finally { release() }
    await readings.getByRole('img', nameIs('90°')).waitFor()
    await page.evaluate(() => localStorage.setItem('language', 'zh-CN'))
  })
  await step('loading and simulated identity change', async () => {
    let release
    const waiting = new Promise(resolve => { release = resolve })
    await page.route('**/observations/mic-demo-01/latest*', async r => { await waiting; await r.continue() }, { times: 1 })
    await page.goto(route('mic-demo-01'))
    try {
      await obs.locator('.el-loading-mask').waitFor()
      assert.equal(await obs.locator('tbody tr').count(), 0)
      await photo('11-loading', obs)
    } finally { release() }
    await obs.getByText('MIC 7').waitFor()
    await button('历史记录').click()
    await page.getByRole('img', nameIs('通道 1 dBFS')).waitFor()
    await page.evaluate(() => {
      sessionStorage.setItem('tenantId', 'lab-other')
      window.dispatchEvent(new Event('vls-identity-changed'))
    })
    await page.locator('.obs-history').waitFor({ state: 'hidden' })
    assert.equal(await obs.locator('tbody tr').count(), 0)
    await obs.waitFor({ state: 'detached' })
    assert.equal(await page.getByText('声学阵列 · 1', { exact: true }).count(), 0)
  })
  assert.deepEqual(media, [], 'Unexpected media calls ' + media.join(', '))
  assert.deepEqual(errors, [], 'Unexpected page exceptions')
  if (process.env.VLS_CHECK_READER === '1') {
    await step('unprivileged user', async () => {
      await page.evaluate(() => { sessionStorage.clear(); localStorage.clear() })
      await context.clearCookies()
      await login('labreader')
      await page.goto(route('mic-demo-01'))
      await page.waitForURL('**/workspace')
      await page.getByText('没有访问该页面的权限').first().waitFor()
      assert.equal(await page.getByText('MIC 7').count(), 0)
      await photo('12-denied')
    })
  }
  await context.close()
  console.log('Screenshots', shots.length, 'Media requests for restricted cameras', media.length)
}
async function main() {
  fs.mkdirSync(output, { recursive: true })
  const browser = await chromium.launch({ headless: true })
  try { await check(browser) } finally { await browser.close() }
}
main().catch(e => {
  console.error('Failed', phase, e.name, e.message.replaceAll(admin, '[hidden]').slice(0, 450))
  process.exitCode = 1
})
