import { each } from '../primitives/core.js'
import { bench, cone, disc, orange, rail, sides, teal } from './tools.js'
import { planter, pv, tufts, windRotor } from './nature.js'

const shore = ['lake', 'park', 'solarPond', 'river', 'resort', 'dam', 'sluice', 'filters', 'treatment', 'screen']
const roads = ['tanker', 'customs', 'crossing', 'road', 'sanitation', 'underpass', 'service', 'truck', 'forecourt', 'carwash', 'busDepot', 'garage', 'airport', 'bus', 'parking', 'ambulance']
const tankYards = ['cryogenic', 'tanks', 'gas', 'heating', 'distillery', 'tanker', 'maintenance', 'silo']

function glazed(k, x, z, w, h, brick = false) {
  const office = k.part('street elevation', x, 0, z)
  office.box(0, h / 2, -4.12, w, h, 8, brick ? 'brick' : '#485f76')
  const storeys = Math.max(1, Math.round(h / 3.3))
  if (!brick) office.box(0, h / 2, 0, w, h, 0.24, office.facade(w, h, '#6d99b3'))
  for (let i = 0; i <= storeys; i++) office.box(0, i * h / storeys, 0, w + 0.09, 0.143, 0.48, brick ? 'concrete' : 'metal')
  each(Math.ceil(w / 1.54), (_, f) => {
    if (!brick) office.box(f * w, h / 2, 0.154, 0.059, h, 0.22, 'steel')
    else each(storeys, (i, u) => {
      office.box(f * w, h * (0.5 + u), 0, 1.09, 1.91, 0.29, '#385465')
      office.box(f * w, h * (0.5 + u), 0.153, 0.04, 1.91, 0.022, 'ivory')
    })
  })
  office.box(0, 3.1, 0.79, Math.min(w, 5.7), 0.151, 1.89, 'metal')
  for (const s of sides) {
    office.box(s * 0.68, 1.49, 0.19, 1.288, 2.96, 0.087, 'glassRoof')
    office.box(s * 0.101, 1.226, 0.29, 0.042, 0.547, 0.061, 'ivory')
  }
}

export function canopy(k, z, solar = false, stripe = '#ca4a32', h = 3.45) {
  const shelter = k.part('loading canopy', 0, 0, z)
  for (const x of [-5.24, -2.39, 2.67, 5.38]) {
    shelter.box(x, h / 2, 0, 0.188, h, 0.196, 'metal')
    shelter.box(x, 0.37, 0, 0.294, 0.74, 0.302, 'concrete')
    for (const s of sides) shelter.rod([x, h - 0.7, 0], [x, h - 0.09, s * 1.65], 0.041, 'steel')
    shelter.box(x, h - 0.084, 0, 0.11, 0.152, 4.65, 'steel')
    shelter.box(x, h - 0.177, 0.98, 0.068, 0.049, 1.31, 'lamp')
  }
  if (solar) {
    for (const s of sides) each(12, (_, f) => pv(shelter, f * 13.92, h - s * 0.166, s * 1.096, 1.148, 2.198, 0.152))
    for (const s of sides) shelter.box(0, h - 0.132 - s * 0.245, s * 1.65, 13.94, 0.098, 0.128, 'steel')
  } else {
    shelter.box(0, h, 0, 13.8, 0.22, 4.69, 'ivory')
    shelter.box(0, h + 0.128, 0, 13.84, 0.067, 4.72, stripe)
  }
}

function tankYard(k, place) {
  const ball = place === 'gas' || place === 'tanks', silo = place === 'silo'
  each(4, (i, f) => {
    const x = f * 17.9, radius = silo ? 2.07 : 1.67, h = place === 'distillery' ? 11.3 : silo ? 8.5 : 5.92
    if (ball) {
      k.oval(x, 3.06, -8, 2.09, 2.09, 2.09, 'ivory')
      for (const s of sides) for (const b of sides) k.box(x + s * 1.29, 1.55, -8 + b * 1.29, 0.159, 3.1, 0.159, 'steel')
    } else {
      k.cyl(x, h * 0.5, -8, radius, radius, h, silo ? 'corrugated' : 'ivory', 36)
      k.cyl(x, h + 0.34, -8, 0.185, radius, 0.69, 'metal', 36)
      each(7, (_, t) => k.ring(x, (t + 0.5) * h, -8, radius, radius, 0.032, 'metal'))
      for (const s of sides) k.box(x + s * 0.27, h / 2, -8 + radius + 0.073, 0.041, h, 0.061, 'steel')
      each(20, (_, t) => k.box(x, (0.5 + t) * h, -8 + radius + 0.073, 0.55, 0.036, 0.042, 'steel'))
    }
  })
  if (silo) k.truss([-10, 6.1, -5.26], [10, 6.1, -5.26], 0.8, 18, 'steel', 0.04)
  else {
    each(3, i => disc(k, 0, 0.59 + i * 0.355, -4.66, 0.133, 23, i === 1 ? 'metal' : 'steel', 'x'))
    rail(k, 0, -3.43, 22, '#e4b133')
  }
}

