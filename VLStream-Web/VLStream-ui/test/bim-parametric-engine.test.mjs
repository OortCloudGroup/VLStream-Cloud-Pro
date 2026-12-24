import test from 'node:test'
import assert from 'node:assert/strict'
import { BIM_ALGORITHM_FILTERS, BIM_INDUSTRIES, BIM_TEMPLATES, BIM_THEMES, getBimTemplateById, searchBimTemplates } from '../src/utils/bimTemplateCatalog.mjs'
import { proEnglish } from '../src/i18n/proEnglish.js'
import { placeDevicesOnBimTemplate } from '../src/utils/bimAutoPlacement.mjs'
import { PLAN_BOUNDS, worldToPlan, planToWorld, clampPlanPoint } from '../src/utils/bim3d/bimCoordinates.mjs'
import { SCENE_RECIPES, getSceneRecipeById, computeRecipeFingerprint } from '../src/utils/bim3d/sceneRecipes.mjs'

const additionalNames = {
  'smart-construction': ['高层主体施工工地', '深基坑支护作业区', '工地实名制出入口', '钢筋加工与物料场', '钢结构厂房吊装工地', '地铁明挖基坑工地'],
  'smart-water': ['河道水尺监测站', '水库大坝泄洪闸', '城市排涝泵闸站', '亲水堤岸防溺水段', '入河排污口监管段', '山谷蓄水库岸线'],
  'wastewater': ['粗细格栅与沉砂池', '生化曝气反应池', '二沉池与回流泵房', '污泥脱水车间', '加药间与水质监测', '一体化深度净化站'],
  'city-management': ['商业沿街市容治理', '市政路口井盖监管', '道路占道施工监管', '环卫垃圾转运站', '城市广场与便民街', '下穿立交积水监测'],
  'hazardous-production': ['甲类危化罐区', '精馏反应装置区', '危化槽车装卸栈台', '危化甲类防爆库', '危化防爆中控室', '化工检修动火作业区'],
  'open-kitchen': ['学校食堂大后厨', '酒店中餐明档后厨', '切配与粗加工间', '餐具洗消与留样间', '食材冷库与防鼠库房', '连锁中央厨房产线'],
  'gas-station': ['标准城市加油站', '油罐区与槽车卸油站', '高速综合加油站', '油气电综合能源站', '加油站便利店与值班室', '加油站洗车与消防岛']
}

const legacyNames = {
  'smart-park': ['总部科技园', '研发双子楼', '产业孵化器', '生物医药园', '物流产业园', '文创街区', '生态科创谷', '综合保税区', '新能源示范园', '软件园中庭'],
  'commercial-office': ['甲级超高层', '金融中心裙楼', '联合办公空间', '总部独栋', '挑高大堂', '会议中心', '智慧楼宇标准层', '屋顶机电层', '地下智能车库', '综合安防中心'],
  'industrial-mfg': ['智能装配车间', 'SMT无尘车间', '汽车焊装线', '钢铁冶炼厂房', '化工罐区', '食品冷链车间', '纺织厂房', '精密机加工区', '自动化立库', '工业环保处理站'],
  'healthcare': ['三甲门诊大楼', '住院部病区', '急诊抢救中心', '洁净手术室', '医学影像中心', '智慧药房', '体检中心', '实验室研发楼', '院区后勤能源中心', '康养社区'],
  'smart-campus': ['教学主楼', '图书馆', '实验实训楼', '学生宿舍楼', '体育馆', '校园食堂', '礼堂报告厅', '校门周界广场', '科创实训基地', '校园数据中心'],
  'transport-hub': ['地铁换乘站', '高铁候车厅', '机场航站楼', '客运总站', '高速服务区', '城市隧道群', '智慧港口码头', '公交场站', '大型换乘停车楼', '轨道交通车辆段'],
  'retail-commerce': ['购物中心中庭', '大型商超卖场', '连锁旗舰店', '农贸智慧市场', '生鲜配送中心', '高端酒店大堂', '度假村别墅群', '餐饮美食广场', '会展中心主馆', '影院娱乐综合体'],
  'data-energy': ['IDC数据中心机房', '变电站', '光伏电站', '风电升压站', '储能电站', '智慧水厂', '污水处理厂', '供热换热站', '燃气调压站', '综合能源微电网'],
  'residential-community': ['高层住宅小区', '独栋别墅区', '老旧小区改造', '人才公寓', '社区党群服务中心', '地下人防工程', '社区物业中控室', '智慧养老驿站', '社区商业街', '滨水居住区'],
  'gov-public': ['政务服务大厅', '智慧法院', '应急指挥中心', '博物馆展厅', '美术馆', '城市公园广场', '体育场馆', '消防救援站', '智慧粮库', '水利枢纽泵站'],
  'smart-agri': ['智能化养猪场', '河蟹生态养殖塘', '奶牛牧场', '蛋鸡舍', '智能温室大棚', '工厂化循环水养殖', '渔光互补', '茶园', '果园', '粮食烘干中心']
}

