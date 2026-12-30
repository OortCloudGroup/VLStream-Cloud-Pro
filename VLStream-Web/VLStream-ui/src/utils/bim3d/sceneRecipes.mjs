function entity(type, label, x, z, w, d, h, options = {}) {
  const { rot = 0, baseY = 0, ...details } = options
  return { type, label, x, z, rot, params: { w, d, h, baseY, ...details } }
}

function road(w, traffic, ...points) {
  return points.slice(1).map(([x2, z2], index) => {
    const [x1, z1] = points[index]
    return { x1, z1, x2, z2, w, traffic }
  })
}

function water(kind, x, z, w, d) {
  return { kind, x, z, w, d, radius: Math.min(w, d) / 2 }
}

function gradedRoad(width, ...stations) {
  return road(width,false,...stations).map((segment,index)=>({
    ...segment,mountain:true,grade:stations[index][2],endGrade:stations[index+1][2],
  }))
}

export function props(type, x, z, columns, rows, spacingX, spacingZ) {
  const items = Array.from({ length: columns * rows }, (_, index) => ({
    x: x + (index % columns) * spacingX, z: z + Math.floor(index / columns) * spacingZ, rot: 0
  }))
  const w = (columns - 1) * spacingX, d = (rows - 1) * spacingZ
  return { type, count: items.length, area: { x: x + w / 2, z: z + d / 2, w: w + 4, d: d + 4 }, items }
}

const siteColors = {
  flat: '#8fb470', hills: '#92aa68', valley: '#739477', coast: '#dcc99c', river: '#96ac83', mountain: '#829184'
}

const inspectionIndustries = new Set(['smart-construction', 'smart-water', 'wastewater', 'city-management', 'hazardous-production', 'open-kitchen', 'gas-station'])

export function deriveSceneGeometry(industryId, levels, structures) {
  const entities = structures.map(structure => ({
    ...structure,
    levels: levels.filter(({ elevation }) => elevation >= structure.params.baseY && elevation < structure.params.baseY + structure.params.h).map(level => level.index)
  }))
  const zones = levels.flatMap(level => {
    const structuresHere = entities.filter(item => item.levels.includes(level.index))
    return structuresHere.map(item => {
      const utility = /机房|配电|能源|生产|管|冷|泵|炉|柜|机组|产线|风机|塔筒|沉淀|曝气|轨|仓|车间|池/.test(item.label) ||
        (industryId === 'smart-agri' && /猪舍|料塔|氧化塘|蟹塘|增氧|养殖|水质|牛舍|挤奶|青贮|鸡舍|温室|烘干|水肥|茶垄|果树|气象|光伏/.test(item.label))
      const access = /门|岗|站台|广场|码头|月台|车库|通道|入口|停车|候车/.test(item.label)
      const inspection = inspectionIndustries.has(industryId)
      const equipment = inspection && (utility || /塔吊|基坑|水尺|泄洪|格栅|监测|药剂|储罐|球罐|精馏|火炬|联锁|洗消|加油|卸油|充电|压缩|信号灯/.test(item.label))
      const categories = inspection ? (equipment ? ['VIDEO', 'SENSOR', 'SWITCH', 'GATEWAY'] : ['VIDEO', 'SENSOR', 'GATEWAY'])
        : utility ? ['SENSOR', 'SWITCH', 'GATEWAY'] : access ? ['VIDEO', 'GATEWAY'] : ['ELEVATOR', 'VIDEO', 'SENSOR']
      const keywords = inspection ? (equipment ? ['监控', '传感', '开关', '网关', 'sensor', 'relay'] : ['监控', '巡查', 'cam'])
        : utility ? ['机房', '温湿度', '配电', 'sensor', 'relay'] : access ? ['门', '入口', '监控', 'cam'] : ['大堂', '电梯', 'lift', '梯控']
      const { w, d } = item.params
      const span = Math.min(w, d) / (Math.abs(Math.cos(item.rot)) + Math.abs(Math.sin(item.rot)))
      let zoneWidth = item.rot ? span : w, zoneDepth = item.rot ? span : d
      let centerX = item.x, centerZ = item.z
      if (item.type === 'u_courtyard_building') {
        centerZ -= d * 0.36
        zoneDepth = d * 0.18
      } else if (item.type === 'twin_towers_bridge') {
        centerX -= w * 0.3
        zoneWidth = w * 0.24
      }
      return {
        id: item.id + '-f' + level.index, label: item.label, x: centerX, z: centerZ,
        w: 0.8 * zoneWidth, d: 0.8 * zoneDepth, levelIndex: level.index, categories, keywords: [item.label, ...keywords]
      }
    })
  })
  return { entities, zones }
}

function buildScene(industryId, code, name, hero, heroLabel, accent, config) {
  const { terrain = 'flat', waters = [], mode = 'exterior', dynamics = [], roads, props: dressing, entities: structures, strata } = config
  const id = industryId + '-' + code
  const levels = strata.map(([label, elevation], index) => ({ index, label, elevation }))
  const { entities, zones } = deriveSceneGeometry(industryId, levels, structures.map((structure, index) => ({
    ...structure, id: id + '-e' + (index + 1), pickable: true
  })))
  const main = entities[0]
  const boundsHeight = Math.max(...entities.map(item => item.params.h + item.params.baseY))
  const target = [main.x * 0.3, boundsHeight * 0.28, main.z * 0.3]
  const distance = 250 + boundsHeight * 0.6
  const inspection = inspectionIndustries.has(industryId)
  const focus = [main.x * 0.16, boundsHeight * 0.29, main.z * 0.16]
  const radius = mode === 'cutaway' ? 182 : 220 + boundsHeight * 0.42
  const [azimuth, elevation] = config.angle ?? (mode === 'cutaway' ? [24, 46] :
    boundsHeight > 65 ? [34, 24] : inspection ? [23, 34] : [29, 29])
  const yaw = azimuth * Math.PI / 180, pitch = elevation * Math.PI / 180
  const overview = {
    fit: true, target: focus,
    pos: [focus[0] + radius * Math.sin(yaw), focus[1] + radius * Math.tan(pitch), focus[2] + radius * Math.cos(yaw)]
  }
  return {
    id, industryId, name, hero, heroLabel, accent, mode,
    ...(inspection ? { presentation: 'inspection' } : {}),
    palette: { ground: mode === 'cutaway' ? '#c5cbd0' : siteColors[terrain], accent, glow: accent, buildingTint: config.tint ?? accent },
    terrain: { type: terrain, elevationSeed: [...id].reduce((seed, char) => (seed * 31 + char.charCodeAt(0)) >>> 0, 7), water: waters, ...(config.hydrology ? {hydrology:config.hydrology} : {}) },
    ...(config.scenery ? {scenery:config.scenery} : {}),
    // Keep the original indices for saved scene patches. Additional roads or
    // props placed by an editor remain visible in a cutaway.
    roads: mode === 'cutaway' && main.type !== 'interior_garage'
      ? roads.map(segment => ({ ...segment, exteriorOnly: true })) : roads,
    entities, props: mode === 'cutaway' ? dressing.map(prop => ({ ...prop, exteriorOnly: true })) : dressing, levels, zones,
    dynamics: [...new Set([...dynamics, ...(roads.some(segment => segment.traffic) ? ['traffic'] : [])])],
    camera: {
      overview: config.overview ?? overview,
      top: { pos: [target[0], 420 + boundsHeight, target[2] + 0.01], target: [...target] },
      orbit: { pos: [-distance, distance * 0.55, distance], target: [...target], autoRotateSpeed: 0.65 }
    }
  }
}