function waterEdge(k, place, action) {
  const basin = ['treatment', 'filters', 'screen', 'sluice', 'dam'].includes(place)
  const deep = place === 'dam' ? -0.82 : -0.19
  const promenade = action === 'ring'
  const floor = basin || place === 'resort' || promenade || action === 'staff' ? 'granite' : 'dockBoards'
  k.box(-3.8, -0.104, 0, 7.35, 0.208, 42, floor)
  k.box(-0.179, -0.156, 0, 0.121, 0.314, 42, floor === 'granite' ? 'concrete' : 'timber')
  k.box(-22.47, -0.13, 0, 30, 0.256, 73, basin ? 'granite' : 'grass')
  const fish = place === 'solarPond'
  k.water(7.14, deep, 0, 15, 41, false, fish ? { x: -6.02, z: 0 } : undefined)
  k.box(7.12, deep - 0.918, 0, 15, 0.066, 41, fish ? 'pondGravel' : 'rock')
  k.box(32, deep - 0.17, 0, 35, 0.61, 71, 'grass')
  // The field panorama already contains the hills. A low, continuous bank
  // blends the water into it without reusing the vertex-coloured site mesh.
  for (const s of sides) {
    k.box(3.51, deep - 0.12, s * 28.02, 22.18, 0.43, 15.14, 'grass')
    tufts(k, 5.8, deep + 0.061, s * 20.63, 48, 17.3, 0.94, false, s + 5)
    each(32, (i, f) => {
      k.oval(5.37 + f * 18.4, deep - 0.037, s * (20.32 + 0.46 * Math.sin(i * 3.5)), 0.74, 0.321, 0.576, i % 2 ? 'rock' : 'plinth')
    })
  }
  if (basin) {
    k.box(6.88, deep, -5.51, 16, 0.63, 0.365, 'damConcrete')
    k.box(6.54, deep, -9.89, 16, 0.7, 0.365, 'damConcrete')
    rail(k, 5.47, -5.54, 14, '#ebba42')
    for (const x of [3.2, 7.1, 11]) {
      k.box(x, 0, -8, 0.289, 0.61, 14, 'concrete')
      k.box(x, 0.33, -8, 0.489, 0.064, 14, 'metal')
    }
    glazed(k, -5.47, -12, 8.3, 4.22)
    const guard = k.part('bridge guard', -0.219, 0, -3.06)
    guard.parent.rotation.y = Math.PI / 2
    rail(guard, 0, 0, 3.6, '#eaa737')
  } else {
    if (place === 'resort') {
      glazed(k, 0, -13, 12, 3.58)
      for (const x of [-4, 4]) k.gable(x, 3.58, -15, 7.9, 5.33, 1.69, 'roof_tile')
    } else if (promenade) {
      const shelter = k.part('warden post', -3.62, 0, -6.41)
      shelter.box(0, 1.38, 0, 2.9, 2.76, 3, 'ivory')
      shelter.box(0, 0.267, 0, 3, 0.524, 3.12, 'plinth')
      shelter.box(0, 0.99, 0, 3, 0.091, 3.12, teal)
      shelter.box(0, 2.672, 0, 3.38, 0.15, 3.36, teal)
      shelter.box(0, 2.527, 1.61, 2.79, 0.034, 0.07, 'lamp')
      for (const z of [-1.47, -0.471, 0.528, 1.47]) shelter.box(1.488, 1.42, z, 0.084, 2.61, 0.071, 'metal')
      for (const x of [-1.25, -0.74, -0.38]) shelter.box(x, 1.66, 1.536, 0.05, 1.1, 0.067, 'rim')
      shelter.box(0, 1.67, 0, 2.97, 1.17, 3.06, 'windscreen')
      shelter.box(0, 2.82, 0, 3.72, 0.19, 3.32, 'steel')
      for (const x of [-1.41, 0, 1.41]) shelter.box(x, 1.67, 1.54, 0.085, 1.23, 0.063, 'ivory')
      for (const z of [-7.3, -5.2, -2.6, 1.7]) planter(k, -1.75, z, 1.67, 0.39, false)
      k.box(-0.364, 0.014, 0, 0.095, 0.028, 42, 'plinth')
    }
    if (fish) {
      const farm = k.part('pond array', 4.56, -0.29, -5.27)
      canopy(farm, 0, true)
    } else if (place !== 'resort' && !promenade) {
      for (const z of [-3.6, -5.74, -7.4]) {
        const edge = k.part('shallow planting bed', 0.503, deep + 0.011, z)
        edge.parent.rotation.y = Math.PI / 2
        each(5, (i, f) => edge.oval(f * 2.12, -0.09, 0.12 * Math.sin(i * 7), 0.391, 0.155, 0.441, 'rock'))
        tufts(edge, 0, 0.043, 0, 18, 1.78, 0.69)
      }
      const guard = k.part('waterside railing', -0.288, 0, -8.03)
      guard.parent.rotation.y = Math.PI / 2
      rail(guard, 0, 0, 11.12, action === 'reservoir' ? 'timber' : 'metal')
    }
    if (place === 'park') {
      disc(k, 2.19, 1.39, -8.67, 0.127, 2.97, '#7d3829', 'y')
      k.gable(2.14, 2.87, -8.61, 4.65, 4.02, 1.234, 'roof_tile')
      k.box(0.34, 0.047, -8.71, 7.41, 0.346, 3.43, 'timber')
    }
  }
}