function validData(value, where) {
  assert.notEqual(value, undefined, where)
  if (typeof value === 'number') assert.ok(Number.isFinite(value), where)
  if (value && typeof value === 'object') {
    for (const [key, child] of Object.entries(value)) validData(child, where + '.' + key)
  }
}

function safeWorld(x, z, where) {
  assert.ok(x >= -190 && x <= 190 && z >= -114 && z <= 114, where)
}

test('catalog preserves 110 identities in order and appends seven industries of six', () => {
  const names = { ...legacyNames, ...additionalNames }
  assert.equal(BIM_INDUSTRIES.length, 18)
  assert.deepEqual(BIM_INDUSTRIES.map(industry => industry.id), Object.keys(names))
  assert.equal(BIM_TEMPLATES.length, 152)
  assert.deepEqual(BIM_TEMPLATES.map(template => template.name), Object.values(names).flat())
  for (const field of ['id', 'name', 'hero', 'heroLabel']) assert.equal(new Set(BIM_TEMPLATES.map(template => template[field])).size, 152, field)
  assert.deepEqual(Object.keys(BIM_THEMES), ['day', 'night', 'blueprint'])
  for (const theme of Object.values(BIM_THEMES)) {
    for (const key of ['skyTop', 'skyHorizon', 'fogColor', 'sunColor']) assert.match(theme[key], /^#[0-9a-f]{6}$/i)
    assert.equal(theme.envIntensity, { day: 0.95, night: 0.72, blueprint: 0.2 }[theme.id])
    for (const key of ['hemiIntensity', 'sunIntensity', 'exposure', 'bloomStrength', 'bloomThreshold']) assert.ok(Number.isFinite(theme[key]))
    assert.equal(typeof theme.wireframe, 'boolean')
  }
  for (const industry of BIM_INDUSTRIES) {
    const templates = searchBimTemplates({ industryId: industry.id })
    assert.deepEqual(templates.map(template => template.name), names[industry.id])
    assert.equal(industry.count, additionalNames[industry.id] ? 6 : 10)
    templates.forEach((template, index) => {
      assert.equal(template.id, industry.id + '-' + String(index + 1).padStart(2, '0'))
      assert.equal(template.variantIndex, index)
      assert.equal(getBimTemplateById(template.id), template)
    })
  }
  for (const keyword of ['总部科技', '智慧园区', 'PARK-01', 'campus', 'FOUNTAIN-PLAZA', '中轴喷泉']) {
    assert.ok(searchBimTemplates({ keyword }).some(template => template.id === 'smart-park-01'), keyword)
  }
})

test('algorithm shortcuts aggregate communities without creating new template identities', () => {
  assert.deepEqual(BIM_ALGORITHM_FILTERS.map(item => item.name), ['智慧工地', '智慧水利', '污水处理', '智慧城管', '智慧社区园区', '智慧校园', '危化安全生产', '明厨亮灶', '加油站安全监管'])
  assert.deepEqual(BIM_ALGORITHM_FILTERS.map(item => item.count), [6, 6, 6, 6, 20, 10, 6, 6, 6])
  for (const item of BIM_ALGORITHM_FILTERS) assert.equal(searchBimTemplates({ industryId: item.id }).length, item.count)
  const community = BIM_TEMPLATES.filter(template => ['smart-park', 'residential-community'].includes(template.industryId))
  for (const keyword of ['智慧社区园区', 'community-park']) assert.deepEqual(searchBimTemplates({ keyword }), community)
  assert.deepEqual(searchBimTemplates({ industryId: 'community-park' }), community)
  assert.ok(searchBimTemplates({ industryId: 'open-kitchen' }).every(template => template.mode === 'cutaway'))
  const labels = [...BIM_INDUSTRIES, ...BIM_ALGORITHM_FILTERS].map(item => item.name)
  for (const template of BIM_TEMPLATES) {
    labels.push(template.name, template.heroLabel)
    for (const floor of template.floors) labels.push(floor.label, ...floor.zones.map(zone => zone.label))
  }
  for (const label of new Set(labels)) assert.ok(proEnglish[label] && !/\p{Script=Han}/u.test(proEnglish[label]), label)
})

test('new scene footprints and road edges stay within the site', () => {
  for (const { id, entities, zones, roads } of SCENE_RECIPES.slice(110)) {
    for (const item of [...entities, ...zones]) {
      const { w, d } = item.params ?? item
      safeWorld(Math.abs(item.x) + w / 2, Math.abs(item.z) + d / 2, id)
    }
    for (const { x1, z1, x2, z2, w } of roads) {
      safeWorld(Math.max(Math.abs(x1), Math.abs(x2)) + w / 2, Math.max(Math.abs(z1), Math.abs(z2)) + w / 2, id)
    }
  }
})

test('152 renderable recipes have unique landmarks and spatial compositions', () => {
  assert.equal(SCENE_RECIPES.length, 152)
  assert.deepEqual(SCENE_RECIPES.map(recipe => recipe.id), BIM_TEMPLATES.map(template => template.id))
  assert.equal(new Set(SCENE_RECIPES.map(computeRecipeFingerprint)).size, 152)
  const shapes = SCENE_RECIPES.map(recipe => recipe.entities.map(({ type, x, z, rot, params }) => [type, x, z, rot, params.w, params.d, params.h]))
  assert.equal(new Set(shapes.map(shape => JSON.stringify(shape))).size, 152)
  assert.ok(SCENE_RECIPES.filter(recipe => recipe.mode === 'cutaway').length >= 15)
  for (const id of ['commercial-office-03', 'commercial-office-05', 'commercial-office-07', 'commercial-office-09', 'commercial-office-10', 'industrial-mfg-01', 'industrial-mfg-02', 'healthcare-04', 'healthcare-05', 'healthcare-06', 'smart-campus-10', 'transport-hub-01', 'retail-commerce-01', 'data-energy-01', 'residential-community-06', 'residential-community-07']) assert.equal(getSceneRecipeById(id).mode, 'cutaway', id)
  for (const recipe of SCENE_RECIPES) {
    const { id, hero, levels, zones } = recipe
    assert.equal(getSceneRecipeById(id), recipe)
    validData(recipe, id)
    assert.ok(['exterior', 'cutaway'].includes(recipe.mode))
    assert.match(hero, /^[a-z]+(?:-[a-z]+)*$/)
    assert.ok(recipe.heroLabel && levels.length >= 3 && recipe.entities.length >= 2)
    assert.deepEqual(levels.map(level => level.index), levels.map((_, index) => index))
    assert.equal(computeRecipeFingerprint(recipe), [hero, recipe.terrain.type, [...new Set(recipe.entities.map(item => item.type))].sort().join(',')].join('|'))
    assert.equal(new Set(recipe.entities.map(item => item.id)).size, recipe.entities.length)
    for (const item of recipe.entities) {
      safeWorld(item.x, item.z, id)
      assert.ok(item.params.w > 0 && item.params.d > 0 && item.params.h > 0, id)
    }
    for (const zone of zones) {
      safeWorld(zone.x, zone.z, id)
      assert.ok(zone.label.length > 0 && zone.label.length <= 64 && zone.categories.length && zone.keywords.length)
    }
    for (const road of recipe.roads) {
      safeWorld(road.x1, road.z1, id)
      safeWorld(road.x2, road.z2, id)
      assert.ok(road.w > 0 && typeof road.traffic === 'boolean')
    }
    for (const prop of recipe.props) assert.equal(prop.count, prop.items.length)
  }
})

test('smart agri exposes its livestock and aquaculture equipment on usable levels', () => {
  const templates = searchBimTemplates({ industryId: 'smart-agri' })
  assert.equal(templates.length, 10)
  for (const { recipe, archetype } of templates) {
    assert.equal(archetype, 'agri')
    assert.ok(recipe.roads.length && recipe.props.length, recipe.id)
    for (const item of recipe.entities) assert.ok(item.levels.length, item.id)
  }
  for (const [id, required] of [
    ['smart-agri-01', ['pig_barn', 'feed_silo', 'disinfection_gate', 'manure_lagoon']],
    ['smart-agri-02', ['crab_pond_grid', 'paddle_aerator', 'escape_fence', 'water_buoy']]
  ]) {
    const types = new Set(getSceneRecipeById(id).entities.map(item => item.type))
    for (const type of required) assert.ok(types.has(type), `${id}: ${type}`)
  }
  const pond = getSceneRecipeById('smart-agri-02')
  assert.ok(pond.entities.filter(item => item.type === 'paddle_aerator').length >= 2)
  assert.ok(pond.terrain.water.some(body => body.kind === 'lake'))
  assert.ok(pond.props.some(group => group.type === 'boats' && group.count > 0))
  assert.equal(getSceneRecipeById('smart-agri-06').mode, 'cutaway')
})

test('floor slots belong to their recipe zones and use unclipped plan coordinates', () => {
  for (const template of BIM_TEMPLATES) {
    const { recipe, floors, slots, id } = template
    assert.equal(recipe, getSceneRecipeById(id))
    assert.ok(slots.length >= 10, id)
    validData(slots, id)
    assert.equal(new Set(slots.map(slot => slot.slotId)).size, slots.length)
    for (const floor of floors) {
      assert.deepEqual(recipe.levels[floor.index], { index: floor.index, label: floor.label, elevation: floor.elevation })
      assert.ok(floor.zones.length && slots.some(slot => slot.floorIndex === floor.index), id)
    }
    for (const slot of slots) {
      const zone = floors[slot.floorIndex].zones.find(area => area.id === slot.zoneId)
      assert.equal(slot.zoneLabel, zone.label)
      assert.ok(Math.abs(slot.wx - zone.x) <= zone.w / 2 && Math.abs(slot.wz - zone.z) <= zone.d / 2, id)
      assert.deepEqual(worldToPlan(slot.wx, slot.wz), { x: slot.x, y: slot.y })
      const recovered = planToWorld(slot.x, slot.y)
      assert.ok(Math.abs(recovered.wx - slot.wx) < 0.01 && Math.abs(recovered.wz - slot.wz) < 0.01, id)
    }
  }
})

test('coordinate transform preserves subpixel precision and distinguishes safe pins from full-plane edges', () => {
  assert.deepEqual(PLAN_BOUNDS, { minX: 24, maxX: 976, minY: 24, maxY: 596 })
  assert.deepEqual(worldToPlan(0, 0), { x: 500, y: 310 })
  assert.deepEqual(worldToPlan(999, -999), { x: 976, y: 24 })
  assert.deepEqual(clampPlanPoint(-50, 900), { x: 24, y: 596 })
  assert.deepEqual(planToWorld(-50, 900), { wx: -200, wz: 124 })
  assert.deepEqual(planToWorld(2000, -20), { wx: 200, wz: -124 })
  for (const [wx, wz] of [[-190.4, -114.4], [190.4, 114.4], [-174.317, 8.495], [21.353, -12.661]]) {
    const { x, y } = worldToPlan(wx, wz)
    const point = planToWorld(x, y)
    assert.ok(Math.abs(point.wx - wx) < 0.01 && Math.abs(point.wz - wz) < 0.01)
  }
})

test('auto-placement guarantees 100% coverage, respects overrides, links sub-devices, and clusters dense pins', () => {
  const tpl = getBimTemplateById('smart-park-01')
  const devices = [
    { deviceId: 'cam-gate', deviceName: '北门闸机高清摄像机', category: 'VIDEO', isVideoDevice: true, onlineStatus: 'ONLINE' },
    { deviceId: 'lift-1', deviceName: 'A座电梯控制器', category: 'ELEVATOR', onlineStatus: 'ONLINE' },
    { deviceId: 'th-1', deviceName: '机房温湿度传感器', category: 'SENSOR', parentDeviceId: 'cam-gate', onlineStatus: 'ONLINE' },
    { deviceId: 'sw-unknown', deviceName: '未匹配命名终端', category: 'OTHER', onlineStatus: 'OFFLINE' }
  ]

  const result = placeDevicesOnBimTemplate({
    template: tpl,
    devices,
    overrides: {
      'cam-gate': { x: 420, y: 260, floorIndex: 1, zoneLabel: '人工微调点' }
    },
    clusterDistance: 20
  })

  assert.equal(result.placedCount, devices.length)
  assert.equal(result.pins.find(p => p.deviceId === 'cam-gate').placementMode, 'OVERRIDE')
  const manual = result.pins.find(pin => pin.deviceId === 'cam-gate')
  assert.deepEqual([manual.x, manual.y, manual.floorIndex], [420, 260, 1])
  assert.equal(result.pins.find(pin => pin.deviceId === 'lift-1').placementMode, 'SEMANTIC')
  assert.equal(result.pins.find(pin => pin.deviceId === 'sw-unknown').placementMode, 'AUTO_COVERAGE')
  assert.equal(result.subLinks.length, 1)
  assert.equal(result.subLinks[0].id, 'cam-gate->th-1')

  // Co-located overrides must remain a single expandable cluster.
  const dense = Array.from({ length: 12 }, (_, idx) => ({
    deviceId: `dev-${idx}`,
    deviceName: `点位-${idx}`,
    category: idx % 2 === 0 ? 'SENSOR' : 'SWITCH',
    onlineStatus: 'ONLINE'
  }))
  const denseOverrides = Object.fromEntries(dense.map(d => [d.deviceId, { x: 300, y: 300, floorIndex: 0 }]))
  const clustered = placeDevicesOnBimTemplate({
    template: tpl,
    devices: dense,
    overrides: denseOverrides,
    clusterDistance: 24
  })
  assert.equal(clustered.placedCount, 12)
  assert.equal(clustered.clusters.length, 1)
  assert.equal(clustered.clusters[0].count, 12)
  const expanded = placeDevicesOnBimTemplate({ template: tpl, devices: dense, overrides: denseOverrides, expandedClusterId: clustered.clusters[0].clusterId })
  assert.equal(expanded.clusters[0].expanded, true)
})

test('same slot retains its plan location in overview and floor view; world-only slots also work', () => {
  const base = { slotId: 'floor-1', floorIndex: 1, zoneLabel: '设备间', wx: -73.425, wz: 8.716 }
  const check = (slot, expected) => {
    for (const activeFloorIndex of [null, 1]) {
      const { pins: [pin] } = placeDevicesOnBimTemplate({ template: { slots: [slot] }, devices: [{ deviceId: 'test' }], activeFloorIndex })
      assert.deepEqual([pin.x, pin.y], [expected.x, expected.y])
    }
  }
  check(base, worldToPlan(base.wx, base.wz))
  check({ ...base, x: 461.437, y: 269.123 }, { x: 461.437, y: 269.123 })
})
