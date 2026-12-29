import { SCENE_RECIPES } from './bim3d/sceneRecipes.mjs'
import { worldToPlan } from './bim3d/bimCoordinates.mjs'

export const BIM_THEMES = {
  day: {
    id: 'day',
    skyTop: '#3e8de0', skyHorizon: '#dff0ff', fogColor: '#c9ddec', fogDensity: 0.00039, sunElevation: 30,
    hemiIntensity: 0.76, sunIntensity: 4.1, sunColor: '#fff0d8', envIntensity: 0.95, exposure: 0.98, bloomStrength: 0, bloomThreshold: 1, wireframe: false,
    label: '白昼工程态',
    bg: 'linear-gradient(160deg, #eff5ff 0%, #e1ecf8 55%, #d6e4f3 100%)',
    gridStroke: 'rgba(37, 99, 235, 0.09)',
    slabTop: '#ffffff',
    slabLeft: '#e2eaf6',
    slabRight: '#cddaf0',
    slabStroke: '#93afd8',
    zoneFill: 'rgba(241, 246, 255, 0.85)',
    zoneStroke: '#8eb1e6',
    fixtureTop: '#dbeafe',
    fixtureSide: '#93c5fd',
    fixtureAccent: '#2563eb',
    labelText: '#1e293b',
    mutedText: '#64748b'
  },
  night: {
    id: 'night',
    skyTop: '#081830', skyHorizon: '#1e4273', fogColor: '#182f51', fogDensity: 0.00079, sunElevation: 32,
    hemiIntensity: 0.84, sunIntensity: 1.66, sunColor: '#89baff', envIntensity: 0.72, exposure: 1.21, bloomStrength: 0.22, bloomThreshold: 1.1, wireframe: false,
    label: '暗夜数字孪生',
    bg: 'radial-gradient(circle at 30% 20%, #102446 0%, #070e1d 65%, #040812 100%)',
    gridStroke: 'rgba(56, 189, 248, 0.12)',
    slabTop: '#13233f',
    slabLeft: '#0e1b33',
    slabRight: '#091224',
    slabStroke: '#2563eb',
    zoneFill: 'rgba(18, 37, 68, 0.86)',
    zoneStroke: 'rgba(56, 189, 248, 0.5)',
    fixtureTop: '#1e3a5f',
    fixtureSide: '#0ea5e9',
    fixtureAccent: '#38bdf8',
    labelText: '#e2e8f0',
    mutedText: '#94a3b8'
  },
  blueprint: {
    id: 'blueprint',
    skyTop: '#071d49', skyHorizon: '#174781', fogColor: '#103267', fogDensity: 0.00058, sunElevation: 42,
    hemiIntensity: 1.25, sunIntensity: 1.1, sunColor: '#b7d4ff', envIntensity: 0.2, exposure: 1, bloomStrength: 0.35, bloomThreshold: 0.8, wireframe: true,
    label: '蓝图建筑线框',
    bg: 'linear-gradient(165deg, #0b2c68 0%, #071e4b 60%, #041333 100%)',
    gridStroke: 'rgba(191, 219, 254, 0.14)',
    slabTop: 'rgba(16, 59, 132, 0.72)',
    slabLeft: 'rgba(12, 46, 107, 0.82)',
    slabRight: 'rgba(8, 34, 83, 0.9)',
    slabStroke: '#93c5fd',
    zoneFill: 'rgba(30, 82, 168, 0.32)',
    zoneStroke: '#bfdbfe',
    fixtureTop: 'rgba(96, 165, 250, 0.25)',
    fixtureSide: 'rgba(147, 197, 253, 0.45)',
    fixtureAccent: '#facc15',
    labelText: '#eff6ff',
    mutedText: '#bae6fd'
  }
}

const industryMetadata = [
  { id: 'smart-park', name: '智慧园区', accent: '#2563eb', archetype: 'campus' },
  { id: 'commercial-office', name: '商业写字楼', accent: '#0284c7', archetype: 'office' },
  { id: 'industrial-mfg', name: '工业制造', accent: '#d97706', archetype: 'factory' },
  { id: 'healthcare', name: '医疗健康', accent: '#059669', archetype: 'medical' },
  { id: 'smart-campus', name: '智慧校园', accent: '#4f46e5', archetype: 'campusEdu' },
  { id: 'transport-hub', name: '交通枢纽', accent: '#0d9488', archetype: 'transport' },
  { id: 'retail-commerce', name: '商业零售', accent: '#db2777', archetype: 'retail' },
  { id: 'data-energy', name: '数据与能源', accent: '#7c3aed', archetype: 'energy' },
  { id: 'residential-community', name: '智慧社区与住宅', accent: '#16a34a', archetype: 'community' },
  { id: 'gov-public', name: '政务与公共设施', accent: '#0369a1', archetype: 'govPublic' },
  { id: 'smart-agri', name: '智慧农牧渔', accent: '#65a30d', archetype: 'agri' },
  { id: 'smart-construction', name: '智慧工地', accent: '#ea580c', archetype: 'smart-construction' },
  { id: 'smart-water', name: '智慧水利', accent: '#0284c7', archetype: 'smart-water' },
  { id: 'wastewater', name: '污水处理', accent: '#0891b2', archetype: 'wastewater' },
  { id: 'city-management', name: '智慧城管', accent: '#2563eb', archetype: 'city-management' },
  { id: 'hazardous-production', name: '危化安全生产', accent: '#dc2626', archetype: 'hazardous-production' },
  { id: 'open-kitchen', name: '明厨亮灶', accent: '#f59e0b', archetype: 'open-kitchen' },
  { id: 'gas-station', name: '加油站安全监管', accent: '#e11d48', archetype: 'gas-station' }
]

