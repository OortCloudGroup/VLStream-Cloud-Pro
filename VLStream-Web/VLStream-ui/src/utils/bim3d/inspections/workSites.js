import { getSceneRecipeById } from '../sceneRecipes.mjs'
import { getInspection } from './catalog.mjs'

// Positions are in each host's own design coordinates, measured at the soles
// of the crew. The working envelope includes the tools, never just the person.
// A positive turn rotates the front of a workstation from +Z towards +X.
const at = (x, y, z, scale, turn = 0, base) => ({ x, y, z, scale, turn, base })
const positions = {
  // smart-park
  fountain: at(18, 0.31, 6, 4.24),
  shears: at(22, 0.31, 9, 3.95, 0, 'bed'),
  array: at(11, 0.13, 5, 3.6, 0, 'solar'),
  gauge: at(7, 0.55, 18.5, 3.45, 0, 'plant'),
  pallet: at(-14, 0.345, 7.1, 3.25, 0, 'ramp'),
  pottery: at(19, 0.22, 23.8, 3.8, 0, 'room'),
  buoy: at(18, 0.76, 9, 4.25, -90, 'pier'),
  seal: at(40, 0.34, 23, 3.14, 0, 'ramp'),
  charge: at(9, 0.29, 18.6, 3.2, 0, 'charging'),
  glass: at(19, 0.38, 10.8, 3.35, 0, 'lobby'),
  // commercial-office
  turnstile: at(12, 0.32, 39.9, 6.15, 0, 'lobby'),
  watering: at(-13, 1.8, 0, 3.9, 0, 'bed'),
  maquette: at(18, 0.42, 32, 3.65),
  mower: at(17, 0.1, 11, 3.3, 12, 'lawn'),
  escalator: at(-16, 0.35, 14, 3.94),
  mixer: at(16, 0.31, 45, 3.6, 0, 'room'),
  dock: at(32, 0.43, 31, 3.65),
  fan: at(-11, 6.54, 6.7, 2.65, 0, 'plant'),
  barrier: at(42, 0.55, 45, 3.56),
  joystick: at(26, 0.42, -14, 4.08),
  // industrial-mfg
  assembly: at(27, 0.38, 18, 3.35),
  reels: at(16, 0.39, 12, 3.2),
  welding: at(22, 0.37, 14, 3.5),
  casting: at(25, 0.25, 32, 3.4, 0, 'works'),
  manifold: at(44, 0.15, 10.4, 3.4, 0, 'plant'),
  coldChain: at(0, 0.34, 19, 2.86, 0, 'ramp'),
  yarn: at(19, 0.16, 12.5, 3.35, 0, 'works'),
  caliper: at(10, 0.37, 22, 3.3),
  rollers: at(15, 0.18, 11, 3.05, 0, 'works'),
  clarifier: at(0, 4.59, 36, 3.65, 76, 'bridge'),
  // healthcare
  kiosk: at(-52, 0.35, 30, 3.55, 0, 'lobby'),
  wardCart: at(20, 0.38, 54, 3.58, 18, 'room'),
  gurney: at(-1, 0.31, 16, 3.1, 0, 'apron'),
  surgeryLight: at(5, 0.36, 22, 3.35),
  scanner: at(23, 0.52, 10, 3.1),
  pharmacy: at(23, 0.39, -8, 2.7),
  folder: at(13, 0.33, 11, 3.1, 0, 'lobby'),
  exhaust: at(14, -1.7, 15.2, 3.1, 25, 'plant'),
  pump: at(-4, 0.23, 18, 3.4, 0, 'plant'),
  walker: at(20, 2.04, 2.54, 3.2, -90, 'walk'),
  // smart-campus
  projector: at(13, 0.28, 29, 3.15, 0, 'room'),
  books: at(12, 0.36, 40, 3.28, 10, 'room'),
  robot: at(9, 0.39, 33, 3.5, 0, 'works'),
  parcels: at(19, 0.32, 16.5, 3.3, 0, 'lobby'),
  basketball: at(18, 0.12, 53, 3.45, 0, 'court'),
  buffet: at(7, 0.39, 20, 2.5),
  microphone: at(29, 0.26, 46.5, 3.7, 0, 'room'),
  gate: at(20, 0.23, 18, 3.24, 0, 'lobby'),
  drone: at(-12, 1.81, 12, 3.6),
  patch: at(35, 0.53, 35, 3.1),
  // transport-hub
  metro: at(-42, 0.38, 2, 2.8),
  ticket: at(27, 0.4, -5, 4.1),
  baggage: at(-22, 0.67, 24, 3.85, 8),
  coach: at(19, 0.31, 20, 3, 0, 'apron'),
  tyre: at(37, 0.31, 25, 3.42, 0, 'apron'),
  tunnelLight: at(-9, 0.55, 43.8, 3.55, 0, 'works'),
  container: at(21, 2.04, 19, 2.75),
  busCharge: at(22, 0.31, 22.5, 3.25, 0, 'apron'),
  parking: at(18, 0.28, 17, 2.98, 0, 'apron'),
  bogie: at(-9, 0.27, 39, 3.65, 0, 'works'),
  // retail-commerce
  elevator: at(-38, 0.39, 4, 3.25, 27),
  checkout: at(-23, 0.27, 47, 3.8, 0, 'room'),
  leather: at(13, 0.27, 37.2, 3.1, 0, 'lobby'),
  produce: at(19, 0.49, 37.5, 3.55),
  vegetables: at(22, 0.38, 8.75, 3.1, 0, 'works'),
  luggage: at(22, 0.43, 13.4, 3.35, 0, 'lobby'),
  skimmer: at(11, 0.72, 34, 3.35, -90, 'pier'),
  steamer: at(6, 0.24, 23, 3.2),
  badge: at(18, 0.36, 14, 3.32, 0, 'lobby'),
  cinema: at(3, 20.5, 42, 3.5, 0, 'booth'),
  // data-energy
  server: at(38, 0.54, 39, 3.15),
  thermal: at(40, 0.61, 32, 3.2, 0, 'plant'),
  solar: at(26, 0.2, 22.8, 3.9, 0, 'solar'),
  turbine: at(10, 10.09, 14, 4),
  battery: at(22, 0.27, 46, 3.7, 0, 'plant'),
  clarity: at(-11, 5.7, 15, 3.5, 0, 'basin'),
  bridge: at(0, 5.19, 31, 3.5, 76, 'bridge'),
  plates: at(10, 0.72, 12, 3.2, 0, 'plant'),
  regulator: at(-1, 0.68, 12, 3.1, 0, 'plant'),
  converter: at(15, 0.22, 20, 3.62, 0, 'plant'),
  // residential-community
  sprinkler: at(25, 0.36, -9, 4.26, 0, 'bed'),
  hydrangea: at(17, 0.1, 23, 4.06, 0, 'bed'),
  liftPanel: at(5, 0.24, 10, 3, 0, 'lobby'),
  mail: at(18, 0.44, 14, 3.4, 0, 'lobby'),
  leaflets: at(20, 0.33, 33, 3.7, 0, 'lobby'),
  hatch: at(-9, 0.33, 12, 3.2, 0, 'apron'),
  radio: at(0, 0.42, 16, 3.05),
  rehab: at(24, 1.89, 0.1, 3.2, 0, 'walk'),
  flowers: at(22, 0.26, 6, 3.2, 90, 'lobby'),
  boardwalk: at(21, 1.85, 4.31, 3.26, -90, 'walk'),
  // gov-public
  documents: at(-7, 0.24, 31, 3.45, 0, 'room'),
  archive: at(10, 0.3, 27.5, 3.35, 0, 'room'),
  terrain: at(-3, 0.47, 22, 3.2),
  bronze: at(14, 0.34, 8, 3.45),
  sculpture: at(14, 0.21, 3, 3.9),
  leaves: at(19, 0.74, 9.3, 3.45, -90, 'pier'),
  liner: at(-15, 0.89, -8, 3.5),
  hose: at(-11, 0.62, 21, 3.4),
  kernels: at(16, 0.23, 11.5, 3.3, 30, 'works'),
  discharge: at(-23, 5.39, 14, 3.3, 0, 'plant'),
  // smart-agri
  pigs: at(17, 0.54, 39, 3.42),
  cows: at(23, 0.55, 11, 3.4, 22),
  hens: at(28, 0.33, 7, 3.05, 0, 'works'),
  tomatoes: at(32, 0.4, 32, 3.3, 62),
  fish: at(53, 0.43, 42, 3.6),
  carp: at(16, 0.77, 41, 3.55, -90, 'pier'),
  tea: at(19.4, 6.95, 14, 3.1, 45, 'harvest'),
  apples: at(20, 1.37, 38, 3.6, 57, 'harvest'),
  grainMeter: at(24, 0.09, 23, 3.3, 0, 'works'),
  // smart-construction
  coupler: at(-11, 0.19, 32, 3.55, 0, 'works'),
  survey: at(27, 0.34, 34, 3.5, 0, 'works'),
  siteGate: at(-24, 0.08, 22, 3.65, 0, 'works'),
  rebar: at(-9, 0.11, 28, 3.76),
  footing: at(26, 16.21, 17, 3.8, 0, 'works'),
  settlement: at(-6, 7.09, 31, 3.4, 0, 'works'),
  // smart-water
  staff: at(7, 2.44, 4, 3.9, 6, 'pier'),
  hoist: at(-20, 41.91, -17, 4.65, 5, 'crest'),
  debris: at(3, 24.76, -16.3, 3.58, 0, 'channel'),
  ring: at(-22, 4.24, 9, 3.55, 0, 'walk'),
  outfall: at(-4, 31.14, -22, 3.75, 0, 'channel'),
  reservoir: at(9, 2.45, 4, 3.82, 0, 'pier'),
  // wastewater
  screen: at(17, 12.73, 1.5, 3.45, 0, 'channel'),
  bubbles: at(3.4, 8.9, 16, 3.75, 0, 'basin'),
  scraper: at(0, 7.52, 40, 3.91, 76, 'bridge'),
  press: at(35, 0.56, 22, 3.4, 32),
  analyzer: at(7, 1.27, 18, 3.5, 17),
  sample: at(4, 7.4, 2, 3.7, 0, 'channel'),
  // city-management
  stalls: at(-16.3, 0.82, 17.5, 3.2),
  manhole: at(-9, 0.6, 10, 4.7),
  barricade: at(5, 1.25, 14.5, 3.18, 13, 'works'),
  bin: at(17, 0.9, 38, 3.35, 0, 'works'),
  notice: at(-21, 0.49, 30, 3.2, 0, 'walk'),
  drain: at(-2.8, 0.48, 13, 3.65),
  // hazardous-production
  detector: at(0, 0.6, 14, 4.23, 8, 'plant'),
  reflux: at(38, 0.24, 17, 3.45, 18, 'plant'),
  loading: at(54, 0.57, 29, 3.25, 0, 'apron'),
  drum: at(22, 1.05, 34, 3.74, 0, 'works'),
  interlock: at(12, 0.42, -11, 3.1),
  extinguisher: at(-17, 0.15, 35, 3.6, 0, 'works'),
  // open-kitchen
  wok: at(5, 0.6, 27, 3.96),
  plating: at(31, 0.61, 9.8, 3.9),
  washing: at(36, 0.47, 14, 4.3),
  dishwasher: at(13, 0.58, 21, 3.94),
  coldStore: at(1, 0.59, 23, 3.8),
  trays: at(-22, 0.54, 35, 4.32, 12),
  // gas-station
  refuel: at(14, 0.38, 33, 3.86),
  covers: at(0, 0.53, 6, 3.55),
  diesel: at(15, 0.4, 36.3, 3.75),
  recharge: at(7, 0.34, 37, 3.3, 0, 'charging'),
  cashier: at(3, 0.54, 28, 3.55),
  brushes: at(4, 0.37, 33, 3.7, 0, 'apron'),
}