function works(k, place) {
  const pit = place === 'pit'
  const site = k.part('structure', 0, 0, -4.2)
  if (pit) {
    k.box(0, -0.11, -2, 50, 0.22, 1.41, 'concrete')
    rail(k, 0, -2.47, 18, orange)
    each(8, (i, u) => disc(site, 12 * u, -0.57, -4.74, 0.291, 11, 'steel', 'z'))
    site.box(0, -2.4, -9.41, 28, 5.98, 0.66, 'concrete')
  } else {
    for (let row = 0; row < 3; row++) {
      site.box(0, 3.3 * (row + 1), -3, 20, 0.257, 5.56, place === 'frame' ? 'steel' : 'concrete')
      each(9, (i, f) => {
        const x = f * 20
        site.box(x, row * 3.3 + 1.66, -0.53, 0.24, 3.34, 0.306, 'steel')
        site.rod([x, row * 3.3, -0.23], [x + 2.2, row * 3.3 + 3.3, -0.23], 0.043, 'metal')
      })
    }
  }
  site.box(-4.49, 6.8, -6.4, 0.423, 13.6, 0.423, '#eeac3e')
  site.truss([-9.58, 12.7, -6.4], [3.53, 12.7, -6.4], 0.81, 13, '#ebae33', 0.069)
  for (const x of [-3.56, 2.56]) cone(k, x, -1.43)
}

function pergola(k) {
  const frame = k.part('rehabilitation terrace', -3.41, 0, 1.98)
  frame.parent.rotation.y = 2.075
  for (const x of [-3.06, 0, 3.06]) {
    for (const s of sides) {
      frame.box(x, 1.353, s*0.978, 0.146, 2.708, 0.146, 'timber')
      frame.box(x, 0.123, s*0.978, 0.216, 0.246, 0.216, 'steel')
      frame.box(x, 2.734, s*0.978, 0.131, 0.21, 2.467, 'wood')
    }
  }
  each(15, (_,f) => frame.box(f*6.88,2.94,0,0.111,0.173,2.94,'timber'))
  for (const s of sides) {
    frame.box(0,2.706,s*1.021,6.89,0.265,0.149,'wood')
    frame.box(0,2.59,s*1.011,6.58,0.093,0.033,'lamp')
    bench(frame,s*1.534,0,2.66,0.56,0.469,'timber','dark')
    for (const y of [0.643,0.71,0.777,0.844]) frame.box(s*1.534,y,-0.24,2.66,0.053,0.106,'timber')
    planter(frame,s*3.921,-0.18,1.24,0.5,true)
  }
  frame.box(0, -0.036, -3.74, 21, 0.118, 3.97, 'grass')
  frame.box(0, 0.037, -1.741, 21, 0.142, 0.213, 'trim')
  for (const x of [-3.31, -1.38, 1.47, 3.72]) tufts(frame,x,0.045,-1.97,10,2.2,0.61)
}