export const BIM_INDUSTRIES = industryMetadata.map(({ id, name, accent }) => ({
  id, name, accent, count: SCENE_RECIPES.filter(recipe => recipe.industryId === id).length
}))

export function floorSlots(floor) {
  const anchorsPerZone = Math.ceil(6 / floor.zones.length)
  return floor.zones.flatMap(zone => Array.from({ length: anchorsPerZone }, (_, index) => {
    const angle = (index + 0.5) * 2 * Math.PI / anchorsPerZone
    const wx = zone.x + Math.cos(angle) * zone.w * 0.32
    const wz = zone.z + Math.sin(angle) * zone.d * 0.32
    return {
      slotId: 'f' + floor.index + '-' + zone.id + '-' + index, floorIndex: floor.index,
      zoneId: zone.id, zoneLabel: zone.label, wx, wz, ...worldToPlan(wx, wz),
      categories: zone.categories, keywords: zone.keywords
    }
  }))
}

export const BIM_TEMPLATES = SCENE_RECIPES.map(recipe => {
  const { id, industryId, name, accent, hero, heroLabel, mode } = recipe
  const industry = industryMetadata.find(item => item.id === industryId)
  const code = id.slice(-2)
  const floors = recipe.levels.map(level => ({
    ...level, zones: recipe.zones.filter(zone => zone.levelIndex == null || zone.levelIndex === level.index)
  }))
  return {
    id, code, industryId, industryName: industry.name, name, accent, archetype: industry.archetype,
    variantIndex: Number(code) - 1, hero, heroLabel, mode, recipe, floors, slots: floors.flatMap(floorSlots)
  }
})

const templatesById = new Map(BIM_TEMPLATES.map(template => [template.id, template]))

export function getBimTemplateById(id) {
  return templatesById.get(id) || BIM_TEMPLATES[0]
}

export const BIM_ALGORITHM_FILTERS = [
  { id: 'smart-construction', name: '智慧工地', accent: '#ea580c', industryIds: ['smart-construction'] },
  { id: 'smart-water', name: '智慧水利', accent: '#0284c7', industryIds: ['smart-water'] },
  { id: 'wastewater', name: '污水处理', accent: '#0891b2', industryIds: ['wastewater'] },
  { id: 'city-management', name: '智慧城管', accent: '#2563eb', industryIds: ['city-management'] },
  { id: 'community-park', name: '智慧社区园区', accent: '#16a34a', industryIds: ['smart-park', 'residential-community'] },
  { id: 'smart-campus', name: '智慧校园', accent: '#4f46e5', industryIds: ['smart-campus'] },
  { id: 'hazardous-production', name: '危化安全生产', accent: '#dc2626', industryIds: ['hazardous-production'] },
  { id: 'open-kitchen', name: '明厨亮灶', accent: '#f59e0b', industryIds: ['open-kitchen'] },
  { id: 'gas-station', name: '加油站安全监管', accent: '#e11d48', industryIds: ['gas-station'] }
].map(item => ({
  ...item,
  count: BIM_TEMPLATES.filter(template => item.industryIds.includes(template.industryId)).length
}))

export function searchBimTemplates({ industryId = 'ALL', keyword = '' } = {}) {
  const group = BIM_ALGORITHM_FILTERS.find(item => item.id === industryId)
  const term = String(keyword || '').trim().toLowerCase()
  const aliases = BIM_ALGORITHM_FILTERS.filter(item => item.name.includes(term) || item.id.includes(term)).flatMap(item => item.industryIds)
  return BIM_TEMPLATES.filter(template => {
    if (industryId && industryId !== 'ALL' && !(group?.industryIds ?? [industryId]).includes(template.industryId)) return false
    return !term || aliases.includes(template.industryId) ||
      [template.name, template.industryName, template.id, template.archetype, template.hero, template.heroLabel]
        .some(value => value.toLowerCase().includes(term))
  })
}