export function resolveWorkSite(recipe) {
  const entry = getInspection(recipe.id)
  if (!entry) return
  const host = recipe.entities.find(e => e.id === entry.entityId && e.pickable)
  const design = getSceneRecipeById(recipe.id)?.entities.find(e => e.id === entry.entityId)
  if (!host || host.type !== design?.type) return
  // The pond already contains its crew and shoals, both attached to the live piers.
  if (entry.action === 'pond') return { entry, host }
  const p = positions[entry.action]
  if (!p) return
  const sx = host.params.w / design.params.w
  const sy = host.params.h / design.params.h
  const sz = host.params.d / design.params.d
  const x = p.x * sx, y = Math.abs(p.y) < 1 ? p.y : p.y * sy, z = p.z * sz
  // Keep the crew in proportion on a resized platform without stretching limbs.
  const scale = p.scale * Math.min(1, sx, sz)
  const cos = Math.cos(host.rot), sin = Math.sin(host.rot)
  // Reserve the approach to the work bench before planting or routing
  // ambient traffic. Roof work does not close roads on the ground.
  const access = Math.abs(y + host.params.baseY) < 4 ? {
    x: host.x + cos * x + sin * z, z: host.z + cos * z - sin * x,
    radius: scale * (p.base === 'apron' || p.base === 'charging' ? 4.9 : 3.55),
  } : null
  return {
    entry, host, x, y, z, scale, access, base: p.base, yaw: p.turn * Math.PI / 180,
  }
}