function street(k, place) {
  if (place === 'pergola') pergola(k)
  const row = place === 'market' || place === 'street' || place === 'terrace'
  if (row) {
    glazed(k, 0, -5.56, 19, 6.5, true)
    each(6, (i, f) => {
      const x = f * 15
      k.box(x, 2.63, -4.53, 2.48, 0.147, 1.87, i % 2 ? '#cb774d' : '#3b787b').rotation.x = 0.231
      k.box(x, 2.33, -3.606, 2.48, 0.238, 0.053, i % 2 ? '#cb774d' : '#3b787b')
      bench(k, x, -3.27, 2.07, 0.81, 0.84, 'timber')
    })
  } else {
    glazed(k, -4.82, -10.5, 21, place === 'courtyard' ? 22 : 12.78, place === 'brick' || place === 'dormitory')
    if (place === 'plaza') {
      const wing = k.part('entrance colonnade', -8.3, 0, -4.9)
      wing.parent.rotation.y = Math.PI / 2
      glazed(wing, 0, 0, 10, 11.73)
      for (const x of [-6.85, -1.6, 4.33]) {
        k.box(x, 1.72, -7.91, 0.47, 3.44, 0.47, 'metal')
        k.box(x, 1.74, -7.663, 0.058, 2.87, 0.02, 'lamp')
      }
      k.box(-1.26, 3.51, -8.44, 14.15, 0.187, 4.2, 'steel')
    }
    if (place === 'courtyard') {
      glazed(k, 8.68, -10.5, 9, 22)
      k.box(2.87, 5.5, -9.74, 4.87, 2.71, 2.87, '#517183')
    }
    for (const s of sides) planter(k, s * 4.42, -4.58, 4.17, 0.437, place === 'plaza')
    for (let i = 0; i < 3; i++) k.box(0, 0.064 + i * 0.13, -8.61 - i * 0.37, 24, 0.126, 0.37, 'granite')
  }
}