export const SCENE_RECIPES = [
  buildScene('smart-park', '01', '总部科技园', 'glass-tower-fountain-plaza', '错落玻璃塔群与中轴喷泉', '#249cc9', {
    angle: [32, 23],
    terrain: 'flat', tint: '#c9ddea', strata: [['广场', 0], ['办公', 8], ['塔冠', 46]],
    entities: [
      entity('glass_tower', '总部主塔', -55, -28, 48, 44, 92, { taper: 0.76, helipad:true }),
      entity('glass_tower', '研发塔', 69, -58, 41, 38, 64),
      entity('glass_tower', '创业塔', 89, 32, 31, 33, 48),
      entity('fountain_plaza', '入口喷泉广场', 0, 43, 65, 38, 2, {jetHeight:7.2})
    ],
    roads: [...road(9,true,[-180,82],[150,82]), ...road(6,false,[-44,82],[-44,15],[32,15],[32,-77]),
      ...road(6, false, [-44,15], [-103,15], [-103,-77], [32,-77])],
    props: [props('trees', -91, -44, 1, 4, 0, 14), {...props('trees',-37,29,2,4,74,11),variant:'uplight'}, props('streetLights', -105, 75, 8, 1, 30, 0)], dynamics: ['water-ripple', 'traffic'], waters: [{...water('pool', 0, 43, 22, 18), carveOnly:true}]
  }),
  buildScene('smart-park', '02', '研发双子楼', 'skybridge-sunken-court', '空中连廊双塔与下沉庭院', '#557ec4', {
    terrain: 'flat', tint: '#cbd5df', strata: [['下沉广场', -4], ['大堂', 0], ['连廊', 35]],
    entities: [
      entity('twin_towers_bridge', '双塔连廊', 0, -30, 139, 42, 78, { bridgeY: 35 }),
      entity('fountain_plaza', '下沉广场', 0, 38, 78, 42, 5, { baseY: -4, sunken: 1 })
    ],
    roads: [...road(8, true, [-160, 70], [92, 70], [92, -76])],
    props: [props('streetLights', -75, 63, 6, 1, 25, 0)], dynamics: ['beacon']
  }),
  buildScene('smart-park', '03', '产业孵化器', 'incubator-solar-court', 'U形孵化器与屋顶光伏', '#718b47', {
    terrain: 'flat', tint: '#bcc8cb', strata: [['庭院', 0], ['实验层', 5], ['屋面', 15]],
    entities: [
      entity('u_courtyard_building', '孵化庭院', 0, -18, 158, 94, 15),
      entity('solar_array', '屋顶能源区', 0, -52, 104, 18, 5, { baseY: 15, tilt: 18 })
    ],
    roads: [...road(6, false, [0, 101], [0, 46]), ...road(8, true, [-176, 72], [-101, 72], [-101, -72])],
    props: [props('trees', -78, 45, 7, 1, 25, 0)], dynamics: []
  }),
  buildScene('smart-park', '04', '生物医药园', 'cryogenic-lab-campus', '通风实验楼与液氮罐组', '#42a79c', {
    terrain: 'flat', tint: '#d4e3dd', strata: [['实验首层', 0], ['通风夹层', 9], ['屋面', 20]],
    entities: [
      entity('clean_plant', '生物实验楼', -46, -18, 131, 65, 20, { roofFans: 6 }),
      entity('tank_farm', '液氮罐组', 96, -24, 56, 48, 25, { vessels: 6 }),
      entity('pipe_rack', '低温管廊', 40, -16, 43, 8, 7)
    ],
    roads: [...road(8, true, [-155, 42], [138, 42], [138, -55])],
    props: [props('fence', 145, -68, 1, 8, 0, 14)], dynamics: ['beacon']
  }),
  buildScene('smart-park', '05', '物流产业园', 'freight-dock-spine', '条形仓库与货运月台车流', '#c78233', {
    terrain: 'flat', tint: '#d6d3c4', strata: [['月台', 0], ['货架', 6], ['高位库', 14]],
    entities: [
      entity('high_bay_warehouse', '西货仓', -45, -39, 204, 46, 21, { docks: 8 }),
      entity('podium_hall', '装卸月台', -42, -7, 194, 13, 4),
      entity('high_bay_warehouse', '中转仓', 109, 55, 87, 34, 15)
    ],
    roads: [...road(12, true, [-178, 22], [167, 22], [167, -83])],
    props: [props('parkedTrucks', -125, 4, 7, 1, 27, 0)], dynamics: ['traffic']
  }),
  buildScene('smart-park', '06', '文创街区', 'brick-chimney-promenade', '红砖厂房烟囱步行街', '#ab5841', {
    terrain: 'flat', tint: '#bccbd2', strata: [['街巷', 0], ['夹层', 4], ['阁楼', 8]],
    entities: [
      entity('old_brick_plant', '北侧艺术工坊', -36, -42, 166, 34, 15, { bays: 6 }),
      entity('old_brick_plant', '南侧画廊', 12, 36, 125, 29, 11),
      entity('blast_furnace', '保留砖烟囱', 110, -40, 13, 13, 48, { variant: 'chimney' })
    ],
    roads: [...road(6, false, [-166, -2], [-42, -2], [52, 1], [170, 1])],
    props: [props('streetLights', -132, 7, 9, 1, 30, 0)], dynamics: []
  }),
  buildScene('smart-park', '07', '生态科创谷', 'terraced-lake-valley', '山谷湖畔退台研发楼', '#529875', {
    terrain: 'valley', tint: '#e4d5c9', strata: [['谷底', 0], ['湖畔台地', 8], ['山腰台地', 17]],
    entities: [
      entity('slab_building', '湖畔研发楼', -74, 29, 96, 31, 10),
      entity('slab_building', '二级台地楼', -78, -12, 112, 28, 12, { baseY: 8 }),
      entity('slab_building', '观景台地楼', -51, -50, 88, 30, 13, { baseY: 17 }),
      entity('park_pavilion_bridge', '湖上栈桥', 71, 16, 74, 13, 7)
    ],
    roads: [...road(6, false, [-163, 71], [-128, 35], [-141, -12], [-118, -59])],
    props: [props('trees', 107, -62, 4, 3, 14, 14)], dynamics: ['water-ripple'], waters: [water('lake', 65, 20, 133, 95)]
  }),
  buildScene('smart-park', '08', '综合保税区', 'bonded-inspection-lanes', '围网卡口与海关查验平台', '#506c81', {
    terrain: 'flat', tint: '#c3cfce', strata: [['卡口', 0], ['查验层', 4], ['监控层', 9]],
    entities: [
      entity('toll_canopy', '卡口闸道', -57, 42, 105, 24, 12, { lanes: 5 }),
      entity('podium_hall', '海关查验平台', 30, -32, 106, 58, 11),
      entity('high_bay_warehouse', '保税货仓', 124, -38, 55, 48, 20)
    ],
    roads: [...road(12, true, [-57, 105], [-57, -3], [28, -3], [136, -3])],
    props: [props('fence', -155, -85, 22, 1, 14, 0), props('fence', 157, -85, 1, 12, 0, 14), props('containers', -128, -57, 3, 4, 15, 12)], dynamics: ['traffic']
  }),
  buildScene('smart-park', '09', '新能源示范园', 'wind-solar-charging-yard', '屋顶光伏双风机与充电车棚', '#669e3e', {
    angle: [-18, 23],
    terrain: 'hills', tint: '#ddd5c3', strata: [['车棚', 0], ['设备层', 5], ['光伏屋面', 12]],
    entities: [
      entity('slab_building', '示范楼', -47, -24, 106, 45, 12),
      entity('solar_array', '屋顶电池板', -47, -24, 95, 38, 4, { baseY: 12 }),
      entity('wind_turbine', '西风机', -128, 42, 27, 27, 54),
      entity('wind_turbine', '东风机', 118, -48, 31, 31, 65),
      entity('toll_canopy', '充电车棚', 62, 40, 67, 24, 7, { chargers: 8 })
    ],
    roads: [
      ...road(8, true, [-185, 78], [97, 78], [97, 19]),
      ...road(6, false, [97, 19], [-113, 19], [-113, 78]),
      ...road(6, false, [97, 19], [97, -48], [111, -48]),
      ...road(7, false, [22, 78], [22, 19]),
      ...road(5, false, [-113, 42], [-122, 42])
    ],
    props: [{
      type: 'cars', count: 5, area: { x: 62, z: 49, w: 64, d: 6 },
      items: [0, 1, 3, 5, 7].map(i => ({ x: 62 + (i - 3.5) * 67 / 8, y: 0.26, z: 49.1, rot: Math.PI / 2 }))
    }], dynamics: ['wind-turbine', 'traffic']
  }),
  buildScene('smart-park', '10', '软件园中庭', 'atrium-ring-campus', '环形办公楼与玻璃中庭顶', '#537ebe', {
    terrain: 'flat', tint: '#d2d7d8', strata: [['中庭', 0], ['办公环廊', 7], ['采光顶', 23]],
    entities: [
      entity('u_courtyard_building', '环形软件楼', 0, -8, 162, 112, 24, { variant: 'ring' }),
      entity('dome_hall', '中庭玻璃顶', 0, -8, 70, 47, 12, { baseY: 23, material: 'glass' }),
      entity('podium_hall', '入口门厅', 0, 60, 56, 18, 8)
    ],
    roads: [...road(8, true, [-166, 82], [-48, 82], [0, 73], [48, 82], [164, 82])],
    props: [props('trees', -116, -67, 1, 8, 0, 18)], dynamics: []
  }),
  buildScene('commercial-office', '01', '甲级超高层', 'tapered-spire-skyline', '收分超高塔与白模街坊', '#327da8', {
    terrain: 'flat', tint: '#cbd5df', strata: [['门厅', 0], ['空中大堂', 72], ['塔冠', 264]],
    entities: [
      entity('glass_tower', '甲级主塔', 0, -5, 65, 59, 300, { taper: 0.36, spire: 1 }),
      entity('slab_building', '西侧白模街坊', -99, -40, 62, 41, 38, { color: '#eeeeec' }),
      entity('point_tower', '东侧白模街坊', 97, 29, 41, 34, 54, { color: '#f4f4f1' })
    ],
    roads: [...road(12, true, [-175, 65], [171, 65]), ...road(8, true, [-64, -106], [-64, 65])],
    props: [props('streetLights', -163, 77, 12, 1, 28, 0)], dynamics: ['beacon', 'traffic']
  }),
  buildScene('commercial-office', '02', '金融中心裙楼', 'crescent-podium-garden', '金融塔与弧形屋顶花园', '#428999', {
    terrain: 'flat', tint: '#bcc8cb', strata: [['商业街', 0], ['裙房', 8], ['花园层', 16]],
    entities: [
      entity('podium_hall', '弧形商业裙房', -16, 10, 157, 66, 16, { variant: 'crescent' }),
      entity('glass_tower', '金融塔', -42, -16, 58, 44, 86, { baseY: 16 }),
      entity('park_pavilion_bridge', '屋顶花园', 31, 12, 42, 31, 5, { baseY: 16 })
    ],
    roads: [...road(7, true, [-142, 52], [-48, 65], [50, 60], [106, 30])],
    props: [props('trees', 103, -75, 3, 5, 17, 17)], dynamics: ['traffic']
  }),
  buildScene('commercial-office', '03', '联合办公空间', 'open-desk-loft', '开放工位岛与玻璃会议盒', '#d88c49', {
    mode: 'cutaway', terrain: 'flat', tint: '#d4e3dd', strata: [['共享层', 0], ['夹层', 4], ['会议层', 8]],
    entities: [
      entity('interior_office', '开放办公区', -24, 0, 142, 86, 13, { desks: 30, variant: 'islands' }),
      entity('interior_office', '玻璃会议室', 80, -18, 48, 43, 10, { variant: 'meeting' }),
      entity('podium_hall', '共享茶歇台', 77, 36, 42, 26, 4, { variant: 'pantry' })
    ],
    roads: [...road(4, false, [-110, 60], [72, 60], [119, 38])],
    props: [props('trees', -122, -48, 1, 5, 0, 20)], dynamics: []
  }),
  buildScene('commercial-office', '04', '总部独栋', 'reflecting-pool-headquarters', '独栋总部与镜面草坪', '#5a966d', {
    terrain: 'flat', tint: '#d6d3c4', strata: [['接待', 0], ['办公', 6], ['董事层', 13]],
    entities: [
      entity('glass_tower', '总部独栋', 34, -28, 86, 55, 22, { taper: 1 }),
      entity('park_pavilion_bridge', '草坪廊亭', -93, 19, 55, 16, 5)
    ],
    roads: [...road(6, false, [-169, 45], [-60, 45], [-12, 16], [40, 16])],
    props: [props('trees', -137, -72, 8, 1, 33, 0)], dynamics: ['water-ripple'], waters: [water('pool', 56, 54, 114, 22)]
  }),
  buildScene('commercial-office', '05', '挑高大堂', 'atrium-escalator', '通高玻璃门厅与交叉扶梯', '#bb8b56', {
    mode: 'cutaway', terrain: 'flat', tint: '#bccbd2', strata: [['大堂', 0], ['扶梯平台', 6], ['空中连廊', 12]],
    entities: [
      entity('podium_hall', '挑空玻璃大堂', -18, -5, 135, 80, 21, { material: 'glass', voidRatio: 0.7 }),
      entity('interior_office', '扶梯连廊', 23, 10, 50, 16, 16, { variant: 'escalator' })
    ],
    roads: [...road(5, false, [-96, 51], [-18, 51], [-18, 36])],
    props: [props('streetLights', -78, 55, 6, 1, 26, 0)], dynamics: []
  }),
  buildScene('commercial-office', '06', '会议中心', 'dome-flag-forecourt', '会议穹顶与旗阵前庭', '#8376ba', {
    terrain: 'flat', tint: '#e4d5c9', strata: [['大厅', 0], ['会议层', 5], ['看台', 11]],
    entities: [
      entity('dome_hall', '中央会议厅', 0, -26, 118, 76, 32),
      entity('podium_hall', '旗阵前广场', 0, 47, 136, 41, 2, { flagpoles: 7 }),
      entity('slab_building', '分会场', -116, -31, 61, 42, 14)
    ],
    roads: [...road(9, true, [-145, 77], [108, 77], [108, -40])],
    props: [props('trees', -66, 68, 7, 1, 22, 0)], dynamics: []
  }),
  buildScene('commercial-office', '07', '智慧楼宇标准层', 'core-office-floor', '核心筒环形标准办公层', '#5a9bae', {
    mode: 'cutaway', terrain: 'flat', tint: '#c3cfce', strata: [['办公首层', 0], ['标准层', 4], ['上层', 8]],
    entities: [
      entity('interior_office', '环绕核心筒工位', 0, 0, 142, 84, 12, { variant: 'core', desks: 48 }),
      entity('point_tower', '垂直交通核心筒', 0, 0, 26, 22, 17, { lifts: 4 })
    ],
    roads: [...road(4, false, [-99, 56], [90, 56], [90, 2])],
    props: [props('streetLights', -82, 62, 5, 1, 35, 0)], dynamics: []
  }),
  buildScene('commercial-office', '08', '屋顶机电层', 'rooftop-chiller-helipad', '屋顶冷机与直升机坪', '#557a95', {
    terrain: 'flat', tint: '#ddd5c3', strata: [['裙楼', 0], ['设备层', 10], ['屋顶', 20]],
    entities: [
      entity('slab_building', '机电基座', 0, 0, 166, 95, 20),
      entity('cooling_tower', '冷却塔组', -47, -13, 46, 34, 15, { baseY: 20, cells: 3 }),
      entity('clean_plant', '冷水机组', 9, -24, 37, 18, 7, { baseY: 20 }),
      entity('runway_apron', '屋顶停机坪', 46, 17, 54, 48, 1, { baseY: 20, variant: 'helipad' })
    ],
    roads: [...road(8, true, [-149, 69], [124, 69])],
    props: [props('cars', -111, -31, 1, 4, 0, 17)], dynamics: ['beacon']
  }),
  buildScene('commercial-office', '09', '地下智能车库', 'sensor-grid-garage', '车位网格与入口坡道', '#538582', {
    mode: 'cutaway', terrain: 'flat', tint: '#d2d7d8', strata: [['地下二层', -8], ['地下一层', -4], ['入口层', 0]],
    entities: [
      entity('interior_garage', '地下车库', -15, -2, 176, 100, 12, { baseY: -8, stalls: 64 }),
      entity('spiral_garage', '入口螺旋坡道', 104, -12, 48, 47, 12, { baseY: -8 })
    ],
    roads: [...road(7, true, [155, 88], [108, 88], [106, 9])],
    props: [props('cars', -88, -30, 9, 2, 18, 48)], dynamics: ['traffic']
  }),
  buildScene('commercial-office', '10', '综合安防中心', 'security-video-wall', '阶梯指挥席与拼接大屏墙', '#4d678d', {
    mode: 'cutaway', terrain: 'flat', tint: '#c9ddea', strata: [['值守', 0], ['指挥', 4], ['会商', 8]],
    entities: [
      entity('interior_command', '安防指挥中心', 0, -8, 146, 86, 13, { screens: 24, desks: 15 }),
      entity('interior_office', '会商室', 109, -28, 55, 42, 10, { variant: 'meeting' })
    ],
    roads: [...road(4, false, [-95, 53], [91, 53], [111, 22])],
    props: [props('streetLights', -76, 59, 5, 1, 34, 0)], dynamics: ['beacon']
  }),
  buildScene('industrial-mfg', '01', '智能装配车间', 'robot-assembly-bay', '剖开大跨厂房与机械臂装配线', '#dc8b30', {
    mode: 'cutaway', terrain: 'flat', tint: '#bcc8cb', strata: [['装配地坪', 0], ['检修台', 4], ['行车层', 10]],
    entities: [
      entity('arch_factory', '大跨装配车间', 0, 0, 189, 94, 18, { openRoof: 1 }),
      entity('assembly_line', '装配产线', -8, -14, 144, 22, 7, { robots: 6, variant: 'assembly' }),
      entity('assembly_line', 'AGV回送线', -15, 18, 122, 11, 4, { variant: 'agv' })
    ],
    roads: [...road(7, false, [-156, 60], [125, 60], [125, -41])],
    props: [props('parkedTrucks', 106, -45, 1, 3, 0, 18)], dynamics: ['conveyor']
  }),
  buildScene('industrial-mfg', '02', 'SMT无尘车间', 'smt-cleanroom-spine', '洁净围护与平行SMT贴片线', '#72aaa7', {
    mode: 'cutaway', terrain: 'flat', tint: '#d4e3dd', strata: [['洁净地坪', 0], ['工艺层', 3], ['净化夹层', 7]],
    entities: [
      entity('clean_plant', '白色洁净车间', 0, 0, 173, 76, 12, { openRoof: 1 }),
      entity('assembly_line', 'SMT贴片一线', -9, -16, 131, 9, 4, { variant: 'smt' }),
      entity('assembly_line', 'SMT回流焊线', 8, 13, 115, 10, 5, { variant: 'reflow' })
    ],
    roads: [...road(4, false, [-127, -52], [-98, -52], [-98, 36])],
    props: [props('streetLights', -119, -39, 1, 4, 0, 19)], dynamics: ['conveyor']
  }),
  buildScene('industrial-mfg', '03', '汽车焊装线', 'welding-body-shop', '锯齿屋顶与焊接机器人阵列', '#ce683c', {
    terrain: 'flat', tint: '#d6d3c4', strata: [['焊装地坪', 0], ['巡视台', 5], ['屋架层', 12]],
    entities: [
      entity('sawtooth_factory', '锯齿焊装厂房', -35, -18, 162, 79, 22, { bays: 8 }),
      entity('assembly_line', '车身流转产线', -36, -17, 144, 24, 7, { variant: 'welding', robots: 12 }),
      entity('high_bay_warehouse', '车身缓冲库', 99, 26, 61, 60, 18)
    ],
    roads: [...road(9, true, [-148, 54], [38, 54], [56, 72], [149, 72])],
    props: [props('parkedTrucks', -105, 36, 4, 1, 25, 0)], dynamics: ['conveyor']
  }),
  buildScene('industrial-mfg', '04', '钢铁冶炼厂房', 'hot-blast-furnaces', '高炉热风炉与冶炼长厂房', '#935344', {
    terrain: 'flat', tint: '#bccbd2', strata: [['炉前', 0], ['风口平台', 10], ['炉顶', 32]],
    entities: [
      entity('blast_furnace', '冶炼高炉', -64, -17, 37, 38, 65),
      entity('tank_farm', '热风炉组', 0, -24, 51, 28, 31, { vessels: 3 }),
      entity('blast_furnace', '排烟烟囱', 58, -43, 11, 11, 74, { variant: 'chimney' }),
      entity('arch_factory', '出铁厂房', 14, 35, 158, 35, 17)
    ],
    roads: [...road(10, true, [-152, 77], [135, 77]), ...road(6, false, [-139, -57], [99, -57])],
    props: [props('parkedTrucks', -108, 65, 4, 1, 23, 0)], dynamics: ['beacon']
  }),
  buildScene('industrial-mfg', '05', '化工罐区', 'flare-pipe-tank-farm', '储罐球罐管廊与火炬塔', '#b39759', {
    terrain: 'flat', tint: '#e4d5c9', strata: [['罐区', 0], ['巡检桥', 6], ['罐顶', 17]],
    entities: [
      entity('tank_farm', '立式罐组', -66, -26, 112, 75, 23, { vessels: 8 }),
      entity('sphere_tank', '球罐组', 70, -24, 60, 43, 27, { vessels: 3 }),
      entity('pipe_rack', '输送管廊', 0, 31, 210, 13, 9,{variant:'three-tier'}),
      entity('flare_tower', '放空火炬塔', 136, 40, 14, 14, 58)
    ],
    roads: [...road(7, true, [-154, 62], [161, 62], [161, -77])],
    scenery:[entity('cooling_tower','循环水冷却塔',130,-53,39,29,22,{cells:2}),entity('sawtooth_factory','防爆生产车间',-85,88,83,24,13,{bays:5})],
    props: [props('fence', -144, -80, 22, 1, 14, 0), {...props('parkedTrucks',-113,69,4,1,22,0),variant:'tanker'}], dynamics: ['beacon']
  }),
  buildScene('industrial-mfg', '06', '食品冷链车间', 'reefer-docking-court', '无窗冷库与冷藏车装卸台', '#82a8bf', {
    terrain: 'flat', tint: '#c3cfce', strata: [['冷藏间', 0], ['高位库', 6], ['机组层', 13]],
    entities: [
      entity('clean_plant', '无窗冷库', -45, -18, 154, 79, 19, { windows: 0 }),
      entity('podium_hall', '冷链月台', -44, 29, 138, 14, 4, { docks: 7 }),
      entity('cooling_tower', '制冷机组', 79, -46, 40, 27, 13)
    ],
    roads: [...road(11, true, [-150, 70], [87, 70], [114, 38], [114, -41])],
    props: [props('parkedTrucks', -106, 44, 6, 1, 25, 0)], dynamics: ['traffic']
  }),
  buildScene('industrial-mfg', '07', '纺织厂房', 'textile-northlights', '超长锯齿纺织大厅与布匹仓', '#b57e77', {
    terrain: 'flat', tint: '#ddd5c3', strata: [['织造层', 0], ['维护层', 5], ['采光顶', 11]],
    entities: [
      entity('sawtooth_factory', '北向采光纺织厅', -10, -26, 276, 51, 16, { bays: 16 }),
      entity('high_bay_warehouse', '布匹卷料仓', 78, 44, 93, 36, 13),
      entity('assembly_line', '络筒线', -93, 34, 85, 13, 5, { variant: 'loom' })
    ],
    roads: [...road(7, true, [-164, 5], [141, 5], [141, 67])],
    props: [props('streetLights', -140, 13, 10, 1, 30, 0)], dynamics: ['conveyor']
  }),
  buildScene('industrial-mfg', '08', '精密机加工区', 'cnc-arch-halls', '拱顶机加工车间与CNC岛', '#668c9d', {
    terrain: 'flat', tint: '#d2d7d8', strata: [['加工层', 0], ['检修层', 4], ['拱顶层', 10]],
    entities: [
      entity('arch_factory', '机加工拱厅', -26, -5, 147, 86, 18),
      entity('assembly_line', 'CNC机床岛', -27, -4, 108, 54, 6, { variant: 'cnc', rows: 3 }),
      entity('podium_hall', '刀具间', 100, -30, 49, 38, 12)
    ],
    roads: [...road(7, true, [-117, 58], [105, 58], [105, 0])],
    props: [props('cars', 67, 29, 5, 1, 14, 0)], dynamics: ['conveyor']
  }),
  buildScene('industrial-mfg', '09', '自动化立库', 'stacker-high-bay', '高位货架堆垛机与出库输送线', '#b16d32', {
    terrain: 'flat', tint: '#c9ddea', strata: [['出入库', 0], ['货架中段', 12], ['堆垛层', 25]],
    entities: [
      entity('high_bay_warehouse', '自动高架库', -43, -8, 116, 91, 37, { racks: 12, stackers: 3 }),
      entity('assembly_line', '出库输送线', 62, 13, 93, 13, 5, { variant: 'roller' }),
      entity('podium_hall', '分拣月台', 114, 7, 35, 42, 8)
    ],
    roads: [...road(10, true, [-148, 72], [157, 72], [157, -43])],
    props: [props('containers', -127, -40, 1, 4, 0, 19)], dynamics: ['conveyor']
  }),
  buildScene('industrial-mfg', '10', '工业环保处理站', 'industrial-scrubber-basin', '沉淀池与除尘塔烟囱', '#6c947d', {
    terrain: 'flat', tint: '#cbd5df', strata: [['水处理区', 0], ['检修层', 6], ['监测台', 18]],
    entities: [
      entity('circular_clarifier', '沉淀池', -68, 2, 79, 79, 7),
      entity('cooling_tower', '除尘塔', 31, -38, 34, 30, 35, { variant: 'scrubber' }),
      entity('blast_furnace', '净气烟囱', 93, -44, 15, 15, 47, { variant: 'chimney' }),
      entity('pipe_rack', '净化管廊', 57, 12, 82, 13, 8)
    ],
    roads: [...road(7, true, [-137, 64], [127, 64], [127, -69])],
    props: [props('trees', -150, -61, 1, 8, 0, 15)], dynamics: ['sludge-bridge'], waters: [water('pool', -68, 2, 65, 65)]
  }),
  buildScene('healthcare', '01', '三甲门诊大楼', 'clinic-ward-helipad', '门诊裙楼住院塔与停机坪', '#429b91', {
    terrain: 'flat', tint: '#d4e3dd', strata: [['门诊', 0], ['连通层', 10], ['停机坪', 52]],
    entities: [
      entity('podium_hall', '门诊裙楼', -25, 24, 151, 66, 15),
      entity('point_tower', '住院塔', 31, -35, 61, 57, 52),
      entity('runway_apron', '急救停机坪', 31, -35, 48, 44, 2, { baseY: 52, variant: 'helipad' })
    ],
    roads: [...road(9, true, [-157, 74], [-48, 66], [64, 66], [137, 82])],
    props: [props('cars', -128, -40, 3, 5, 13, 15)], dynamics: ['beacon', 'traffic']
  }),
  buildScene('healthcare', '02', '住院部病区', 'three-wing-ward', 'Y形放射住院病区', '#66a68c', {
    terrain: 'flat', tint: '#d6d3c4', strata: [['护理站', 0], ['病区', 7], ['康复层', 20]],
    entities: [
      entity('slab_building', '北翼病区', 0, -35, 30, 78, 33),
      entity('slab_building', '西南病房', -37, 23, 82, 29, 29, { rot: -0.52 }),
      entity('slab_building', '东南病房', 37, 23, 82, 29, 29, { rot: 0.52 }),
      entity('point_tower', '中心护士站', 0, -1, 34, 31, 38)
    ],
    roads: [...road(6, true, [-132, 71], [0, 54], [127, 71])],
    props: [props('trees', -91, -77, 2, 5, 18, 18)], dynamics: []
  }),
  buildScene('healthcare', '03', '急诊抢救中心', 'ambulance-triage-canopy', '急诊红标与救护车雨棚', '#c64e55', {
    terrain: 'flat', tint: '#bccbd2', strata: [['抢救层', 0], ['观察层', 4], ['留观层', 8]],
    entities: [
      entity('podium_hall', '急诊抢救大厅', -17, -16, 118, 65, 15, { sign: 'cross' }),
      entity('toll_canopy', '救护车雨棚', -18, 29, 83, 24, 7),
      entity('interior_medical', '留观病区', 88, -39, 57, 48, 12)
    ],
    roads: [...road(10, true, [-153, 50], [-56, 31], [28, 31], [92, 57], [154, 57])],
    props: [props('ambulances', -45, 30, 4, 1, 18, 0)], dynamics: ['traffic', 'beacon']
  }),
  buildScene('healthcare', '04', '洁净手术室', 'sterile-theatre-suite', '洁净手术层与无菌走廊', '#79b9af', {
    mode: 'cutaway', terrain: 'flat', tint: '#e4d5c9', strata: [['手术层', 0], ['洁净夹层', 4], ['净化机房', 8]],
    entities: [
      entity('interior_medical', '无菌手术区', -19, -6, 136, 78, 12, { variant: 'operating', tables: 4 }),
      entity('clean_plant', '净化机房', 82, -29, 46, 35, 11),
      entity('interior_medical', '洁净转运廊', -12, 45, 118, 13, 5, { variant: 'corridor' })
    ],
    roads: [...road(4, false, [-106, 60], [-106, 16], [-91, 16])],
    props: [props('streetLights', 110, -50, 1, 5, 0, 16)], dynamics: []
  }),
  buildScene('healthcare', '05', '医学影像中心', 'imaging-magnet-suite', 'CT扫描环与MRI屏蔽间', '#5782bd', {
    mode: 'cutaway', terrain: 'flat', tint: '#c3cfce', strata: [['影像层', 0], ['屏蔽层', 3], ['设备层', 6]],
    entities: [
      entity('interior_medical', 'CT扫描室', -43, 0, 76, 61, 10, { variant: 'ct' }),
      entity('interior_medical', 'MRI磁体室', 46, -12, 78, 67, 10, { variant: 'mri' }),
      entity('interior_office', '阅片控制间', 27, 41, 92, 21, 7, { variant: 'reading' })
    ],
    roads: [...road(4, false, [-118, 47], [-88, 47], [-88, 4])],
    props: [props('trees', -116, -46, 1, 4, 0, 18)], dynamics: []
  }),
  buildScene('healthcare', '06', '智慧药房', 'automatic-dispensary', '自动药柜与发药窗口', '#47a888', {
    mode: 'cutaway', terrain: 'flat', tint: '#ddd5c3', strata: [['发药层', 0], ['药架层', 3], ['补药层', 6]],
    entities: [
      entity('interior_medical', '自动药柜区', -21, -12, 119, 73, 10, { variant: 'pharmacy', rows: 6 }),
      entity('assembly_line', '自动发药输送带', -1, 30, 114, 10, 4, { variant: 'dispensing' }),
      entity('interior_medical', '配药间', 88, -25, 48, 43, 9, { variant: 'dispensing' })
    ],
    roads: [...road(4, false, [-102, 50], [97, 50])],
    props: [props('streetLights', -83, 57, 6, 1, 27, 0)], dynamics: ['conveyor']
  }),
  buildScene('healthcare', '07', '体检中心', 'screening-garden-ring', '体检环廊与内庭花园', '#98a652', {
    terrain: 'flat', tint: '#d2d7d8', strata: [['导检层', 0], ['检查层', 4], ['环廊层', 8]],
    entities: [
      entity('u_courtyard_building', '体检环楼', 0, -8, 145, 101, 13, { variant: 'ring' }),
      entity('park_pavilion_bridge', '内庭花园', 1, -8, 48, 34, 5),
      entity('podium_hall', '导检门厅', -8, 52, 52, 17, 7)
    ],
    roads: [...road(6, false, [-117, 74], [-8, 68], [-8, 58])],
    props: [props('trees', -18, -16, 3, 2, 18, 14)], dynamics: []
  }),
  buildScene('healthcare', '08', '实验室研发楼', 'vent-stack-research-lab', '实验楼与成排通风竖井', '#688caa', {
    terrain: 'flat', tint: '#c9ddea', strata: [['实验层', 0], ['研发层', 8], ['通风屋面', 17]],
    entities: [
      entity('clean_plant', '实验楼', -17, -8, 153, 61, 17),
      entity('pipe_rack', '屋顶排风管廊', -17, -8, 122, 8, 6, { baseY: 17 }),
      entity('tank_farm', '通风竖井组', -15, -28, 98, 12, 13, { baseY: 17, vessels: 6 }),
      entity('clean_plant', '样本室', 104, 34, 46, 36, 10)
    ],
    roads: [...road(6, true, [-127, 48], [69, 48], [72, 71], [144, 71])],
    props: [props('cars', -105, -69, 7, 1, 21, 0)], dynamics: ['beacon']
  }),
  buildScene('healthcare', '09', '院区后勤能源中心', 'hospital-utility-yard', '锅炉烟囱液氧罐与冷却塔', '#8d8474', {
    terrain: 'flat', tint: '#cbd5df', strata: [['动力站', 0], ['供氧层', 5], ['检修平台', 13]],
    entities: [
      entity('arch_factory', '锅炉房', -64, -12, 96, 64, 21),
      entity('blast_furnace', '锅炉烟囱', -120, -38, 12, 12, 46, { variant: 'chimney' }),
      entity('tank_farm', '液氧罐组', 43, -31, 53, 37, 20, { vessels: 4 }),
      entity('cooling_tower', '循环冷却塔', 101, 24, 51, 39, 30)
    ],
    roads: [...road(8, true, [-146, 58], [141, 58], [141, -58])],
    props: [props('fence', -129, -68, 18, 1, 15, 0)], dynamics: ['beacon']
  }),
  buildScene('healthcare', '10', '康养社区', 'lakeside-recovery-lodges', '坡顶康养组团与湖面步道', '#9ca85f', {
    terrain: 'hills', tint: '#bcc8cb', strata: [['湖畔', 0], ['护理层', 4], ['阁楼', 8]],
    entities: [
      entity('pitched_villa', '康养主院', -65, -31, 62, 38, 14),
      entity('pitched_villa', '康复小院', -119, 24, 47, 29, 10),
      entity('pitched_villa', '照护院', 1, -55, 52, 29, 12),
      entity('park_pavilion_bridge', '湖面步道', 33, 15, 94, 12, 5, { rot: -0.24 })
    ],
    roads: [...road(5, false, [-157, 67], [-85, 48], [-36, 15], [15, 5], [78, -27])],
    props: [props('trees', 89, -66, 4, 4, 16, 15)], dynamics: ['water-ripple'], waters: [water('lake', 61, 38, 158, 78)]
  }),
  buildScene('smart-campus', '01', '教学主楼', 'axial-clock-academy', '中轴钟楼与对称教学翼', '#a28164', {
    terrain: 'flat', tint: '#d6d3c4', strata: [['门厅', 0], ['教学层', 6], ['钟楼层', 18]],
    entities: [
      entity('colonnade_hall', '教学主楼', 0, -13, 82, 43, 22),
      entity('point_tower', '中央钟楼', 0, -23, 19, 20, 46, { clock: 1 }),
      entity('slab_building', '西教学翼', -85, -23, 81, 29, 16),
      entity('slab_building', '东教学翼', 85, -23, 81, 29, 16)
    ],
    roads: [...road(6, false, [0, 102], [0, 17]), ...road(7, true, [-153, 57], [147, 57])],
    props: [props('trees', -24, 28, 2, 6, 48, 13)], dynamics: ['beacon']
  }),
  buildScene('smart-campus', '02', '图书馆', 'book-leaf-library', '翻书形玻璃馆与镜池', '#638fb2', {
    terrain: 'flat', tint: '#bccbd2', strata: [['借阅', 0], ['阅览', 6], ['典藏', 13]],
    entities: [
      entity('glass_tower', '西书页阅览厅', -32, -17, 59, 66, 21, { rot: -0.22, variant: 'book' }),
      entity('glass_tower', '东书页典藏厅', 32, -17, 59, 66, 28, { rot: 0.22, variant: 'book' })
    ],
    roads: [...road(5, false, [-123, 54], [-51, 54], [-49, 23], [36, 23], [114, 43])],
    props: [props('trees', -113, -67, 1, 7, 0, 18)], dynamics: ['water-ripple'], waters: [water('pool', 1, 57, 82, 32)]
  }),
  buildScene('smart-campus', '03', '实验实训楼', 'lab-and-training-wing', '长条实验楼与拱顶实训车间', '#74879c', {
    terrain: 'flat', tint: '#e4d5c9', strata: [['实训层', 0], ['实验层', 5], ['研发层', 11]],
    entities: [
      entity('slab_building', '实验长楼', -34, -37, 200, 32, 19),
      entity('arch_factory', '实训车间', 64, 29, 92, 55, 17),
      entity('pipe_rack', '实验连廊', 55, -2, 15, 33, 6)
    ],
    roads: [...road(7, true, [-151, 21], [-17, 21], [-17, 68], [134, 68])],
    props: [props('cars', -115, -5, 5, 1, 19, 0)], dynamics: []
  }),
  buildScene('smart-campus', '04', '学生宿舍楼', 'dormitory-row-gardens', '行列宿舍与林荫巷道', '#b98769', {
    terrain: 'flat', tint: '#c3cfce', strata: [['生活层', 0], ['宿舍层', 6], ['顶层', 15]],
    entities: [
      entity('slab_building', '一舍', -73, -36, 105, 24, 21),
      entity('slab_building', '二舍', 68, -36, 105, 24, 21),
      entity('slab_building', '三舍', -73, 30, 105, 24, 21),
      entity('slab_building', '四舍', 68, 30, 105, 24, 21)
    ],
    roads: [...road(5, false, [-152, -2], [153, -2]), ...road(6, false, [0, -85], [0, 84])],
    props: [props('trees', -122, 11, 13, 1, 20, 0)], dynamics: []
  }),
  buildScene('smart-campus', '05', '体育馆', 'curved-roof-gym', '曲面体育馆与训练副馆', '#4f9dac', {
    terrain: 'flat', tint: '#ddd5c3', strata: [['场地', 0], ['看台', 6], ['上层', 14]],
    entities: [
      entity('curved_arena', '曲面主馆', -35, 0, 152, 98, 32),
      entity('curved_arena', '训练副馆', 102, -19, 66, 48, 17)
    ],
    roads: [...road(8, true, [-151, 68], [94, 68], [147, 29])],
    props: [props('trees', -118, -72, 11, 1, 22, 0)], dynamics: []
  }),
  buildScene('smart-campus', '06', '校园食堂', 'dining-terrace', '双层大跨食堂与外摆平台', '#c79549', {
    terrain: 'flat', tint: '#d2d7d8', strata: [['餐厅', 0], ['二层食堂', 5], ['露台层', 10]],
    entities: [
      entity('podium_hall', '大跨食堂', -28, -14, 146, 69, 14, { bays: 5 }),
      entity('podium_hall', '外摆露台', 0, 36, 113, 27, 2),
      entity('interior_market', '档口区', 77, -22, 52, 44, 10, { variant: 'canteen' })
    ],
    roads: [...road(5, false, [-133, 40], [-81, 56], [85, 56])],
    props: [props('tables', -44, 31, 7, 2, 14, 11)], dynamics: []
  }),
  buildScene('smart-campus', '07', '礼堂报告厅', 'fan-auditorium', '扇形礼堂与后台翼楼', '#a77495', {
    terrain: 'flat', tint: '#c9ddea', strata: [['舞台', 0], ['观众席', 5], ['楼座', 12]],
    entities: [
      entity('dome_hall', '扇形礼堂', -8, 7, 131, 91, 24, { variant: 'fan' }),
      entity('slab_building', '后台翼楼', 0, -54, 85, 27, 15)
    ],
    roads: [...road(6, false, [-132, 54], [-67, 72], [23, 72], [112, 46])],
    props: [props('streetLights', -84, 81, 8, 1, 23, 0)], dynamics: []
  }),
  buildScene('smart-campus', '08', '校门周界广场', 'gate-and-running-oval', '校门围墙与红色环形跑道', '#c26450', {
    terrain: 'flat', tint: '#cbd5df', strata: [['运动场', 0], ['门楼', 4], ['看台层', 9]],
    entities: [
      entity('toll_canopy', '校门闸机', -95, 52, 77, 22, 14),
      entity('athletic_track', '红色跑道', 45, -14, 181, 93, 2, { trackMeters: 400 }),
      entity('podium_hall', '运动场看台', 44, -72, 103, 19, 12)
    ],
    roads: [...road(8, true, [-174, 79], [-95, 79], [-95, -49])],
    props: [props('fence', -152, -84, 22, 1, 14, 0), props('fence', -154, -75, 1, 10, 0, 13)], dynamics: []
  }),
  buildScene('smart-campus', '09', '科创实训基地', 'drone-training-hangar', '拱顶机库与无人机试飞坪', '#629d87', {
    terrain: 'hills', tint: '#bcc8cb', strata: [['停机坪', 0], ['研发层', 5], ['控制层', 11]],
    entities: [
      entity('arch_factory', '无人机实训机库', -66, -19, 118, 70, 21),
      entity('runway_apron', '无人机起降坪', 69, 20, 111, 55, 2, { variant: 'drone' }),
      entity('point_tower', '飞行控制塔', 75, -49, 24, 22, 22)
    ],
    roads: [...road(6, true, [-149, 53], [-29, 53], [-9, 31])],
    props: [props('drones', 34, 10, 4, 2, 20, 18)], dynamics: ['beacon']
  }),
  buildScene('smart-campus', '10', '校园数据中心', 'campus-rack-cooling-plant', '机房剖面与校园冷却塔', '#527c9e', {
    mode: 'cutaway', terrain: 'flat', tint: '#d4e3dd', strata: [['机房', 0], ['配线层', 4], ['制冷层', 9]],
    entities: [
      entity('interior_datacenter', '校园机柜区', -33, -10, 132, 77, 14, { aisles: 5 }),
      entity('cooling_tower', '屋外冷却塔', 89, -26, 43, 34, 24),
      entity('substation_bay', '备用供电区', 86, 35, 49, 25, 11)
    ],
    roads: [...road(7, true, [-142, 57], [134, 57], [134, -56])],
    props: [props('fence', -123, -65, 16, 1, 16, 0)], dynamics: ['beacon']
  }),
  buildScene('transport-hub', '01', '地铁换乘站', 'stacked-metro-interchange', '地下双层交叉站台与列车', '#388994', {
    mode: 'cutaway', terrain: 'flat', tint: '#bccbd2', strata: [['下层站台', -14], ['换乘站台', -7], ['出入口', 0]],
    entities: [
      entity('interior_metro', '下层东西站台', -12, 4, 183, 48, 7, { baseY: -14 }),
      entity('rail_track_train', '下层列车', -12, 12, 163, 9, 5, { baseY: -14 }),
      entity('interior_metro', '上层南北站台', 13, -4, 140, 42, 7, { baseY: -7, rot: 1.57 }),
      entity('rail_track_train', '换乘列车', 22, -4, 122, 9, 5, { baseY: -7, rot: 1.57 }),
      entity('toll_canopy', '地铁出入口', -74, -43, 41, 19, 7)
    ],
    roads: [...road(6, false, [-146, -69], [-74, -69], [-74, -49])],
    props: [props('streetLights', -147, -78, 8, 1, 24, 0)], dynamics: ['train']
  }),
  buildScene('transport-hub', '02', '高铁候车厅', 'express-rail-vault', '弧形候车厅与多股列车', '#478dac', {
    terrain: 'flat', tint: '#e4d5c9', strata: [['站台', 0], ['候车层', 8], ['屋架', 17]],
    entities: [
      entity('station_arch_roof', '弧顶候车厅', -5, -19, 174, 73, 29),
      entity('rail_track_train', '到达股道', 0, 33, 324, 10, 5),
      entity('rail_track_train', '出发股道', 9, 54, 310, 10, 5),
      entity('rail_track_train', '越行线', -4, 76, 333, 9, 4)
    ],
    roads: [...road(9, true, [-169, -77], [-56, -65], [58, -65], [167, -80])],
    props: [props('streetLights', -143, -57, 11, 1, 28, 0)], dynamics: ['train', 'traffic']
  }),
  buildScene('transport-hub', '03', '机场航站楼', 'finger-pier-terminal', '指廊航站楼与平行跑道', '#6c9eb5', {
    terrain: 'flat', tint: '#c3cfce', strata: [['机坪', 0], ['到达', 6], ['出发', 13]],
    entities: [
      entity('airport_terminal', '指廊航站楼', -26, -14, 202, 77, 22, { gates: 5, jetBridges: 5, aircraft: 4 }),
      entity('runway_apron', '平行跑道', 0, 71, 355, 23, 1),
      entity('point_tower', '塔台', 114, -49, 21, 21, 35)
    ],
    roads: [...road(9, true, [-170, -81], [-62, -66], [75, -66], [156, -81])],
    props: [props('aircraft', -96, 28, 4, 1, 48, 0)], dynamics: ['beacon', 'traffic']
  }),
  buildScene('transport-hub', '04', '客运总站', 'sawtooth-coach-terminal', '客运站房与锯齿大巴泊位', '#ba9164', {
    terrain: 'flat', tint: '#ddd5c3', strata: [['发车', 0], ['候车', 5], ['调度', 11]],
    entities: [
      entity('podium_hall', '客运站房', -34, -31, 152, 52, 18),
      entity('toll_canopy', '锯齿发车雨棚', -31, 14, 158, 26, 7, { variant: 'sawtooth', bays: 8 }),
      entity('point_tower', '调度楼', 103, -31, 31, 33, 15)
    ],
    roads: [...road(11, true, [-144, 45], [57, 45], [105, 23], [150, 23])],
    props: [props('buses', -94, 21, 7, 1, 21, 0)], dynamics: ['traffic']
  }),
  buildScene('transport-hub', '05', '高速服务区', 'motorway-service-island', '高速分流匝道与加油雨棚', '#8b9f53', {
    terrain: 'flat', tint: '#d2d7d8', strata: [['加油区', 0], ['服务层', 4], ['运营层', 9]],
    entities: [
      entity('toll_canopy', '加油雨棚', -43, 5, 84, 37, 9, { pumps: 6 }),
      entity('podium_hall', '综合服务楼', 68, -31, 95, 40, 15)
    ],
    roads: [...road(15, true, [-182, 68], [180, 68]), ...road(8, true, [-180, 68], [-114, 33], [-70, 26], [83, 26], [157, 68])],
    props: [props('parkedTrucks', -110, -51, 5, 1, 23, 0)], dynamics: ['traffic']
  }),
  buildScene('transport-hub', '06', '城市隧道群', 'paired-mountain-portals', '山体双洞口与双向车流', '#778967', {
    terrain: 'mountain', tint: '#c9ddea', strata: [['洞口', 0], ['检修道', 6], ['通风层', 16]],
    entities: [
      entity('mountain_tunnel', '西线洞口', -40, -35, 66, 80, 39),
      entity('mountain_tunnel', '东线洞口', 39, -40, 66, 83, 43),
      entity('clean_plant', '隧道通风站', 115, -28, 39, 29, 17)
    ],
    roads: [...road(9, true, [-82, 102], [-41, 48], [-40, -41]), ...road(9, true, [84, 101], [42, 48], [39, -47])],
    props: [props('trees', -139, -69, 3, 5, 15, 18)], dynamics: ['traffic']
  }),
  buildScene('transport-hub', '07', '智慧港口码头', 'container-quay-gantries', '岸桥码头与集装箱堆场', '#b87949', {
    terrain: 'coast', tint: '#cbd5df', strata: [['码头', 0], ['吊运平台', 10], ['桥吊层', 25]],
    entities: [
      entity('port_gantry_quay', '岸桥一号', -58, 22, 72, 62, 43),
      entity('port_gantry_quay', '岸桥二号', 63, 22, 72, 62, 43),
      entity('high_bay_warehouse', '集港仓库', 89, -57, 93, 34, 20)
    ],
    roads: [...road(10, true, [-164, -19], [157, -19]).map(segment=>({...segment,quayside:true})), ...road(7, true, [-163, -77], [-163, -19])],
    props: [{...props('containers', -137, -76, 7, 3, 22, 14),variant:'yard'}, { ...props('boats', -58, 68, 2, 1, 121, 0), variant: 'container-ship' },{...props('containers',-78,-60,1,1,0,0),variant:'yard-crane'}, {...props('streetLights',-142,-38,6,1,52,0),variant:'yard-flood'}], dynamics: ['gantry-trolley', 'water-ripple'], waters: [water('sea', 0, 84, 386, 69)]
  }),
  buildScene('transport-hub', '08', '公交场站', 'bus-electric-depot', '成排充电车棚与公交调度楼', '#57a389', {
    terrain: 'flat', tint: '#bcc8cb', strata: [['站场', 0], ['操作层', 4], ['调度层', 10]],
    entities: [
      entity('toll_canopy', '北充电车棚', -44, -42, 160, 25, 8, { chargers: 10 }),
      entity('toll_canopy', '南充电车棚', -44, 16, 160, 25, 8, { chargers: 10 }),
      entity('point_tower', '公交调度楼', 96, -7, 43, 46, 18)
    ],
    roads: [...road(10, true, [-152, 50], [66, 50], [67, -69], [-145, -69])],
    props: [props('buses', -114, -38, 8, 2, 20, 56)], dynamics: ['traffic']
  }),
  buildScene('transport-hub', '09', '大型换乘停车楼', 'spiral-intermodal-garage', '外露螺旋坡道与换乘步廊', '#758fa7', {
    terrain: 'flat', tint: '#d4e3dd', strata: [['换乘广场', 0], ['泊车层', 7], ['顶层', 16]],
    entities: [
      entity('spiral_garage', '螺旋换乘车库', -30, -7, 143, 91, 27, { turns: 4 }),
      entity('toll_canopy', '换乘雨廊', 82, 18, 61, 16, 6),
      entity('rail_track_train', '接驳轨道', 0, -77, 279, 11, 5)
    ],
    roads: [...road(9, true, [-157, 68], [-80, 54], [52, 54], [86, 28])],
    props: [props('cars', -84, -16, 6, 2, 20, 23)], dynamics: ['traffic', 'train']
  }),
  buildScene('transport-hub', '10', '轨道交通车辆段', 'fan-track-maintenance', '扇形股道与检修库', '#868193', {
    terrain: 'flat', tint: '#d6d3c4', strata: [['检修地坪', 0], ['作业台', 5], ['行车层', 11]],
    entities: [
      entity('rail_depot_fan', '扇形调车股道', -47, 0, 195, 118, 5, { tracks: 7 }),
      entity('arch_factory', '检修机库', 87, -25, 81, 62, 19, { bays: 4 }),
      entity('rail_track_train', '进段列车', -129, -2, 81, 9, 5)
    ],
    roads: [...road(7, true, [-155, 78], [140, 78], [140, -59])],
    props: [props('streetLights', 139, -55, 1, 8, 0, 17)], dynamics: ['train']
  }),
  buildScene('retail-commerce', '01', '购物中心中庭', 'oval-atrium-lifts', '椭圆中庭剖面与观光梯', '#cd8b87', {
    mode: 'cutaway', terrain: 'flat', tint: '#e4d5c9', strata: [['商场首层', 0], ['环廊', 6], ['观景层', 12]],
    entities: [
      entity('interior_market', '椭圆中庭', -8, -2, 160, 101, 19, { variant: 'oval-atrium', lifts: 2 }),
      entity('glass_tower', '观光梯井', 44, -10, 12, 12, 23, { material: 'glass' })
    ],
    roads: [...road(6, false, [-119, 64], [67, 64], [107, 33])],
    props: [props('trees', -110, -48, 1, 6, 0, 17)], dynamics: []
  }),
  buildScene('retail-commerce', '02', '大型商超卖场', 'hypermarket-parking-field', '大盒子卖场与地面停车场', '#b29358', {
    terrain: 'flat', tint: '#c3cfce', strata: [['卖场', 0], ['仓储夹层', 5], ['屋面', 10]],
    entities: [
      entity('high_bay_warehouse', '大盒子商超', -45, -26, 171, 83, 14, { variant: 'retail' }),
      entity('podium_hall', '顾客入口', 6, 22, 59, 15, 7),
      entity('interior_garage', '地面停车场', 97, 26, 79, 99, 2, { variant: 'surface' })
    ],
    roads: [...road(9, true, [159, 91], [149, 12], [149, -65]), ...road(6, false, [-74, 43], [51, 43])],
    props: [props('cars', 69, -9, 5, 6, 13, 13)], dynamics: ['traffic']
  }),
  buildScene('retail-commerce', '03', '连锁旗舰店', 'glass-cube-flagship', '玻璃旗舰立方与步行街', '#639eaf', {
    terrain: 'flat', tint: '#ddd5c3', strata: [['展销层', 0], ['体验层', 7], ['发布层', 14]],
    entities: [
      entity('glass_tower', '通透旗舰店', -54, -14, 64, 64, 38, { taper: 1, variant: 'cube' }),
      entity('colonnade_hall', '沿街店铺', 62, -22, 104, 32, 12, { bays: 7 })
    ],
    roads: [...road(7, false, [-154, 35], [-64, 35], [56, 23], [151, 23])],
    props: [props('streetLights', -136, 48, 9, 1, 31, 0)], dynamics: []
  }),
  buildScene('retail-commerce', '04', '农贸智慧市场', 'market-stall-canopy', '连跨市场棚与岛式摊位', '#ba7153', {
    mode: 'cutaway', terrain: 'flat', tint: '#d2d7d8', strata: [['交易层', 0], ['巡检平台', 4], ['屋架', 8]],
    entities: [
      entity('interior_market', '农贸摊位区', -20, -2, 151, 89, 13, { variant: 'stalls', rows: 5 }),
      entity('arch_factory', '大跨市场棚', -20, -2, 163, 95, 16, { openRoof: 1 }),
      entity('podium_hall', '生鲜检验台', 95, -27, 44, 31, 9)
    ],
    roads: [...road(5, false, [-126, 55], [85, 55], [116, 31])],
    props: [props('parkedTrucks', 79, -63, 4, 1, 17, 0)], dynamics: []
  }),
  buildScene('retail-commerce', '05', '生鲜配送中心', 'produce-crossdock', '生鲜冷库与双面配送月台', '#67a584', {
    terrain: 'flat', tint: '#c9ddea', strata: [['卸货层', 0], ['分拣层', 5], ['冷藏层', 11]],
    entities: [
      entity('clean_plant', '生鲜冷库', 0, -16, 138, 79, 18),
      entity('podium_hall', '收货月台', -80, -16, 18, 78, 5),
      entity('podium_hall', '配送月台', 80, -14, 18, 73, 5),
      entity('assembly_line', '分拣产线', 6, 42, 113, 14, 5, { variant: 'sorter' })
    ],
    roads: [...road(10, true, [-127, -82], [-127, 56], [116, 56], [116, -76])],
    props: [props('parkedTrucks', -99, -46, 1, 5, 0, 16), props('parkedTrucks', 99, -43, 1, 5, 0, 15)], dynamics: ['traffic', 'conveyor']
  }),
  buildScene('retail-commerce', '06', '高端酒店大堂', 'hotel-dropoff-pool', '酒店塔楼与环形落客道', '#b7996c', {
    terrain: 'flat', tint: '#cbd5df', strata: [['迎宾', 0], ['宴会层', 8], ['客房层', 32]],
    entities: [
      entity('glass_tower', '酒店塔楼', 5, -32, 86, 52, 72),
      entity('podium_hall', '迎宾门廊', 2, 8, 75, 25, 11),
      entity('park_pavilion_bridge', '池畔吧台', 114, -1, 32, 16, 6)
    ],
    roads: [...road(8, true, [-140, 73], [-52, 57], [-38, 30], [0, 22], [42, 32], [57, 58], [0, 74], [-52, 57])],
    props: [props('cars', -95, 57, 3, 1, 16, 0)], dynamics: ['traffic', 'water-ripple'], waters: [water('pool', 107, 24, 68, 33)]
  }),
  buildScene('retail-commerce', '07', '度假村别墅群', 'beach-villa-cove', '海岸沙滩别墅与泳池', '#dcae72', {
    terrain: 'coast', tint: '#bcc8cb', strata: [['沙滩', 0], ['居住层', 4], ['阁楼', 8]],
    entities: [
      entity('pitched_villa', '海景别墅', -104, -31, 46, 31, 13, { rot: -0.21 }),
      entity('pitched_villa', '沙丘别墅', -35, -49, 49, 32, 12),
      entity('pitched_villa', '度假会所', 46, -36, 69, 40, 15),
      entity('pitched_villa', '花园别墅', 130, -17, 39, 28, 10)
    ],
    roads: [...road(5, false, [-158, -65], [-69, -81], [18, -76], [92, -60], [156, -45])],
    props: [props('trees', -134, 7, 9, 1, 30, 0)], dynamics: ['water-ripple'], waters: [water('sea', 0, 83, 391, 65), water('pool', 43, 8, 55, 22)]
  }),
  buildScene('retail-commerce', '08', '餐饮美食广场', 'parasol-food-court', '中心伞棚与环绕餐铺', '#c77848', {
    terrain: 'flat', tint: '#d4e3dd', strata: [['餐饮街', 0], ['露台', 4], ['观景层', 8]],
    entities: [
      entity('podium_hall', '中心伞棚广场', 0, 0, 80, 61, 10, { parasols: 9 }),
      entity('colonnade_hall', '北侧餐铺', 0, -55, 125, 22, 11),
      entity('colonnade_hall', '西餐廊', -78, 2, 24, 78, 10),
      entity('colonnade_hall', '东餐廊', 78, 2, 24, 78, 10)
    ],
    roads: [...road(5, false, [-125, 76], [-49, 52], [49, 52], [127, 74])],
    props: [props('tables', -28, -16, 5, 3, 14, 15)], dynamics: []
  }),
  buildScene('retail-commerce', '09', '会展中心主馆', 'wave-roof-exhibition', '波浪屋顶连续展厅', '#7d85b3', {
    terrain: 'flat', tint: '#d6d3c4', strata: [['展厅', 0], ['连廊', 7], ['屋架', 16]],
    entities: [
      entity('curved_arena', '主展厅', -73, -20, 101, 77, 28, { variant: 'wave' }),
      entity('curved_arena', '中央展厅', 18, -11, 82, 83, 22, { variant: 'wave' }),
      entity('curved_arena', '东展厅', 101, 0, 76, 67, 19, { variant: 'wave' }),
      entity('podium_hall', '检票廊', 8, 47, 176, 18, 8)
    ],
    roads: [...road(10, true, [-156, 76], [-52, 66], [83, 66], [154, 79])],
    props: [props('streetLights', -122, 56, 10, 1, 27, 0)], dynamics: ['traffic']
  }),
  buildScene('retail-commerce', '10', '影院娱乐综合体', 'faceted-led-cinema', '异形影厅与LED幕墙', '#95659c', {
    terrain: 'flat', tint: '#bccbd2', strata: [['票厅', 0], ['影厅', 6], ['放映层', 12]],
    entities: [
      entity('curved_arena', '折面影厅', -23, -13, 124, 78, 24, { variant: 'faceted' }),
      entity('glass_tower', 'LED媒体幕墙', -21, 29, 105, 8, 18, { variant: 'led' }),
      entity('dome_hall', '球幕厅', 95, -19, 53, 49, 25)
    ],
    roads: [...road(6, false, [-135, 62], [-67, 48], [61, 48], [128, 60])],
    props: [props('streetLights', -90, 58, 7, 1, 27, 0)], dynamics: ['beacon']
  }),
  buildScene('data-energy', '01', 'IDC数据中心机房', 'hot-cold-rack-aisles', '冷热通道机柜与屋顶冷机', '#5781c2', {
    mode: 'cutaway', terrain: 'flat', tint: '#c3cfce', overview:{pos:[133,104,152],target:[-13,3,0]}, strata: [['机房', 0], ['布线夹层', 4], ['冷机屋面', 10]],
    entities: [
      entity('interior_datacenter', '冷热通道机房', -25, -10, 158, 85, 10, { aisles: 8, containment: 1 }),
      entity('cooling_tower', '屋顶冷机', -70, -24, 42, 23, 7, { baseY: 10, cells: 3 }),
      entity('substation_bay', '供配电室', 101, 9, 55, 45, 13)
    ],
    roads: [...road(7, true, [-145, 55], [139, 55], [139, -49])],
    props: [props('fence', -130, -69, 17, 1, 16, 0)], dynamics: ['beacon']
  }),
  buildScene('data-energy', '02', '变电站', 'gis-switchyard', '主变绝缘子构架与GIS室', '#808ea1', {
    terrain: 'flat', tint: '#ddd5c3', strata: [['变电场', 0], ['检修平台', 4], ['构架层', 9]],
    entities: [
      entity('substation_bay', '主变构架区', -35, -9, 159, 85, 18, { transformers: 3, insulators: 18 }),
      entity('clean_plant', 'GIS配电室', 99, -19, 66, 46, 13),
      entity('pipe_rack', '高压母线廊', 30, 40, 124, 9, 8)
    ],
    roads: [...road(7, true, [-147, 65], [150, 65], [150, -66])],
    props: [props('fence', -138, -72, 21, 1, 14, 0)], dynamics: []
  }),
  buildScene('data-energy', '03', '光伏电站', 'hillside-pv-terraces', '丘陵倾角光伏梯田与逆变箱', '#567db0', {
    terrain: 'hills', tint: '#d2d7d8', strata: [['坡脚', 0], ['中部台地', 4], ['上部台地', 8]],
    entities: [
      entity('solar_array', '南坡光伏阵列', -47, 52, 202, 33, 5, { tilt: 23, rows: 3 }),
      entity('solar_array', '中坡光伏阵列', -32, 2, 221, 37, 5, { baseY: 4, tilt: 24, rows: 4 }),
      entity('solar_array', '高坡光伏阵列', -15, -50, 217, 35, 5, { baseY: 8, tilt: 27, rows: 4 }),
      entity('bess_container', '逆变箱', 128, 29, 23, 15, 5, { variant: 'inverter' })
    ],
    roads: [...road(6, true, [155, 85], [110, 50], [109, 7], [122, -50])],
    scenery:[entity('substation_bay','围栏升压站',143,-44,39,33,11,{lightning:true})],
    waters:[water('lake',-98,93,76,26)], props: [props('fence', -157, -79, 21, 1, 15, 0)], dynamics: []
  }),
  buildScene('data-energy', '04', '风电升压站', 'wind-ridge-substation', '山脊旋转风机群与升压站', '#749e9c', {
    terrain: 'hills', tint: '#c9ddea', strata: [['站场', 0], ['运维层', 8], ['塔筒平台', 24]],
    entities: [
      entity('wind_turbine', '西端风机', -122, 13, 31, 31, 61,{ridgeLift:4}),
      entity('wind_turbine', '主峰风机', -53, -47, 39, 39, 85,{ridgeLift:10}),
      entity('wind_turbine', '次峰风机', 38, -64, 34, 34, 77,{ridgeLift:8}),
      entity('wind_turbine', '东岭风机', 118, -21, 32, 32, 71,{ridgeLift:5}),
      entity('substation_bay', '升压站', 60, 51, 61, 33, 16)
    ],
    roads: road(6, true, [-161, 68], [-105, 34], [-43, 4], [55, 27], [97, 50]).map(segment=>({...segment,gravel:true})),
    props: [props('trees', -144, -82, 8, 1, 28, 0)], dynamics: ['wind-turbine']
  }),
  buildScene('data-energy', '05', '储能电站', 'battery-inverter-yard', '储能箱阵列与变流器', '#7e9d69', {
    terrain: 'flat', tint: '#cbd5df', strata: [['设备地坪', 0], ['箱顶', 3], ['配电层', 7]],
    entities: [
      entity('bess_container', '西储能阵列', -72, -5, 93, 82, 5, { rows: 4, columns: 3 }),
      entity('bess_container', '东储能阵列', 32, -5, 87, 82, 5, { rows: 4, columns: 3 }),
      entity('substation_bay', '变流配电区', 120, 0, 43, 58, 12)
    ],
    roads: [...road(7, true, [-152, 57], [151, 57]), ...road(6, false, [-20, 57], [-20, -67])],
    props: [props('fence', -138, -68, 20, 1, 15, 0)], dynamics: ['beacon']
  }),
  buildScene('data-energy', '06', '智慧水厂', 'potable-filter-gallery', '矩形滤池阵列与清水池', '#4b9ab2', {
    terrain: 'flat', tint: '#bcc8cb', strata: [['滤池区', 0], ['操作平台', 3], ['泵房层', 7]],
    entities: [
      entity('filter_basin', '滤池阵列', -66, -13, 117, 83, 7, { cells: 8 }),
      entity('filter_basin', '清水池', 65, -15, 89, 61, 6, { cells: 2 }),
      entity('clean_plant', '供水泵房', 83, 42, 57, 32, 12)
    ],
    roads: [...road(7, true, [-149, 53], [32, 53], [32, 71], [140, 71])],
    props: [props('streetLights', -127, 40, 6, 1, 22, 0)], dynamics: ['water-ripple'], waters: [water('pool', -66, -13, 107, 73), water('pool', 65, -15, 79, 51)]
  }),
  buildScene('data-energy', '07', '污水处理厂', 'clarifier-aeration-works', '双圆沉淀池与矩形曝气池', '#409f9d', {
    terrain: 'flat', tint: '#d4e3dd', strata: [['水处理区', 0], ['刮泥桥', 3], ['操作层', 6]],
    entities: [
      entity('circular_clarifier', '一号沉淀池', -109, -10, 68, 68, 8),
      entity('circular_clarifier', '二号沉淀池', -33, 15, 62, 62, 8),
      entity('aeration_basin', '曝气池', 70, -15, 105, 64, 7, { cells: 4 }),
      entity('clean_plant', '鼓风机房', 101, 47, 51, 26, 11)
    ],
    roads: [...road(6, true, [-154, 65], [146, 65], [146, -61])],
    props: [props('fence', -147, -66, 21, 1, 14, 0)], dynamics: ['sludge-bridge', 'aeration', 'water-ripple'], waters: [water('pool', -109, -10, 61, 61), water('pool', -33, 15, 55, 55)]
  }),
  buildScene('data-energy', '08', '供热换热站', 'heat-exchanger-pipe-gallery', '架空热管廊与换热器烟囱', '#bd7651', {
    terrain: 'flat', tint: '#d6d3c4', strata: [['热源站', 0], ['检修桥', 5], ['烟气层', 13]],
    entities: [
      entity('pipe_rack', '高架热管廊', -43, 22, 183, 17, 11),
      entity('tank_farm', '换热器列阵', -44, -24, 99, 42, 16, { variant: 'exchanger' }),
      entity('arch_factory', '换热泵房', 72, -17, 78, 52, 18),
      entity('blast_furnace', '热源烟囱', 125, -48, 13, 13, 48, { variant: 'chimney' })
    ],
    roads: [...road(8, true, [-147, 54], [151, 54], [151, -70])],
    props: [props('parkedTrucks', -119, -58, 3, 1, 19, 0)], dynamics: ['beacon']
  }),
  buildScene('data-energy', '09', '燃气调压站', 'spherical-gas-regulator', '球罐与调压撬管汇', '#a49765', {
    terrain: 'flat', tint: '#bccbd2', strata: [['调压区', 0], ['阀台', 4], ['巡检层', 11]],
    entities: [
      entity('sphere_tank', '西储气球罐', -82, -17, 48, 48, 27),
      entity('sphere_tank', '东储气球罐', -23, 7, 43, 43, 24),
      entity('substation_bay', '燃气调压撬', 77, -22, 66, 36, 10, { variant: 'regulator' }),
      entity('pipe_rack', '调压管汇', 32, 27, 87, 10, 6)
    ],
    roads: [...road(7, true, [-141, 59], [129, 59], [129, -64])],
    props: [props('fence', -127, -67, 19, 1, 14, 0)], dynamics: ['beacon']
  }),
  buildScene('data-energy', '10', '综合能源微电网', 'hybrid-microgrid', '光伏风机储能与负荷楼', '#719b4a', {
    terrain: 'hills', tint: '#e4d5c9', strata: [['微网场坪', 0], ['能源监控', 5], ['风机检修', 18]],
    entities: [
      entity('solar_array', '光伏区', -82, 8, 106, 61, 6, { tilt: 20 }),
      entity('wind_turbine', '山顶风机', 11, -58, 33, 33, 64),
      entity('bess_container', '储能舱', 56, 24, 75, 32, 6, { rows: 2 }),
      entity('slab_building', '负荷楼', 127, -35, 46, 42, 23)
    ],
    roads: [...road(7, true, [-149, 62], [114, 62], [157, 29])],
    props: [props('streetLights', -124, 71, 10, 1, 27, 0)], dynamics: ['wind-turbine', 'beacon']
  }),
  buildScene('residential-community', '01', '高层住宅小区', 'garden-court-highrises', '围合高层与中心花园', '#759770', {
    terrain: 'flat', tint: '#ddd5c3', strata: [['社区广场', 0], ['住宅层', 9], ['高区', 36]],
    entities: [
      entity('point_tower', '西北住宅', -77, -46, 42, 37, 64),
      entity('point_tower', '东北住宅', 75, -46, 43, 39, 70),
      entity('point_tower', '西南住宅', -86, 33, 36, 34, 52),
      entity('point_tower', '东南住宅', 86, 33, 36, 34, 55),
      entity('fountain_plaza', '景观广场', 0, -2, 75, 54, 3)
    ],
    roads: [...road(7, true, [-153, 78], [123, 78], [135, -74]), ...road(4, false, [0, 78], [0, 30])],
    props: [props('trees', -27, -26, 4, 1, 18, 0)], dynamics: ['water-ripple'], waters: [water('pool', 0, -2, 22, 14)]
  }),
  buildScene('residential-community', '02', '独栋别墅区', 'winding-villa-lake', '曲路串联独栋与湖湾', '#9dad6d', {
    terrain: 'hills', tint: '#d2d7d8', strata: [['庭院', 0], ['起居', 4], ['坡顶', 8]],
    entities: [
      entity('pitched_villa', '湖畔一号', -93, -32, 46, 34, 13, { rot: -0.3 }),
      entity('pitched_villa', '林间二号', -26, -54, 41, 32, 11, { rot: 0.19 }),
      entity('pitched_villa', '坡上三号', 60, -47, 47, 31, 14),
      entity('pitched_villa', '南岸四号', -105, 48, 40, 30, 11)
    ],
    roads: [...road(6, true, [-155, 8], [-108, 1], [-73, 12], [-39, -9], [12, -14], [78, -16], [138, -1])],
    props: [props('trees', 84, -74, 4, 3, 19, 14)], dynamics: ['water-ripple'], waters: [water('lake', 58, 47, 138, 72)]
  }),
  buildScene('residential-community', '03', '老旧小区改造', 'retrofit-lift-slabs', '六层旧板楼与外挂电梯', '#b58f72', {
    terrain: 'flat', tint: '#c9ddea', strata: [['首层', 0], ['三层', 6], ['六层', 15]],
    entities: [
      entity('slab_building', '北排旧住宅', -12, -41, 163, 24, 18, { storeys: 6 }),
      entity('slab_building', '南排旧住宅', -12, 27, 163, 24, 18, { storeys: 6 }),
      entity('glass_tower', '北楼加装电梯', -51, -24, 10, 10, 20, { variant: 'lift' }),
      entity('glass_tower', '南楼加装电梯', 41, 44, 10, 10, 20, { variant: 'lift' })
    ],
    roads: [...road(5, false, [-133, -3], [111, -3], [111, 67])],
    props: [props('cars', -94, 71, 9, 1, 20, 0)], dynamics: []
  }),
  buildScene('residential-community', '04', '人才公寓', 'paired-apartment-points', '独立点式公寓双塔与共享会所', '#688baa', {
    terrain: 'flat', tint: '#cbd5df', strata: [['接待', 0], ['公寓层', 12], ['空中层', 41]],
    entities: [
      entity('point_tower', '北公寓塔', -50, -30, 45, 43, 68),
      entity('point_tower', '南公寓塔', 51, 24, 43, 40, 61),
      entity('podium_hall', '共享会所', -55, 43, 61, 27, 10)
    ],
    roads: [...road(6, true, [-147, 77], [-48, 66], [7, 47], [11, -45], [105, -67])],
    props: [props('trees', 88, -49, 3, 4, 15, 16)], dynamics: ['beacon']
  }),
  buildScene('residential-community', '05', '社区党群服务中心', 'civic-pitched-square', '坡顶党群中心与邻里广场', '#ae735d', {
    terrain: 'flat', tint: '#bcc8cb', strata: [['服务层', 0], ['活动层', 4], ['阅读层', 8]],
    entities: [
      entity('pitched_villa', '党群服务中心', 0, -27, 106, 58, 15),
      entity('colonnade_hall', '邻里活动廊', -90, 16, 30, 53, 8),
      entity('podium_hall', '邻里广场', 14, 44, 96, 39, 2)
    ],
    roads: [...road(5, false, [-143, 66], [-46, 66], [11, 70], [133, 60])],
    props: [props('trees', 85, -44, 3, 5, 16, 17)], dynamics: []
  }),
  buildScene('residential-community', '06', '地下人防工程', 'civil-defense-bunker', '地下防护单元与双重防护门', '#858f86', {
    mode: 'cutaway', terrain: 'flat', tint: '#d4e3dd', strata: [['地下掩蔽层', -8], ['通风夹层', -4], ['入口层', 0]],
    entities: [
      entity('interior_garage', '地下人防掩蔽室', -23, -9, 150, 77, 8, { baseY: -8, variant: 'shelter', blastDoors: 2 }),
      entity('pipe_rack', '滤毒通风廊', 36, -9, 60, 13, 4, { baseY: -4 }),
      entity('toll_canopy', '人防防护入口', 80, 14, 46, 23, 7, { variant: 'blast-door' })
    ],
    roads: [...road(5, false, [150, 68], [110, 44], [88, 25])],
    props: [props('fence', 115, -59, 1, 6, 0, 12)], dynamics: []
  }),
  buildScene('residential-community', '07', '社区物业中控室', 'property-control-room', '物业中控大屏与值班席', '#5c7b94', {
    mode: 'cutaway', terrain: 'flat', tint: '#d6d3c4', strata: [['值班层', 0], ['调度夹层', 3], ['配线层', 6]],
    entities: [
      entity('interior_command', '物业中控室', -20, -8, 104, 64, 10, { screens: 9, desks: 6 }),
      entity('interior_datacenter', '弱电机房', 62, -19, 44, 35, 8, { aisles: 2 }),
      entity('interior_office', '交接班室', 56, 26, 43, 25, 7, { variant: 'meeting' })
    ],
    roads: [...road(4, false, [-92, 47], [92, 47])],
    props: [props('trees', -86, -47, 1, 5, 0, 16)], dynamics: ['beacon']
  }),
  buildScene('residential-community', '08', '智慧养老驿站', 'senior-garden-courtyard', '低层养老院落与康复花园', '#9fae80', {
    terrain: 'flat', tint: '#bccbd2', strata: [['花园', 0], ['活动层', 3], ['照护层', 6]],
    entities: [
      entity('u_courtyard_building', '养老照护院', -12, -16, 121, 86, 11),
      entity('park_pavilion_bridge', '康复花廊', 15, 38, 88, 19, 5),
      entity('pitched_villa', '康复驿站', 104, 6, 47, 32, 9)
    ],
    roads: [...road(4, false, [-113, 55], [-53, 69], [52, 65], [103, 38])],
    props: [props('trees', -49, -14, 4, 2, 21, 13)], dynamics: []
  }),
  buildScene('residential-community', '09', '社区商业街', 'arcaded-neighborhood-street', '骑楼店铺夹出的社区商业街', '#bc946b', {
    terrain: 'flat', tint: '#e4d5c9', strata: [['骑楼街面', 0], ['商住层', 5], ['住宅层', 9]],
    entities: [
      entity('colonnade_hall', '北侧连续骑楼', -17, -29, 204, 30, 15, { bays: 10 }),
      entity('colonnade_hall', '南侧错位骑楼', 16, 30, 184, 29, 12, { bays: 9 }),
      entity('pitched_villa', '街口转角铺', 126, -18, 39, 30, 11)
    ],
    roads: [...road(6, false, [-163, -2], [-46, -2], [72, 2], [164, 2])],
    props: [props('streetLights', -131, 9, 11, 1, 25, 0)], dynamics: []
  }),
  buildScene('residential-community', '10', '滨水居住区', 'riverbank-step-housing', '滨河跌落住宅与岸线步道', '#71a29c', {
    terrain: 'river', tint: '#c3cfce', strata: [['滨水平台', 0], ['中层台地', 7], ['上层住宅', 18]],
    entities: [
      entity('slab_building', '后排高层', -16, -61, 177, 31, 42),
      entity('slab_building', '中排住宅', -33, -23, 152, 30, 27),
      entity('slab_building', '前排临水住宅', -54, 12, 126, 25, 14),
      entity('park_pavilion_bridge', '岸线观景廊', 68, 33, 81, 12, 5)
    ],
    roads: [...road(5, false, [-158, 32], [-63, 36], [27, 32], [122, 43])],
    props: [props('trees', -132, -83, 11, 1, 26, 0)], dynamics: ['water-ripple'], waters: [water('river', 0, 81, 389, 63)]
  }),
  buildScene('gov-public', '01', '政务服务大厅', 'service-hall-forecourt', '方正政务大厅与前广场', '#7496ad', {
    terrain: 'flat', tint: '#d2d7d8', strata: [['服务大厅', 0], ['办事层', 6], ['后台', 12]],
    entities: [
      entity('podium_hall', '方正政务大厅', 0, -26, 123, 79, 18),
      entity('podium_hall', '市民前广场', 0, 48, 151, 45, 2),
      entity('colonnade_hall', '咨询廊', -112, 11, 37, 51, 9)
    ],
    roads: [...road(8, true, [-156, 86], [155, 86]), ...road(5, false, [0, 79], [0, 20])],
    props: [props('trees', -64, 59, 8, 1, 18, 0)], dynamics: []
  }),
  buildScene('gov-public', '02', '智慧法院', 'courthouse-grand-stair', '法院柱廊与层叠大台阶', '#9f947d', {
    terrain: 'flat', tint: '#c9ddea', strata: [['前庭', 0], ['审判层', 5], ['合议层', 12]],
    entities: [
      entity('colonnade_hall', '审判主楼', 0, -29, 133, 59, 24, { columns: 10 }),
      entity('podium_hall', '大台阶', 0, 20, 103, 35, 5, { variant: 'stairs' }),
      entity('slab_building', '档案楼', 112, -30, 45, 43, 16)
    ],
    roads: [...road(6, false, [-139, 60], [-52, 60], [0, 44], [58, 60], [137, 60])],
    props: [props('streetLights', -107, 47, 2, 1, 214, 0)], dynamics: []
  }),
  buildScene('gov-public', '03', '应急指挥中心', 'emergency-roof-command', '应急指挥楼天线与停机坪', '#647e91', {
    terrain: 'flat', tint: '#cbd5df', strata: [['应急大厅', 0], ['调度层', 9], ['飞行平台', 21]],
    entities: [
      entity('interior_command', '应急指挥楼', -13, -8, 129, 77, 21, { screens: 18 }),
      entity('runway_apron', '屋顶直升机坪', 15, -5, 48, 42, 2, { baseY: 21, variant: 'helipad' }),
      entity('flare_tower', '通讯天线', -60, -24, 10, 10, 25, { baseY: 21, variant: 'antenna' })
    ],
    roads: [...road(8, true, [-132, 54], [111, 54], [111, -62])],
    props: [props('cars', -119, -35, 2, 4, 15, 18)], dynamics: ['beacon']
  }),
  buildScene('gov-public', '04', '博物馆展厅', 'interlocking-museum-galleries', '穿插展馆与剖开展厅', '#b28b70', {
    mode: 'cutaway', terrain: 'flat', tint: '#bcc8cb', strata: [['展厅', 0], ['展廊', 6], ['专题层', 12]],
    entities: [
      entity('podium_hall', '历史展厅', -38, -6, 109, 72, 15, { openRoof: 1 }),
      entity('interior_market', '专题展厅', 43, -8, 86, 54, 16, { rot: 0.34, variant: 'gallery' }),
      entity('glass_tower', '采光连廊', -8, 26, 76, 14, 9, { material: 'glass' })
    ],
    roads: [...road(5, false, [-138, 58], [-43, 58], [45, 45], [106, 56])],
    props: [props('trees', -112, -61, 8, 1, 28, 0)], dynamics: []
  }),
  buildScene('gov-public', '05', '美术馆', 'white-shell-art-gallery', '白色曲面展壳与雕塑庭院', '#a0a5bb', {
    terrain: 'flat', tint: '#d4e3dd', strata: [['展场', 0], ['展廊', 5], ['典藏层', 11]],
    entities: [
      entity('curved_arena', '曲面白色主馆', -35, -11, 136, 73, 26, { color: '#faf8f3', variant: 'shell' }),
      entity('dome_hall', '小型白色展厅', 82, -30, 60, 53, 17, { color: '#eeeae5' }),
      entity('podium_hall', '雕塑庭院', 53, 40, 80, 33, 2)
    ],
    roads: [...road(5, false, [-145, 38], [-66, 59], [29, 60], [125, 43])],
    props: [props('trees', -112, -71, 10, 1, 24, 0)], dynamics: []
  }),
  buildScene('gov-public', '06', '城市公园广场', 'urban-lake-pavilion', '公园湖心亭与跨水小桥', '#739a61', {
    terrain: 'hills', tint: '#d6d3c4', strata: [['湖岸', 0], ['桥面', 3], ['亭阁', 7]],
    entities: [
      entity('park_pavilion_bridge', '湖心亭桥', -6, 4, 113, 16, 11),
      entity('pitched_villa', '游园服务舍', -111, -32, 43, 30, 10),
      entity('podium_hall', '湖岸活动广场', 98, 28, 48, 35, 3)
    ],
    roads: [...road(4, false, [-153, 58], [-88, 39], [-67, 5], [54, 5], [87, 25], [148, 41])],
    props: [props('trees', -141, -72, 12, 2, 24, 14)], dynamics: ['water-ripple'], waters: [water('lake', -2, 0, 146, 83)]
  }),
  buildScene('gov-public', '07', '体育场馆', 'elliptical-stadium-bowl', '碗状看台与绿茵田径场', '#6c98a5', {
    terrain: 'flat', tint: '#bccbd2', overview: { pos: [191, 198, 206], target: [3, 13, 0] }, strata: [['草坪', 0], ['下看台', 7], ['上看台', 18]],
    entities: [
      entity('stadium_bowl', '椭圆体育场', 0, 0, 204, 116, 27),
      entity('athletic_track', '场内跑道草坪', 0, 0, 151, 75, 2),
      entity('podium_hall', '运动员入口', 122, -9, 36, 31, 10,{material:'glass'})
    ],
    roads: [...road(9, true, [-161, 39], [-105, 78], [96, 78], [158, 35])],
    props: [props('streetLights', -137, -70, 10, 1, 30, 0),props('trees',-126,-61,15,1,18,0),props('trees',-90,65,10,1,20,0)], dynamics: []
  }),
  buildScene('gov-public', '08', '消防救援站', 'fire-drill-tower', '消防训练塔与红色救援车库', '#b55b4d', {
    terrain: 'flat', tint: '#e4d5c9', strata: [['出勤场', 0], ['训练层', 7], ['高空救援层', 20]],
    entities: [
      entity('point_tower', '消防训练塔', -86, -27, 27, 27, 39, { drillWindows: 6 }),
      entity('interior_garage', '消防车库', 24, -28, 108, 53, 13, { bays: 5 }),
      entity('podium_hall', '训练场', -2, 41, 123, 37, 2)
    ],
    roads: [...road(10, true, [-142, 77], [93, 77], [93, 7], [33, 7])],
    props: [props('fireTrucks', -15, 8, 4, 1, 23, 0)], dynamics: ['beacon', 'traffic']
  }),
  buildScene('gov-public', '09', '智慧粮库', 'grain-silo-cluster', '圆筒粮仓群与平房仓', '#bcaa75', {
    terrain: 'flat', tint: '#c3cfce', strata: [['仓储区', 0], ['输粮桥', 8], ['仓顶', 23]],
    entities: [
      entity('grain_silo', '圆筒粮仓群', -56, -19, 115, 77, 30, { rows: 2, columns: 4 }),
      entity('arch_factory', '平房粮仓', 81, -28, 85, 48, 15),
      entity('assembly_line', '输粮廊', 15, 31, 121, 10, 10, { variant: 'grain' })
    ],
    roads: [...road(8, true, [-145, 63], [144, 63], [144, -70])],
    props: [props('parkedTrucks', -111, 44, 5, 1, 22, 0)], dynamics: ['conveyor']
  }),
  buildScene('gov-public', '10', '水利枢纽泵站', 'sluice-river-pumpworks', '河道闸坝与岸边泵房', '#478b9c', {
    terrain: 'mountain', hydrology: 'impounded', tint: '#c5c8bc',
    overview: { fit: true, pos: [-228, 161, 97], target: [-30, 12, -2] }, strata: [['闸区', 0], ['启闭平台', 6], ['控制层', 13]],
    entities: [
      entity('filter_basin', '横河闸坝', 0, 0, 42, 127, 32, { variant: 'sluice', gates: 5 }),
      entity('clean_plant', '岸边泵房', -63, -75, 94, 35, 16,{variant:'turbine-hall'}),
      entity('pipe_rack', '输水管廊', -69, 66, 97, 11, 7,{variant:'penstocks'})
    ],
    scenery:[entity('substation_bay','左岸升压站',-109,86,42,22,7.5,{baseY:17,benchShoulder:6}),entity('clean_plant','升压控制楼',-64,85,30,17,9,{baseY:17,benchShoulder:6})],
    roads: gradedRoad(4.5,[-143,91,17],[-132,96,17],[-117,99,17],[-99,100,17],[-81,99,17],[-64,96,17],[-46,91,16],[-32,84,12],[-22,76,6],[-17,68,0]),
    props: [], dynamics: ['water-ripple'],
    waters: [{...water('river',103.5,0,193,122),level:21.9,reach:'reservoir'},{...water('river',-96.5,0,207,100),level:0.035,reach:'tailwater'}]
  }),
  buildScene('smart-agri', '01', '智能化养猪场', 'pig-barn-silo-lagoon', '负压猪舍阵列与锥底料塔群', '#ab7657', {
    terrain: 'flat', tint: '#e2cec0', strata: [['猪栏与消毒区', 0], ['通风设备层', 4], ['料塔检修层', 14]],
    entities: [
      entity('pig_barn', '负压猪舍阵列', -62, -22, 148, 100, 9, { barns: 4, fans: 6, curtain: true, pens: 12, cutaway: true }),
      entity('feed_silo', '锥底料塔与送料管', 42, -24, 38, 76, 22, { vessels: 4, feedPipes: true }),
      entity('disinfection_gate', '车辆人员消毒通道', -108, 81, 24, 14, 7),
      entity('manure_lagoon', '粪污处理氧化塘', 120, -32, 72, 68, 2)
    ],
    roads: [...road(8, true, [-108, 108], [-108, 52], [74, 52], [74, -76])],
      waters: [{...water('lake', 120, -32, 64, 60),carveOnly:true}], props: [props('streetLights', -85, 59, 6, 1, 27, 0),props('trees',-133,60,3,1,12,0)],
    dynamics: ['barn-fan', 'traffic', 'water-ripple']
  }),
  buildScene('smart-agri', '02', '河蟹生态养殖塘', 'crab-pond-aerator-net', '网格蟹塘增氧机与防逃围网', '#418b78', {
    angle: [22, 47],
    terrain: 'flat', tint: '#c8dfd1', strata: [['塘面', 0], ['围网巡检层', 2], ['管理层', 5]],
    entities: [
      entity('crab_pond_grid', '生态蟹塘土堤与水草', -28, -10, 208, 126, 2, { rows: 2, columns: 3, aquaticGrass: true }),
      entity('paddle_aerator', '西塘叶轮增氧机', -96, -42, 12, 8, 3, { paddles: 2 }),
      entity('paddle_aerator', '东塘叶轮增氧机', 42, 22, 12, 8, 3, { paddles: 2 }),
      entity('escape_fence', '塘口防逃围网', -28, -10, 212, 130, 3),
      entity('water_buoy', '水质监测浮标', -42, 23, 5, 5, 4),
      entity('pitched_villa', '塘边管理房', 123, 28, 40, 30, 9,{farmhouse:true})
    ],
    roads: [
      ...road(5.6, false, [189, 97], [91, 73], [91, -82], [-142, -82], [-142, 63], [91, 63]),
      ...road(5, false, [91, 28], [104, 28]),
    ].map(segment => ({ ...segment, farmTrack: true })),
    waters: [{...water('lake', -28, -10, 204, 122),carveOnly:true}], props: [props('boats', 21, -46, 2, 1, 15, 0)],
    dynamics: ['paddle-aerator', 'water-ripple', 'pond-inspection', 'mitten-crab']
  }),
  buildScene('smart-agri', '03', '奶牛牧场', 'dairy-rotary-parlor', '散栏牛舍与转盘挤奶厅', '#b5a16a', {
    terrain: 'flat', tint: '#e2d8b9', strata: [['散栏饲养区', 0], ['挤奶设备层', 5], ['精料塔顶层', 15]],
    entities: [
      entity('free_stall_barn', '开放通风散栏牛舍', -65, -29, 132, 63, 12, { rows: 3, fans: 6 }),
      entity('rotary_parlor', '转盘挤奶厅', 72, -30, 60, 60, 11, { stalls: 24 }),
      entity('silage_bunker', '长条青贮窖', -62, 56, 143, 25, 4, { bays: 3 }),
      entity('feed_silo', '精料塔', 123, 41, 23, 42, 21, { vessels: 2 })
    ],
    roads: [...road(9, true, [-163, 22], [105, 22], [105, 81])],
    props: [props('parkedTrucks', -106, 34, 3, 1, 35, 0)], dynamics: ['barn-fan', 'traffic']
  }),
  buildScene('smart-agri', '04', '蛋鸡舍', 'layer-tunnel-coop', '多层鸡舍隧道风机与集蛋连廊', '#cb994b', {
    terrain: 'flat', tint: '#e8ddc3', strata: [['集蛋区', 0], ['叠层鸡笼', 5], ['上层风机', 10]],
    entities: [
      entity('layer_house', '北侧叠层鸡舍', -24, -42, 158, 42, 15, { tiers: 4, fans: 8 }),
      entity('layer_house', '南侧叠层鸡舍', -24, 32, 158, 42, 15, { tiers: 4, fans: 8 }),
      entity('assembly_line', '中央集蛋输送产线', -22, -5, 176, 10, 6, { variant: 'egg' }),
      entity('feed_silo', '鸡舍饲料塔群', 102, -8, 35, 85, 20, { vessels: 5 })
    ],
    roads: [...road(7, true, [-149, -80], [-120, -80], [-120, 75], [132, 75])],
    props: [props('streetLights', -92, 69, 8, 1, 28, 0)], dynamics: ['barn-fan', 'conveyor', 'traffic']
  }),
  buildScene('smart-agri', '05', '智能温室大棚', 'venlo-glass-greenhouse', 'Venlo连栋玻璃温室与天窗', '#69aa94', {
    terrain: 'flat', tint: '#c5e3dc', strata: [['栽培床', 0], ['水肥设备层', 3], ['天窗检修层', 8]],
    entities: [
      entity('venlo_greenhouse', '连栋玻璃温室', 27, -10, 178, 109, 13, { spans: 8, roofVents: true, shadeNet: true }),
      entity('clean_plant', '水肥一体化控制房', -111, -33, 51, 36, 8),
      entity('tank_farm', '水肥营养液储罐', -108, 27, 39, 34, 10, { vessels: 4 })
    ],
    roads: [...road(7, true, [-151, 85], [-73, 61], [-73, -74]), ...road(6, false, [-73, 61], [133, 61])],
    props: [props('trees', -40, 78, 9, 1, 19, 0)], dynamics: ['barn-fan', 'traffic']
  }),
  buildScene('smart-agri', '06', '工厂化循环水养殖', 'ras-circular-tanks', '剖切循环水养殖桶阵列', '#469ba8', {
    mode: 'cutaway', terrain: 'flat', tint: '#c6dde3', strata: [['养殖桶底层', 0], ['池边操作层', 3], ['水处理平台', 6]],
    entities: [
      entity('ras_tank_hall', '循环水养殖与微滤车间', -33, 8, 174, 103, 12, { rows: 3, columns: 4, tankMaterial: 'fiberglass', biofilter: true, drumFilter: true }),
      entity('clean_plant', '制氧与温控机房', 102, -21, 61, 41, 9)
    ],
    roads: [...road(6, false, [164, 79], [71, 79], [71, 12], [139, 12])],
    props: [props('streetLights', 85, 19, 3, 1, 22, 0)], dynamics: ['aeration', 'water-ripple']
  }),
  buildScene('smart-agri', '07', '渔光互补', 'aquavoltaic-pond-array', '水面架空光伏阵列与鱼塘', '#4d819e', {
    terrain: 'river', tint: '#b8d3dd', strata: [['鱼塘水面', 0], ['巡检栈桥', 3], ['光伏板架', 6]],
    entities: [
      entity('fishery_pv', '架空光伏方阵与巡检栈桥', -42, -19, 182, 76, 9, { rows: 4, columns: 10, walkway: true }),
      entity('substation_bay', '岸上升压配电站', 121, 17, 61, 47, 16, { transformers: 2 }),
      entity('water_buoy', '水质传感器浮标', 49, 43, 5, 5, 4),
      entity('paddle_aerator', '鱼塘叶轮增氧机', -72, 47, 14, 8, 3)
    ],
    waters: [water('lake', -40, -1, 230, 135)], roads: [...road(7, false, [175, 86], [83, 86], [83, -80])],
    props: [props('boats', -135, 31, 1, 2, 0, 19)], dynamics: ['water-ripple', 'paddle-aerator']
  }),
  buildScene('smart-agri', '08', '茶园', 'terraced-tea-plantation', '丘陵梯田茶垄与制茶工坊', '#658245', {
    terrain: 'hills', tint: '#daccb3', strata: [['山脚采茶区', 0], ['半山茶垄', 5], ['观景台', 12]],
    entities: [
      entity('tea_terrace', '阶梯茶垄', -44, -14, 170, 103, 17, { terraces: 6, curvedRows: true, rot: -0.16 }),
      entity('pitched_villa', '坡顶制茶工坊与观景台', 92, -41, 57, 37, 11, { baseY: 4, deck: true }),
      entity('water_buoy', '山坡微气象监测站', 72, 34, 5, 5, 7, { variant: 'weather' })
    ],
    roads: [...road(6, true, [-154, 81], [-70, 71], [-9, 83], [55, 61], [112, 48], [127, -21])],
    props: [props('trees', 83, -81, 5, 1, 13, 0)], dynamics: ['traffic']
  }),
  buildScene('smart-agri', '09', '果园', 'hillside-orchard-packhouse', '山坡网格果园与分拣冷库', '#91a44b', {
    terrain: 'hills', tint: '#ded4b1', strata: [['滴灌层', 0], ['树冠层', 4], ['冷库设备层', 9]],
    entities: [
      entity('orchard_grid', '坡地果树与滴灌管线', 52, -16, 153, 126, 8, { rows: 8, columns: 10, dripLines: true }),
      entity('clean_plant', '分拣产线与冷链保鲜中心', -98, 11, 79, 56, 14, { variant: 'packhouse' }),
      entity('disinfection_gate', '果园入口卡口', -44, 84, 17, 13, 6)
    ],
    roads: [...road(8, true, [-44, 109], [-44, 55], [-44, -77]), ...road(6, false, [-44, 55], [140, 55])],
    props: [props('parkedTrucks', -121, 48, 3, 1, 20, 0)], dynamics: ['conveyor', 'traffic']
  }),
  buildScene('smart-agri', '10', '粮食烘干中心', 'grain-drying-steel-silos', '粮食烘干塔钢板仓与输送廊', '#c58847', {
    terrain: 'flat', tint: '#d6d3c6', strata: [['过磅卸粮区', 0], ['封闭输送层', 12], ['烘干塔顶', 30]],
    entities: [
      entity('grain_dryer_tower', '粮食烘干塔组与热风炉', -88, -35, 60, 61, 43, { towers: 3, hotAirFurnace: true }),
      entity('grain_silo', '镀锌波纹钢板仓群', 75, -35, 89, 65, 29, { rows: 2, columns: 3, corrugated: true }),
      entity('assembly_line', '封闭输粮带廊', -14, -35, 90, 9, 6, { baseY: 10, variant: 'grain', enclosed: true }),
      entity('disinfection_gate', '进出粮地磅通道', -114, 66, 22, 14, 7, { variant: 'weighbridge' })
    ],
    roads: [...road(10, true, [-167, 66], [-114, 66], [-61, 66], [-61, 17], [135, 17])],
    props: [props('parkedTrucks', 6, 31, 5, 1, 23, 0)], dynamics: ['conveyor', 'traffic', 'beacon']
  }),
  buildScene('smart-construction', '01', '高层主体施工工地', 'highrise-construction-site', '塔吊吊笼与外脚手架主体施工', '#ea580c', {
    strata: [['施工地面', 0], ['作业平台', 4], ['高空吊装', 9]],
    entities: [
      entity('scaffold_building', '主体脚手架', -26, -23, 90, 61, 76, { floors: 8 }),
      entity('tower_crane', '塔吊作业区', -86, -15, 16, 16, 112),
      entity('tower_crane', '塔吊作业区', 40, -40, 18, 18, 99, { reverse: true }),
      entity('site_gate_wash', '实名制洗车通道', -43, 37, 62, 39, 17),
      entity('rebar_material_yard', '钢筋加工棚', 72, 16, 72, 51, 20)
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 99, 6, 1, 49, 0)]
  }),
  buildScene('smart-construction', '02', '深基坑支护作业区', 'deep-foundation-pit', '阶梯深基坑内支撑与临边护栏', '#ea580c', {
    strata: [['基坑底部', -6], ['支撑层', -3], ['临边防护', 0]],
    entities: [
      entity('deep_excavation_pit', '基坑支护区', -29, 0, 136, 104, 10, { baseY: -6 }),
      entity('tower_crane', '塔吊作业区', -72, -68, 16, 16, 66),
      entity('rebar_material_yard', '钢筋加工棚', 85, -32, 68, 47, 17),
      entity('site_gate_wash', '实名制洗车通道', 81, 30, 60, 40, 15)
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 99, 6, 1, 49, 0)]
  }),
  buildScene('smart-construction', '03', '工地实名制出入口', 'construction-gate-wash', '门禁闸机洗车槽与围挡', '#ea580c', {
    strata: [['施工地面', 0], ['作业平台', 4], ['高空吊装', 9]],
    entities: [
      entity('site_gate_wash', '实名制洗车通道', 4, 23, 114, 72, 34),
      entity('scaffold_building', '主体脚手架', -55, -43, 65, 42, 30, { floors: 3 }),
      entity('rebar_material_yard', '钢筋加工棚', 41, -43, 79, 41, 18)
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 99, 6, 1, 49, 0)]
  }),
  buildScene('smart-construction', '04', '钢筋加工与物料场', 'rebar-staging-yard', '露天钢筋加工棚与堆料塔吊', '#ea580c', {
    strata: [['施工地面', 0], ['作业平台', 4], ['高空吊装', 9]],
    entities: [
      entity('rebar_material_yard', '钢筋加工棚', -13, 12, 123, 84, 33),
      entity('tower_crane', '塔吊作业区', -84, 9, 14, 14, 65),
      entity('clean_plant', '项目办公楼', 63, -54, 69, 32, 15)
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 99, 6, 1, 49, 0)]
  }),
  buildScene('smart-construction', '05', '钢结构厂房吊装工地', 'steel-frame-erection', '大跨厂房吊装与双塔吊协同', '#ea580c', {
    strata: [['施工地面', 0], ['作业平台', 4], ['高空吊装', 9]],
    entities: [
      entity('scaffold_building', '主体脚手架', -12, -24, 141, 70, 35, { steel: true, floors: 2 }),
      entity('tower_crane', '塔吊作业区', -100, -2, 18, 18, 74),
      entity('tower_crane', '塔吊作业区', 75, -32, 17, 17, 84, { reverse: true }),
      entity('rebar_material_yard', '钢筋加工棚', 42, 46, 86, 44, 18)
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 99, 6, 1, 49, 0)]
  }),
  buildScene('smart-construction', '06', '地铁明挖基坑工地', 'metro-open-cut-site', '长条地铁明挖基坑与围挡通道', '#ea580c', {
    strata: [['基坑底部', -7], ['支撑层', -3], ['临边防护', 0]],
    entities: [
      entity('deep_excavation_pit', '基坑支护区', 0, -20, 230, 54, 12, { baseY: -7 }),
      entity('tower_crane', '塔吊作业区', -61, -63, 16, 16, 69),
      entity('site_gate_wash', '实名制洗车通道', -83, 43, 61, 40, 17),
      entity('roadwork_enclosure', '施工围挡区', 51, 42, 95, 48, 14)
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 99, 6, 1, 49, 0)]
  }),
  buildScene('smart-water', '01', '河道水尺监测站', 'river-gauge-station', '涉水水尺标桩与岸边遥测站', '#0284c7', {
    strata: [['水面监测', 0], ['堤岸巡查', 4], ['水文遥测', 9]],
    terrain: 'river', waters: [water('river', 0, 44, 376, 135)],
    entities: [
      entity('water_gauge_station', '水尺遥测站', 13, 11, 42, 51, 46),
      entity('levee_promenade', '防汛巡护步道', -22, -33, 142, 31, 15),
      entity('clean_plant', '水文泵站', -46, -69, 49, 29, 17)
    ],
    roads: [], props: []
  }),
  buildScene('smart-water', '02', '水库大坝泄洪闸', 'reservoir-spillway-dam', '重力大坝弧形泄洪闸与消力池', '#0284c7', {
    strata: [['水面监测', 0], ['堤岸巡查', 4], ['水文遥测', 9]],
    terrain: 'mountain', waters: [water('lake', 0, 20, 288, 153)],
    entities: [
      entity('spillway_dam', '泄洪闸坝', -9, 2, 156, 86, 56),
      entity('water_gauge_station', '水尺遥测站', 93, 21, 30, 36, 31),
      entity('levee_promenade', '防汛巡护步道', 103, -25, 53, 35, 17)
    ],
    roads: [], props: []
  }),
  buildScene('smart-water', '03', '城市排涝泵闸站', 'urban-drainage-station', '排涝闸坝泵房与漂浮物拦网', '#0284c7', {
    strata: [['水面监测', 0], ['堤岸巡查', 4], ['水文遥测', 9]],
    terrain: 'river', waters: [water('river', 0, 44, 376, 135)],
    entities: [
      entity('drainage_outfall', '排水口格栅', -48, -5, 80, 65, 31),
      entity('spillway_dam', '泄洪闸坝', 49, -4, 86, 55, 22, { gates: 3 }),
      entity('water_gauge_station', '水尺遥测站', -5, 49, 25, 32, 25),
      entity('clean_plant', '水文泵站', 37, -57, 62, 36, 19)
    ],
    roads: [], props: []
  }),
  buildScene('smart-water', '04', '亲水堤岸防溺水段', 'riverfront-drowning-watch', '滨水步道救生桩与预警广播', '#0284c7', {
    strata: [['水面监测', 0], ['堤岸巡查', 4], ['水文遥测', 9]],
    terrain: 'river', waters: [water('river', 0, 44, 376, 135)],
    entities: [
      entity('levee_promenade', '防汛巡护步道', 0, -16, 181, 53, 24),
      entity('water_gauge_station', '水尺遥测站', 63, 31, 27, 38, 26),
      entity('pitched_villa', '救生岗亭', -52, -63, 39, 30, 18)
    ],
    roads: [], props: [props('boats', -61, 43, 2, 1, 63, 0)]
  }),
  buildScene('smart-water', '05', '入河排污口监管段', 'outfall-inspection-reach', '排口翼墙格栅与漂浮拦截浮筒', '#0284c7', {
    strata: [['水面监测', 0], ['堤岸巡查', 4], ['水文遥测', 9]],
    terrain: 'river', waters: [water('river', 0, 44, 376, 135)],
    entities: [
      entity('drainage_outfall', '排水口格栅', -16, 1, 113, 84, 39),
      entity('water_gauge_station', '水尺遥测站', 65, 18, 27, 38, 34),
      entity('levee_promenade', '防汛巡护步道', 76, -28, 63, 34, 17)
    ],
    roads: [], props: []
  }),
  buildScene('smart-water', '06', '山谷蓄水库岸线', 'valley-reservoir-shore', '山谷库湾水位监测与堤坝巡护', '#0284c7', {
    strata: [['水面监测', 0], ['堤岸巡查', 4], ['水文遥测', 9]],
    terrain: 'mountain', waters: [water('lake', 0, 20, 288, 153)],
    entities: [
      entity('water_gauge_station', '水尺遥测站', 53, 14, 39, 43, 40),
      entity('spillway_dam', '泄洪闸坝', -75, -6, 90, 56, 27, { gates: 2 }),
      entity('levee_promenade', '防汛巡护步道', 39, -39, 119, 41, 22)
    ],
    roads: [], props: []
  }),
  buildScene('wastewater', '01', '粗细格栅与沉砂池', 'grit-screen-headworks', '多道进水格栅与旋流沉砂池', '#0891b2', {
    strata: [['处理设施', 0], ['巡检平台', 4], ['水质仪表', 9]],
    entities: [
      entity('grit_screen_channel', '进水格栅渠', -31, 0, 123, 88, 31),
      entity('clean_plant', '预处理机房', 74, -34, 61, 34, 17),
      entity('effluent_monitor_station', '消毒出水监测站', 73, 21, 60, 53, 16)
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 99, 6, 1, 49, 0)]
  }),
  buildScene('wastewater', '02', '生化曝气反应池', 'biological-aeration-plant', '曝气反应池鼓风机房与巡检桥', '#0891b2', {
    strata: [['处理设施', 0], ['巡检平台', 4], ['水质仪表', 9]],
    entities: [
      entity('aeration_basin', '生化曝气池', 22, 10, 137, 88, 12, { cells: 4 }),
      entity('grit_screen_channel', '进水格栅渠', -85, -7, 58, 64, 17),
      entity('clean_plant', '鼓风机房', 38, -61, 79, 32, 16)
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 99, 6, 1, 49, 0)]
  }),
  buildScene('wastewater', '03', '二沉池与回流泵房', 'clarifier-return-pumps', '双圆二沉池刮泥桥与回流泵站', '#0891b2', {
    strata: [['处理设施', 0], ['巡检平台', 4], ['水质仪表', 9]],
    entities: [
      entity('circular_clarifier', '二沉池', -65, 0, 87, 87, 12),
      entity('circular_clarifier', '二沉池', 29, 9, 82, 82, 12),
      entity('effluent_monitor_station', '消毒出水监测站', 99, -7, 46, 62, 14),
      entity('clean_plant', '回流泵房', -9, -63, 73, 29, 17)
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 99, 6, 1, 49, 0)]
  }),
  buildScene('wastewater', '04', '污泥脱水车间', 'sludge-dewatering-cutaway', '剖切带式压滤机与螺旋输送线', '#0891b2', {
    mode: 'cutaway', strata: [['操作台面', 0], ['设备巡查', 4], ['上部设施', 10]],
    entities: [
      entity('sludge_dewatering_hall', '污泥脱水车间', 15, 7, 119, 84, 32),
      entity('tank_farm', '污泥储罐', -77, -24, 46, 42, 23, { vessels: 2 })
    ],
    roads: [], props: []
  }),
  buildScene('wastewater', '05', '加药间与水质监测', 'chemical-dosing-cutaway', '剖切药剂储罐加药泵与仪表柜', '#0891b2', {
    mode: 'cutaway', strata: [['操作台面', 0], ['设备巡查', 4], ['上部设施', 10]],
    entities: [
      entity('chemical_dosing_room', '药剂计量与分析', -20, 0, 99, 69, 32),
      entity('effluent_monitor_station', '消毒出水监测站', 62, -16, 52, 54, 18)
    ],
    roads: [], props: []
  }),
  buildScene('wastewater', '06', '一体化深度净化站', 'tertiary-purification-plant', '格栅沉淀消毒与在线监测全流程', '#0891b2', {
    strata: [['处理设施', 0], ['巡检平台', 4], ['水质仪表', 9]],
    entities: [
      entity('grit_screen_channel', '进水格栅渠', -74, -5, 60, 75, 21),
      entity('circular_clarifier', '二沉池', 1, -11, 74, 74, 11),
      entity('effluent_monitor_station', '消毒出水监测站', 79, 23, 65, 48, 18),
      entity('chemical_dosing_room', '药剂计量与分析', 77, -40, 61, 48, 21, { cutaway: false })
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 99, 6, 1, 49, 0)]
  }),
  buildScene('city-management', '01', '商业沿街市容治理', 'commercial-street-mgmt', '沿街店招外摆遮阳棚与便道桩', '#2563eb', {
    strata: [['市政路面', 0], ['街面巡查', 4], ['市政设施', 9]],
    entities: [
      entity('commercial_street_block', '商街外摆区', -65, -20, 115, 63, 36),
      entity('commercial_street_block', '商街外摆区', 58, -22, 120, 59, 31, { market: true }),
      entity('urban_intersection_plaza', '路口井盖与信号灯', 4, 50, 98, 68, 19)
    ],
    roads: road(9, true, [-151, 96], [151, 96]), props: [props('streetLights', -123, 103, 6, 1, 49, 0)]
  }),
  buildScene('city-management', '02', '市政路口井盖监管', 'intersection-manhole-watch', '四向斑马线井盖防撞桶与信号灯', '#2563eb', {
    strata: [['市政路面', 0], ['街面巡查', 4], ['市政设施', 9]],
    entities: [
      entity('urban_intersection_plaza', '路口井盖与信号灯', 15, 10, 152, 109, 32),
      entity('commercial_street_block', '商街外摆区', -52, -69, 98, 39, 21),
      entity('roadwork_enclosure', '施工围挡区', -97, 15, 56, 50, 12)
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 103, 6, 1, 49, 0)]
  }),
  buildScene('city-management', '03', '道路占道施工监管', 'roadwork-hoarding-site', '围挡施工区渣土堆与警示锥', '#2563eb', {
    strata: [['市政路面', 0], ['街面巡查', 4], ['市政设施', 9]],
    entities: [
      entity('roadwork_enclosure', '施工围挡区', 13, 8, 124, 85, 28),
      entity('urban_intersection_plaza', '路口井盖与信号灯', -90, 11, 68, 55, 18),
      entity('commercial_street_block', '商街外摆区', 35, -59, 107, 40, 21)
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 103, 6, 1, 49, 0)]
  }),
  buildScene('city-management', '04', '环卫垃圾转运站', 'sanitation-transfer-hub', '密闭压缩转运泊位与分类垃圾桶', '#2563eb', {
    strata: [['市政路面', 0], ['街面巡查', 4], ['市政设施', 9]],
    entities: [
      entity('sanitation_transfer_station', '垃圾压缩泊位', -19, 0, 116, 83, 32),
      entity('commercial_street_block', '商街外摆区', 90, -35, 80, 44, 25),
      entity('roadwork_enclosure', '施工围挡区', 76, 22, 48, 34, 10)
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 103, 6, 1, 49, 0)]
  }),
  buildScene('city-management', '05', '城市广场与便民街', 'civic-plaza-market-lane', '便民商街宣传栏与外摆监管', '#2563eb', {
    strata: [['市政路面', 0], ['街面巡查', 4], ['市政设施', 9]],
    entities: [
      entity('commercial_street_block', '商街外摆区', -12, -48, 166, 62, 32, { market: true }),
      entity('fountain_plaza', '便民喷泉广场', -50, 29, 76, 76, 17),
      entity('urban_intersection_plaza', '路口井盖与信号灯', 51, 30, 104, 74, 21)
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 103, 6, 1, 49, 0)]
  }),
  buildScene('city-management', '06', '下穿立交积水监测', 'underpass-flooding-watch', '下穿低洼车道雨水井与水位标', '#2563eb', {
    strata: [['市政路面', 0], ['街面巡查', 4], ['市政设施', 9]],
    entities: [
      entity('urban_intersection_plaza', '路口井盖与信号灯', -38, 10, 118, 88, 22),
      entity('water_gauge_station', '水尺遥测站', 48, 11, 40, 52, 29, { flood: true }),
      entity('drainage_outfall', '排水口格栅', 57, -41, 68, 43, 19)
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 103, 6, 1, 49, 0)]
  }),
  buildScene('hazardous-production', '01', '甲类危化罐区', 'hazmat-tank-farm-zone', '防火堤立式球罐与火炬监控', '#dc2626', {
    strata: [['装置地面', 0], ['工艺平台', 4], ['安全监测', 9]],
    entities: [
      entity('tank_farm', '危化储罐区', -59, -26, 92, 61, 33),
      entity('sphere_tank', '加压球罐', 35, -26, 72, 56, 32, { vessels: 2 }),
      entity('pipe_rack', '工艺管廊', -13, 16, 183, 12, 12),
      entity('flare_tower', '安全火炬塔', 96, -38, 19, 20, 62),
      entity('hazmat_warehouse', '防爆危化库', 52, 51, 68, 43, 17)
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 99, 6, 1, 49, 0)]
  }),
  buildScene('hazardous-production', '02', '精馏反应装置区', 'distillation-reactor-unit', '多层钢构精馏塔与回流罐', '#dc2626', {
    strata: [['装置地面', 0], ['工艺平台', 4], ['安全监测', 9]],
    entities: [
      entity('distillation_unit', '精馏装置', -27, 0, 88, 61, 77),
      entity('pipe_rack', '工艺管廊', 0, 47, 177, 14, 14),
      entity('tank_farm', '危化储罐区', 69, -11, 76, 64, 29),
      entity('flare_tower', '安全火炬塔', -91, -23, 17, 17, 64)
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 99, 6, 1, 49, 0)]
  }),
  buildScene('hazardous-production', '03', '危化槽车装卸栈台', 'hazmat-loading-gantry', '鹤管装卸栈台槽车与洗眼淋浴间', '#dc2626', {
    strata: [['装置地面', 0], ['工艺平台', 4], ['安全监测', 9]],
    entities: [
      entity('hazmat_loading_rack', '槽车装卸台', 2, 20, 138, 86, 31),
      entity('tank_farm', '危化储罐区', -69, -51, 65, 43, 23),
      entity('hazmat_warehouse', '防爆危化库', 41, -55, 89, 45, 21)
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 99, 6, 1, 49, 0)]
  }),
  buildScene('hazardous-production', '04', '危化甲类防爆库', 'explosion-proof-warehouse', '泄爆屋顶防爆门与危化桶货位', '#dc2626', {
    strata: [['装置地面', 0], ['工艺平台', 4], ['安全监测', 9]],
    entities: [
      entity('hazmat_warehouse', '防爆危化库', -30, 0, 128, 87, 37),
      entity('hazmat_loading_rack', '槽车装卸台', 86, 21, 78, 52, 21),
      entity('flare_tower', '安全火炬塔', 71, -41, 21, 20, 43)
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 99, 6, 1, 49, 0)]
  }),
  buildScene('hazardous-production', '05', '危化防爆中控室', 'hazmat-control-room-cutaway', '剖切值守大屏席位与安全联锁', '#dc2626', {
    mode: 'cutaway', strata: [['操作台面', 0], ['设备巡查', 4], ['上部设施', 10]],
    entities: [
      entity('interior_command', '防爆联锁中控室', -15, 0, 80, 58, 19),
      entity('chemical_dosing_room', '药剂计量与分析', 51, -8, 43, 39, 16)
    ],
    roads: [], props: []
  }),
  buildScene('hazardous-production', '06', '化工检修动火作业区', 'hotwork-turnaround-zone', '装置围挡警示与移动消防监控', '#dc2626', {
    strata: [['装置地面', 0], ['工艺平台', 4], ['安全监测', 9]],
    entities: [
      entity('distillation_unit', '精馏装置', -57, -36, 72, 48, 51),
      entity('roadwork_enclosure', '施工围挡区', -52, 34, 91, 61, 22, { hot: true }),
      entity('hazmat_loading_rack', '槽车装卸台', 53, 16, 97, 66, 24),
      entity('pipe_rack', '工艺管廊', 47, -39, 115, 16, 17)
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 99, 6, 1, 49, 0)]
  }),
  buildScene('open-kitchen', '01', '学校食堂大后厨', 'school-canteen-kitchen', '剖切排烟罩炒灶线与明档出餐口', '#f59e0b', {
    mode: 'cutaway', strata: [['操作台面', 0], ['设备巡查', 4], ['上部设施', 10]],
    entities: [
      entity('commercial_kitchen_hall', '热厨与切配区', -24, 4, 112, 80, 30, { variant: 'canteen' }),
      entity('kitchen_wash_sterilize', '洗消留样区', 62, -12, 56, 48, 20)
    ],
    roads: [], props: []
  }),
  buildScene('open-kitchen', '02', '酒店中餐明档后厨', 'hotel-open-kitchen', '剖切岛式烹饪台与透明传菜窗口', '#f59e0b', {
    mode: 'cutaway', strata: [['操作台面', 0], ['设备巡查', 4], ['上部设施', 10]],
    entities: [
      entity('commercial_kitchen_hall', '热厨与切配区', 23, 6, 110, 86, 33, { variant: 'hotel' }),
      entity('kitchen_cold_pantry', '冷库与食材货架', -63, -16, 56, 42, 18)
    ],
    roads: [], props: []
  }),
  buildScene('open-kitchen', '03', '切配与粗加工间', 'prep-processing-room', '剖切不锈钢切配台水槽与加盖桶', '#f59e0b', {
    mode: 'cutaway', strata: [['操作台面', 0], ['设备巡查', 4], ['上部设施', 10]],
    entities: [
      entity('commercial_kitchen_hall', '热厨与切配区', -10, 17, 116, 78, 27, { variant: 'prep' }),
      entity('kitchen_cold_pantry', '冷库与食材货架', 16, -47, 82, 46, 19)
    ],
    roads: [], props: []
  }),
  buildScene('open-kitchen', '04', '餐具洗消与留样间', 'dishwash-sample-room', '剖切洗碗机消毒柜与食品留样柜', '#f59e0b', {
    mode: 'cutaway', strata: [['操作台面', 0], ['设备巡查', 4], ['上部设施', 10]],
    entities: [
      entity('kitchen_wash_sterilize', '洗消留样区', 17, 0, 120, 81, 32),
      entity('kitchen_cold_pantry', '冷库与食材货架', -72, -6, 54, 58, 21)
    ],
    roads: [], props: []
  }),
  buildScene('open-kitchen', '05', '食材冷库与防鼠库房', 'cold-room-rodent-pantry', '剖切冷库门货架与门口防鼠挡板', '#f59e0b', {
    mode: 'cutaway', strata: [['操作台面', 0], ['设备巡查', 4], ['上部设施', 10]],
    entities: [
      entity('kitchen_cold_pantry', '冷库与食材货架', -26, 0, 113, 78, 33),
      entity('kitchen_wash_sterilize', '洗消留样区', 63, 13, 61, 48, 18)
    ],
    roads: [], props: []
  }),
  buildScene('open-kitchen', '06', '连锁中央厨房产线', 'central-kitchen-line', '剖切热厨烹调线洗消与分拣区', '#f59e0b', {
    mode: 'cutaway', strata: [['操作台面', 0], ['设备巡查', 4], ['上部设施', 10]],
    entities: [
      entity('commercial_kitchen_hall', '热厨与切配区', -41, 1, 100, 85, 29, { variant: 'central' }),
      entity('kitchen_wash_sterilize', '洗消留样区', 48, -24, 72, 46, 20),
      entity('kitchen_cold_pantry', '冷库与食材货架', 48, 25, 72, 46, 20)
    ],
    roads: [], props: []
  }),
  buildScene('gas-station', '01', '标准城市加油站', 'standard-gas-station', '发光罩棚多枪加油岛与便利店', '#e11d48', {
    strata: [['站区地面', 0], ['设备层', 4], ['站区安防', 9]],
    entities: [
      entity('fuel_canopy_islands', '罩棚加油岛', 7, 16, 119, 76, 29),
      entity('cstore_station_house', '便利店值班室', -24, -53, 79, 44, 18, { cutaway: false }),
      entity('fuel_unloading_bay', '油罐卸油区', -93, 15, 67, 51, 17)
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 99, 6, 1, 49, 0)]
  }),
  buildScene('gas-station', '02', '油罐区与槽车卸油站', 'tank-unloading-station', '地埋油罐口呼吸阀与槽车卸油管', '#e11d48', {
    strata: [['站区地面', 0], ['设备层', 4], ['站区安防', 9]],
    entities: [
      entity('fuel_unloading_bay', '油罐卸油区', -15, 14, 123, 78, 35),
      entity('fuel_canopy_islands', '罩棚加油岛', 90, -6, 73, 51, 18, { lanes: 2, brand: '#1674ba' }),
      entity('cstore_station_house', '便利店值班室', -29, -58, 81, 41, 17, { cutaway: false })
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 99, 6, 1, 49, 0)]
  }),
  buildScene('gas-station', '03', '高速综合加油站', 'highway-fuel-plaza', '双罩棚大车加油岛与服务站房', '#e11d48', {
    strata: [['站区地面', 0], ['设备层', 4], ['站区安防', 9]],
    entities: [
      entity('fuel_canopy_islands', '罩棚加油岛', -49, 15, 130, 85, 32),
      entity('fuel_canopy_islands', '罩棚加油岛', 72, 22, 94, 68, 26, { lanes: 2, brand: '#ee8c18' }),
      entity('cstore_station_house', '便利店值班室', 21, -55, 98, 44, 20, { cutaway: false }),
      entity('fuel_unloading_bay', '油罐卸油区', -78, -59, 75, 43, 19)
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 99, 6, 1, 49, 0)]
  }),
  buildScene('gas-station', '04', '油气电综合能源站', 'multi-energy-fuel-hub', '加油罩棚充电车棚与光伏站顶', '#e11d48', {
    strata: [['站区地面', 0], ['设备层', 4], ['站区安防', 9]],
    entities: [
      entity('fuel_canopy_islands', '罩棚加油岛', -52, 18, 108, 71, 29, { brand: '#047bac' }),
      entity('solar_array', '光伏充电棚', 62, 14, 97, 66, 14),
      entity('cstore_station_house', '便利店值班室', 33, -54, 84, 42, 19, { cutaway: false }),
      entity('fuel_unloading_bay', '油罐卸油区', -65, -54, 77, 46, 17)
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 99, 6, 1, 49, 0)]
  }),
  buildScene('gas-station', '05', '加油站便利店与值班室', 'station-cstore-cutaway', '剖切收银货架监控席与配电角', '#e11d48', {
    mode: 'cutaway', strata: [['操作台面', 0], ['设备巡查', 4], ['上部设施', 10]],
    entities: [
      entity('cstore_station_house', '便利店值班室', 19, 4, 110, 78, 29, { cutaway: true }),
      entity('fuel_unloading_bay', '油罐卸油区', -75, -12, 69, 49, 17)
    ],
    roads: [], props: []
  }),
  buildScene('gas-station', '06', '加油站洗车与消防岛', 'carwash-fire-island', '加油岛旁洗车亭与消防沙箱器材', '#e11d48', {
    strata: [['站区地面', 0], ['设备层', 4], ['站区安防', 9]],
    entities: [
      entity('fuel_canopy_islands', '罩棚加油岛', -37, 12, 96, 71, 24, { lanes: 2 }),
      entity('sanitation_transfer_station', '自动洗车亭', 64, 10, 87, 60, 25, { wash: true }),
      entity('fuel_unloading_bay', '油罐卸油区', -64, -56, 75, 47, 16),
      entity('cstore_station_house', '便利店值班室', 37, -52, 86, 46, 17, { cutaway: false })
    ],
    roads: road(9, true, [-151, 89], [151, 89]), props: [props('streetLights', -123, 99, 6, 1, 49, 0)]
  }),
]

const recipesById = new Map(SCENE_RECIPES.map(recipe => [recipe.id, recipe]))

export function getSceneRecipeById(id) {
  return recipesById.get(id)
}

export function computeRecipeFingerprint(recipe) {
  return [recipe.hero, recipe.terrain.type, [...new Set(recipe.entities.map(entity => entity.type))].sort().join(',')].join('|')
}