export function exterior(k, place, action) {
  if (shore.includes(place)) return waterEdge(k, place, action)
  const wild = ['tea', 'orchard', 'solar', 'wind', 'garden', 'villas', 'stadium'].includes(place)
  const mat = roads.includes(place) ? 'asphalt' : wild ? 'grass' : tankYards.includes(place) ? 'concrete' : 'granite'
  k.box(0, -0.097, place === 'pit' ? 27.1 : 0, 75, 0.194, 57, mat)
  if (place === 'tea' || place === 'orchard') return
  if (roads.includes(place)) {
    for (const z of [-2.55, -5.78]) k.box(0, 0.002, z, 30, 0.004, 0.085, 'marking')
    each(10, (_, f) => k.box(f * 28, 0.003, -4.12, 1.34, 0.004, 0.084, 'marking'))
  }
  if (tankYards.includes(place)) return tankYard(k, place)
  if (['pit', 'construction', 'frame'].includes(place)) return works(k, place)
  if (['plaza', 'courtyard', 'dormitory', 'street', 'market', 'terrace', 'brick', 'pergola'].includes(place)) return street(k, place)
  if (['solar', 'carport', 'wind', 'storage', 'substation'].includes(place)) {
    if (place === 'carport') {
      canopy(k, -0.96, true)
      windRotor(k, -3.48, -15, 4.51)
      windRotor(k, 3.94, -16.19, 5.13)
      // The driver crosses a painted pedestrian buffer, leaving a clear
      // service aisle between the dispenser and the car.
      for (const z of [-2.71, 0.297]) {
        k.box(1.426, 0.004, z, 5.329, 0.007, 0.091, 'marking')
        k.box(1.426, 0.005, z + 0.11, 5.329, 0.007, 0.095, teal)
      }
      each(12, (_, f) => {
        k.box(1.5 + f * 5.16, 0.006, 0.824, 0.085, 0.005, 0.829, '#dedbbf').rotation.y = 0.51
      })
      for (const x of [-2.8, 1.48]) {
        k.box(x, 0.016, -3.1, 3.67, 0.035, 0.21, 'steel')
        each(33, (_, f) => k.box(x + f * 3.61, 0.035, -3.1, 0.037, 0.005, 0.16, 'ink'))
      }
    }
    if (place === 'solar' || place === 'carport') {
      for (const z of [-4.52, -8.18, -11.84]) each(14, (i, f) => {
        const x = f * 17.15
        pv(k, x, 0.95, z, 1.217, 2.31, 0.33)
        k.box(x, 0.455, z, 0.082, 0.91, 0.082, 'metal')
      })
    } else if (place === 'wind') {
      windRotor(k, -3.97, -15, 9.48)
      windRotor(k, 6.74, -25.4, 12.67)
    } else {
      for (const x of [-4, 3.17]) {
        k.box(x, 1.43, -5, 6.18, 2.86, 2.49, 'corrugated')
        each(6, (_, f) => k.box(x + f * 6, 1.41, -3.693, 0.072, 2.81, 0.106, 'steel'))
      }
    }
  } else if (['garden', 'villas', 'roofGarden', 'sculpture', 'campus', 'rooftop'].includes(place)) {
    if (place === 'rooftop' || place === 'roofGarden') {
      rail(k, 0, -5.9, 19)
      k.box(0, 0.23, -6.21, 24, 0.46, 0.34, 'concrete')
      for (const s of sides) {
        k.box(s*5.86, 0.23, 0, 0.25, 0.46, 12.2, 'concrete')
        const edge = k.part('roof railing',s*5.72,0,0)
        edge.parent.rotation.y = Math.PI / 2
        rail(edge,0,0,11.83)
        k.box(0,0.009,s*2.945,11.74,0.016,0.176,'rackGrille')
      }
      if (place === 'rooftop') {
        for (const x of [-4.82, 4.49]) {
          k.box(x,1.169,-3.723,1.43,2.338,1.05,'corrugated')
          k.box(x,2.386,-3.723,1.569,0.122,1.134,'metal')
          for (let i=0;i<9;i++) k.box(x,0.34+i*0.11,-3.173,1.17,0.038,0.097,'steel')
        }
      }
    }
    if (place === 'villas') {
      glazed(k, -4, -11, 9, 3.61)
      k.gable(-4, 3.69, -13.79, 10.13, 6.39, 2.51, 'roof_tile')
    } else if (place !== 'rooftop') glazed(k, -4.51, -9.32, 11.72, place === 'roofGarden' ? 14 : 4.24, place === 'campus')
    if (place !== 'rooftop') planter(k, 0, -3.11, 5.1, 0.42, true)
  } else if (['crossing', 'road', 'underpass'].includes(place)) {
    each(11, (_, f) => k.box(f * 11, 0.006, -5.06, 0.44, 0.004, 3.31, 'marking'))
    for (const x of [-4, 3.4]) {
      disc(k, x, 1.71, -5.82, 0.078, 3.42, 'steel', 'y')
      k.box(x, 3.31, -5.81, 0.371, 1.09, 0.361, 'dark')
      each(3, i => disc(k, x, 3.65 - i * 0.346, -5.603, 0.134, 0.074, i === 0 ? 'beaconRed' : 'ink'))
    }
    if (place === 'underpass') {
      k.box(0, 4.71, -4, 29, 0.976, 7, 'concrete')
      for (const x of [-5.4, 5.41]) k.box(x, 2.26, -4, 1.26, 4.58, 5.34, 'concrete')
    }
  } else if (place === 'stadium') {
    k.box(0, 0.005, -5.81, 39, 0.01, 6.9, 'track')
    each(7, (_, f) => k.box(0, 0.014, -5.81 + f * 6.9, 39, 0.01, 0.059, 'marking'))
    each(9, i => {
      k.box(0, 0.45 * i, -9.71 - i * 0.77, 43, 0.73, 0.77, 'concrete')
      each(42, (_, f) => k.box(f * 34, 0.45 * i + 0.62, -9.75 - i * 0.77, 0.55, 0.54, 0.394, i % 4 ? '#3f7889' : '#e69f4e'))
    })
  } else {
    const open = ['port', 'airport', 'hangar'].includes(place)
    if (!open) canopy(k, -2.55, place === 'busDepot', place === 'ambulance' ? 'fire' : teal)
    k.box(-3.66, 2.611, -11.07, 15, 5.222, 5.08, 'corrugated')
    each(4, (_, u) => k.box(-3.66 + u * 15, 1.935, -8.47, 3.21, 3.87, 0.11, '#425a66'))
    if (place === 'port') {
      k.truss([-8, 6.8, -6], [8, 6.8, -6], 1.22, 14, orange, 0.106)
      for (const x of [-5.75, 3.86]) k.box(x, 3.71, -6, 0.4, 7.42, 0.4, orange)
    }
    if (place === 'forecourt' || place === 'truck') glazed(k, 0, -7.9, 11, 3.7)
  }
}
