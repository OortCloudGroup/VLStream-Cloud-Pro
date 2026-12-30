import * as THREE from 'three'

export const waterColors = { day: '#175461', night: '#13435a', blueprint: '#194b83' }

// Foam stretches down the chute, then breaks into eddies in the stilling
// basin. Use the scene's standard lighting, shadows and tone mapping here.
function chuteMaterial(mat) {
  const clock = mat.userData.flowTime ??= { value: 0 }
  mat.roughness = 0.42
  mat.onBeforeCompile = shader => {
    shader.uniforms.uCurrent = clock
    shader.vertexShader = 'varying vec2 vChute;\n' + shader.vertexShader.replace(
      '#include <uv_vertex>', '#include <uv_vertex>\n vChute = uv;',
    )
    shader.fragmentShader = `
      uniform float uCurrent;
      varying vec2 vChute;
      float waterHash(vec2 p) {
        vec3 n = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
        n += dot(n, n.yzx + 33.33);
        return fract((n.x + n.y) * n.z);
      }
      float eddy(vec2 p) {
        vec2 g = floor(p), f = fract(p);
        f = f * f * (3.0 - 2.0 * f);
        return mix(mix(waterHash(g), waterHash(g + vec2(1,0)), f.x),
          mix(waterHash(g + vec2(0,1)), waterHash(g + vec2(1,1)), f.x), f.y);
      }
    ` + shader.fragmentShader.replace('#include <color_fragment>', `
      #include <color_fragment>
      float y = vChute.y;
      float t = uCurrent * 0.47;
      float basin = smoothstep(0.26, 0.59, y);
      vec2 p = vec2(vChute.x * 19.0, y * 6.0 + basin * 8.0 - t * 7.0);
      float surge = eddy(p * 0.47 + vec2(t * 0.35, 0.0));
      p.x += (surge - 0.5) * (1.32 + basin * 4.0);
      float whirl = eddy(p) * 0.55 + eddy(p * 2.58 - vec2(t, t * 2.5)) * 0.29 + eddy(p * 6.84) * 0.16;
      float rim = smoothstep(0.39, 0.50, abs(fract(vChute.x) - 0.5));
      float foam = smoothstep(0.48, 0.84, whirl + (surge - 0.5) * 0.25 + rim * 0.14 + basin * 0.27);
      float tail = eddy(vec2(vChute.x * 41.0, y * 108.0 - t * 15.0));
      float trail = smoothstep(0.626, 0.954, y + 0.084 * (surge - 0.5) + 0.036 * rim);
      if (trail > 0.42 * whirl + 0.58 * tail) discard;
      vec3 aerated = mix(vec3(0.017, 0.11, 0.14), vec3(0.11, 0.31, 0.36), whirl);
      vec3 churn = mix(aerated, vec3(0.89, 0.99, 1.0), foam * (1.0 - basin * tail * 0.54));
      diffuseColor.rgb *= mix(churn, vec3(0.018, 0.096, 0.128), trail);
    `)
  }
}

// The same patch of shallows must stay clear as reflections switch on and off.
export function applyShallows(shader) {
  const caustics = shader.uniforms.time ? `
    vec2 p = vShoal * 10. + vec2(time * 0.53, -time * 0.27);
    p += 1.6 * sin(p.yx * 0.77 + time * 0.65 + cos(p * 0.54));
    float beams = abs(sin(p.x + p.y) + 0.8 * cos(p.y - p.x) + 0.57 * sin(1.6 * p.y + time));
    float light = (1. - smoothstep(0., 0.39, beams)) * (1. - shoalDepth);
    gl_FragColor.rgb += (light * 0.46 / size + 0.028) * sunColor * vec3(0.95, 0.91, 0.64);
    gl_FragColor.a += 0.11 * light;
  ` : ''
  shader.vertexShader = 'attribute vec2 shoal; varying vec2 vShoal;\n' +
    shader.vertexShader.replace('void main() {', 'void main() {\n vShoal = shoal;')
  shader.fragmentShader = 'varying vec2 vShoal;\n' +
    shader.fragmentShader.replace('#include <tonemapping_fragment>', `
      vec2 bank = vShoal + 0.14 * sin(3.4 * vShoal.yx + vShoal.xy);
      float shoalDepth = smoothstep(1.20, 3.02, length(bank));
      gl_FragColor.a *= mix(0.28, 1.0, shoalDepth);
      ${caustics}
      #include <tonemapping_fragment>
    `)
}

export function assetBase() {
  const base = (typeof import.meta !== 'undefined' && import.meta.env?.BASE_URL) || '/bus/vls-ui/'
  return base.endsWith('/') ? base : `${base}/`
}

const offline = new Map()
export function loadOfflineTexture(path, onReady, onFailure) {
  if (typeof document === 'undefined' || typeof Image === 'undefined' || typeof THREE.TextureLoader !== 'function') return
  const url = assetBase() + 'bim-assets/textures/' + path
  let entry = offline.get(url)
  if (!entry) {
    entry = {}
    offline.set(url, entry)
    entry.pending = new THREE.TextureLoader().loadAsync(url).then(texture => {
      texture.wrapS = texture.wrapT = path === 'broadleaf.webp' ? THREE.ClampToEdgeWrapping : THREE.RepeatWrapping
      if (['meadow.webp', 'pond-gravel.webp', 'rice-paddies.webp', 'manicured-lawn.webp',
        'campus-green.webp', 'terrace-view.webp', 'hill-country.webp'].includes(path)) texture.wrapS = texture.wrapT = THREE.MirroredRepeatWrapping
      texture.colorSpace = /diff\.jpg$|\.webp$/.test(path) ? THREE.SRGBColorSpace : THREE.NoColorSpace
      texture.anisotropy = 8
      entry.texture = texture
      return texture
    }).catch(() => { offline.delete(url); return null })
  }
  if (entry.texture) onReady(entry.texture)
  else return entry.pending.then(texture => texture ? onReady(texture) : onFailure?.())
}

function solidPixel() {
  const texture = new THREE.DataTexture(new Uint8Array([255, 255, 255, 255]), 1, 1)
  texture.needsUpdate = true
  return texture
}

function waveNormal() {
  const size = 64, pixels = new Uint8Array(size * size * 4)
  for (let row = 0; row < size; row++) for (let col = 0; col < size; col++) {
    const angle = Math.PI * 2 / size, crest = (row * 3 + col * 2) * angle
    const index = (row * size + col) * 4
    pixels[index] = 128 + 29 * Math.cos(crest) + 17 * Math.sin(col * angle * 5)
    pixels[index+1] = 128 + 25 * Math.cos(crest) + 13 * Math.cos(row * angle * 6)
    pixels[index+2] = 248; pixels[index+3] = 255
  }
  const texture = new THREE.DataTexture(pixels, size, size)
  texture.wrapS = texture.wrapT = THREE.RepeatWrapping; texture.magFilter = texture.minFilter = THREE.LinearFilter
  texture.needsUpdate = true
  return texture
}

function atlas(width, height, paint) {
  const canvas = globalThis.document?.createElement?.('canvas')
  if (!canvas) return solidPixel()
  canvas.width = width
  canvas.height = height
  const brush = canvas.getContext?.('2d')
  if (!brush) return solidPixel()
  let seed = 72343
  const random = () => (seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0) / 4294967296
  const rect = (color, x, y, w, h) => {
    brush.fillStyle = color
    brush.fillRect(x, y, w, h)
  }
  paint(brush, rect, random)
  const texture = new THREE.CanvasTexture(canvas)
  texture.wrapS = texture.wrapT = THREE.RepeatWrapping
  texture.colorSpace = THREE.SRGBColorSpace
  texture.anisotropy = 4
  return texture
}

function windows(lights = 0) {
  return atlas(1024, 512, (brush, rect, random) => {
    rect(lights ? '#010407' : '#29475a', 0, 0, 1024, 512)
    for (let skip = 0; skip < lights * 17; skip++) random()
    for (let row = 0; row < 8; row++) {
      const y = row * 64
      let lit, warm
      for (let col = 0; col < 16; col++) {
        if (!col || random() < 0.46) { lit = random() < 0.63; warm = random() < 0.72 }
        const x = col * 64
        if (lights && !lit) continue
        const pane = brush.createLinearGradient(0, y, 12, y + 54)
        pane.addColorStop(0, lights ? warm ? '#ffce82' : '#b8e5fa' : '#b1d5e7')
        pane.addColorStop(0.35, lights ? warm ? '#df9651' : '#86b0ca' : '#6996aa')
        pane.addColorStop(1, lights ? '#312a2b' : '#375666')
        rect(pane, x + 2, y + 2, 60, 51)
        rect(lights ? warm ? '#fff0c9' : '#e4f7ff' : '#bed2dc', x + 6, y + 6, 48, lights ? 3 : 1)
        rect(lights ? '#1b2127' : '#35576c', x + 31, y, 2, 54)
        if (!lights) {
          rect('#b1c5cf', x, y, 1.5, 64)
          rect('#748e9f', x, y + 54, 64, 2)
        }
        // Roller blinds, worktops and irregular reflected panes break the repeated grid.
        if (random() < 0.36) rect(lights ? '#624f42' : '#849ba8', x + 3, y + 2, 58, 6 + random() * 24)
        rect('rgba(10,22,34,0.52)', x + random() * 36, y + 34, 18, 18)
        rect('rgba(12,30,42,0.45)', x + 2, y + 45, 60, 4)
        rect('rgba(8,27,48,' + random() * (lights ? 0.24 : 0.42) + ')', x + 2, y + 2, 60, 50)
      }
    }
  })
}

function flagstones() {
  return atlas(512, 512, (brush, rect, random) => {
    rect('#696e6f', 0, 0, 512, 512)
    for (let row = 0; row < 4; row++) {
      for (let col = 0; col < 2; col++) {
        const x = col * 256, y = row * 128, value = 154 + Math.floor(random() * 18)
        rect('#cacbc6', x + 1, y + 1, 255, 127)
        rect('rgb(' + (value + 3) + ',' + value + ',' + (value - 6) + ')', x + 2, y + 2, 254, 126)
      }
    }
    for (let i = 0; i < 55000; i++) {
      rect(i % 3 ? '#faf6e944' : '#2533355a', random() * 512, random() * 512, 1 + random(), 1.3)
    }
  })
}

const finishes = {
  contact(brush, rect) {
    const falloff = brush.createRadialGradient?.(64, 64, 0, 64, 64, 64)
    if (!falloff) return
    falloff.addColorStop(0, '#101d28')
    falloff.addColorStop(0.52, 'rgba(14,29,38,.6)')
    falloff.addColorStop(1, 'rgba(14,29,38,0)')
    rect(falloff, 0, 0, 128, 128)
  },
  timber(brush, rect, random) {
    rect('#c28f62', 0, 0, 128, 128)
    for (let i = 0; i < 240; i++) rect(i % 2 ? '#a4755055' : '#eec99550', random() * 128, random() * 128, 60, 1)
    for (let y = 0; y < 128; y += 16) rect('#906044', 0, y, 128, 1)
  },
  rackGrille(brush, rect) {
    rect('#354550', 0, 0, 128, 128)
    for (let row = 0; row < 24; row++) for (let col = 0; col < 18; col++)
      rect('#101e25', col * 7 + (row % 2) * 3, row * 5, 4, 3)
  },
  streetPool(brush, rect) {
    const glow = brush.createRadialGradient?.(64, 64, 0, 64, 64, 64)
    if (!glow) return
    glow.addColorStop(0, '#ffeacd')
    glow.addColorStop(0.36, 'rgba(255,227,188,.46)')
    glow.addColorStop(0.74, 'rgba(255,211,152,.11)')
    glow.addColorStop(1, 'rgba(250,192,112,0)')
    rect(glow, 0, 0, 128, 128)
  },
  antiStaticFloor(brush, rect) {
    rect('#4e6270', 0, 0, 128, 128); rect('#acb7bc', 2, 2, 124, 124)
    for (const x of [5, 121]) for (const y of [5, 121]) rect('#69747a', x, y, 2, 2)
  },
  stainless(brush, rect) {
    rect('#ced5d7', 0, 0, 128, 128)
    for (let y = 0; y < 128; y++) {
      const tone = Math.round(190 + Math.sin(y * 9.74) * 9 + 8 * Math.cos(y * 1.13))
      rect(`rgb(${tone},${tone + 8},${tone + 11})`, 0, y, 128, 1)
    }
  },
  solarPanel(brush, rect) {
    rect('#bdcbd0', 0, 0, 128, 128)
    rect('#142d52', 2, 2, 124, 124)
    for (let row = 0; row < 8; row++)
      for (let col = 0; col < 6; col++) {
        const x = 3 + col * 20.5,
          y = 3 + row * 15.3
        rect((row + col) % 3 ? '#244973' : '#335786', x, y, 19.5, 14.4)
        rect('#92a4b5', x + 9, y, 1, 14.4)
      }
  },
  corrugated(brush, rect) {
    for (let x = 0; x < 128; x += 8) {
      const rib = brush.createLinearGradient(x, 0, x + 8, 0)
      ;['#8a989c', '#dae2df', '#f2f3ed', '#a5b2b4'].forEach((col, index) => rib.addColorStop(index / 3, col))
      rect(rib, x, 0, 8, 128)
    }
    for (let y = 4; y < 128; y += 59) for (let x = 4; x < 128; x += 16) rect('#78888c', x, y, 1, 2)
  },
  brick(brush, rect, random) {
    rect('#c6a99a', 0, 0, 128, 128)
    for (let row = 0; row < 12; row++)
      for (let col = -1; col < 6; col++)
        rect(
          `hsl(${11 + random() * 8} 37% ${36 + random() * 18}%)`,
          col * 26 + (row % 2) * 13,
          row * 10.7,
          24.8,
          9.4,
        )
  },
  pitch(brush, rect) {
    for (let index = 0; index < 8; index++) rect(index % 2 ? '#528456' : '#669664', index * 16, 0, 16, 128)
  },
  track(brush, rect, random) {
    rect('#b46150', 0, 0, 128, 128)
    for (let index = 0; index < 1600; index++) rect('#cc8264', random() * 128, random() * 128, 1, 1)
  },
  asphalt(brush, rect, random) {
    rect('#58616a', 0, 0, 128, 128)
    for (let index = 0; index < 3200; index++)
      rect(index % 2 ? '#525b60' : '#727a7d', random() * 128, random() * 128, 1, 1)
  },
  tile(brush, rect, random) {
    rect('#adb2b2', 0, 0, 128, 128)
    for (let index = 0; index < 128; index += 32) {
      for (let j = 0; j < 128; j += 32) {
        const tone = 192 + Math.floor(random() * 12)
        rect('rgb(' + tone + ',' + (tone + 1) + ',' + (tone - 2) + ')', index, j, 31, 31)
      }
    }
  },
  carpet(brush, rect, random) {
    rect('#465963', 0, 0, 128, 128)
    for (let i = 0; i < 2400; i++) rect(i % 2 ? '#516672' : '#3a505f', random() * 128, random() * 128, 4, 1)
  },
  hazard(brush, rect) {
    rect('#f9c54b', 0, 0, 128, 128)
    brush.rotate(-Math.PI / 4)
    for (let x = -128; x < 192; x += 20) rect('#29333a', x, 0, 9, 192)
  },
  crabPondBottom(brush, rect, random) {
    rect('#447362', 0, 0, 128, 128)
    for (let index = 0; index < 700; index++) {
      const x = random() * 128,
        y = random() * 128
      brush.strokeStyle = index % 3 ? '#557f54' : '#274f48'
      brush.beginPath()
      brush.moveTo(x, y)
      brush.quadraticCurveTo(x + 4, y - 3, x + 2, y - 8)
      brush.stroke()
    }
  },
  ripple(brush, rect, random) {
    rect('#9bb7ba', 0, 0, 128, 128)
    for (let i = 0; i < 1050; i++) {
      const tone = i % 7 === 0 ? '#d7e4e4' : i % 3 ? '#accccc' : '#728f96'
      rect(tone, random() * 128, random() * 128, 1 + random() * 5, 0.74)
    }
  },
}
const colors = {
  studioFloor: '#384755',
  reeds: '#ffffff',
  pondGravel: '#ffffff',
  netRipple: '#d9efef',
  riceFields: '#bcc6b4',
  lawn: '#eaf1de', gardenView: '#ffffff', fieldView: '#ffffff',
  dockBoards: '#ffffff',
  granite: '#ffffff',
  yard: '#c9d2d6',
  workwear: '#ffffff',
  autoPearl: '#d6dde0', autoBlue: '#225976', autoSlate: '#52687b', windscreen: '#1c3447',
  rim: '#abb7c2', sidewall: '#191c20',
  wetShell: '#ffffff',
  carpet: '#ffffff',
  contact: '#080f19', foliage: '#e4f2d4', timber: '#ffffff', trim: '#d9dfdf',
  cliff: '#898577', rock: '#bcb2a4', soil: '#836346', paving: '#e0ded6', roof_tile: '#e3cec4',
  rackGrille: '#b4c5d0', bankTurf: '#526c39', boardwalk: '#624936', penstock: '#416951',
  damConcrete: '#8e9288', whitewater: '#d3e8e9', spillway: '#effbff', quayOrange: '#e6752c',
  crownLed: '#b5c6ce', streetPool: '#ffffff', antiStaticFloor: '#d2d9de',
  concrete: '#ced1c7',
  plinth: '#829799',
  ivory: '#f1edde',
  dark: '#283a47',
  steel: '#778c9a',
  metal: '#c3d1d2',
  stainless: '#edf0f3',
  factoryRoof: '#91b4bb',
  corrugated: '#d3ded8',
  brick: '#ffffff',
  wood: '#ac815a',
  rust: '#b2603d',
  steam: '#dd833d',
  industrialWater: '#328cb1',
  gas: '#efc45b',
  fire: '#cf5545',
  asphalt: '#777f89',
  marking: '#f9f5da',
  hazard: '#ffffff',
  solarPanel: '#ffffff',
  grass: '#69925c',
  terrain: '#ffffff',
  leaf: '#284626',
  leafLight: '#385930',
  earth: '#a69068',
  sand: '#e4cfa2',
  pitch: '#ffffff',
  track: '#ffffff',
  crabPondBottom: '#ffffff',
  water: waterColors.day,
  pondWater: waterColors.day,
  glassRoof: '#9bd7df',
  greenhouseGlass: '#c0ece1',
  guardGlass: '#8cb8bc',
  shieldGlass: '#c18935',
  tile: '#e3e9e3',
  lamp: '#fff0c7',
  beaconCyan: '#86f4fd',
  beaconGreen: '#34d399',
  beaconAmber: '#ffb74e',
  beaconRed: '#fa524a',
  display: '#235168',
  ink: '#25343e',
  olive: '#777c4d',
  orange: '#e98b57',
  cobalt: '#487ea2',
  chalk: '#f6f4e4',
}

export function createMaterialLibrary(themeId = 'night') {
  const resources = new Set(), loading = new Set(),
    styles = new Map(),
    lines = new Map(),
    outlines = new Set(),
    mats = {}
  let serial = 0,
    active
  const own = (value) => (resources.add(value), value)
  const glassMap = own(windows()),
    litMaps = [1, 2, 3, 4].map((index) => own(windows(index)))
  const textures = Object.fromEntries(
    Object.entries(finishes).map(([name, paint]) => [name, own(atlas(128, 128, paint))]),
  )
  function styled(name, color, options = {}, glow = 0, body = true) {
    const mat = own(new THREE.MeshStandardMaterial({ color, ...options }))
    mat.name = name
    mat.forceSinglePass = true
    styles.set(mat, {
      color: mat.color.clone(),
      emissive: mat.emissive.clone(),
      opacity: mat.opacity,
      map: mat.map,
      normalMap: mat.normalMap,
      lit: mat.emissiveMap,
      transparent: mat.transparent,
      glow,
      body,
    })
    return mat
  }
  for (const [name, color] of Object.entries(colors)) {
    const glass = /Glass|glassRoof/.test(name),
      water = name === 'water' || name === 'pondWater',
      light = /^(beacon|lamp|display|crownLed|streetPool)/.test(name),
      metallic = /steel|metal|solarPanel|factoryRoof|corrugated/.test(name)
    mats[name] = styled(
      name,
      color,
      {
        map: textures[water ? 'ripple' : { steel: 'corrugated', factoryRoof: 'corrugated' }[name] || name] || null,
        metalness: name === 'stainless' ? 0.75 : name === 'antiStaticFloor' ? 0.25 : metallic ? 0.48 : glass ? 0.24 : 0.04,
        roughness: name === 'stainless' ? 0.276 : name === 'tile' || name === 'antiStaticFloor' ? 0.36 : water ? 0.19 : glass ? 0.14 : metallic ? 0.36 : 0.76,
        transparent: glass || water,
        opacity: name === 'guardGlass' ? 0.083 : name === 'shieldGlass' ? 0.122 : glass ? 0.43 : water ? 0.65 : 1,
        bumpMap: water ? textures.ripple : null,
        normalMap: water ? own(waveNormal()) : null,
        bumpScale: water ? 0.13 : 0,
        side: THREE.DoubleSide,
        emissive: light ? color : water ? '#126473' : '#000000',
      },
      light ? 1.35 : water ? 0.22 : 0,
      !light && !water,
    )
  }
  function bind(mat, slot, path) {
    const task = loadOfflineTexture(path, texture => {
      const style = styles.get(mat)
      if (!style) return
      style[slot] = texture
      apply(mat, style)
    })
    if (task) {
      loading.add(task)
      task.finally(() => loading.delete(task))
    }
  }
  const sets = { concrete: 'concrete', plinth: 'concrete', asphalt: 'asphalt', grass: 'grass', terrain: null,
    lawn: null, yard: null, gardenView: null, fieldView: null,
    rock: 'rock', cliff: 'rock', soil: 'soil', earth: 'soil', corrugated: 'corrugated', factoryRoof: 'corrugated',
    steel: 'corrugated', paving: 'paving', brick: 'brick', roof_tile: 'roof_tile',
    bankTurf: 'grass', damConcrete: 'concrete', water: null, pondWater: null, foliage: null, pondGravel: null, dockBoards: null, riceFields: null, granite: null }
  for (const [name, set] of Object.entries(sets)) {
    const mat = mats[name]
    Object.defineProperty(mats, name, { enumerable: true, configurable: true, get() {
      Object.defineProperty(mats, name, { enumerable: true, value: mat })
      mat.normalScale.setScalar(name === 'cliff' ? 1.05 : name === 'water' || name === 'pondWater' ? 0.44 : 0.65)
      if (set) {
        bind(mat, 'map', `${set}/diff.jpg`); bind(mat, 'normalMap', `${set}/nor.jpg`); bind(mat, 'roughnessMap', `${set}/rough.jpg`)
      } else if (name === 'lawn') {
        bind(mat, 'map', 'manicured-lawn.webp')
        bind(mat, 'normalMap', 'grass/nor.jpg')
        // Keep the central plot clear. Pathways and low shrub beds belong to
        // the park outside the perimeter drive, on the same world UV grid.
        const park = { value: null }, meadow = { value: null }
        for (const [image, uniform] of [['campus-green.webp', park], ['meadow.webp', meadow]]) {
          const task = loadOfflineTexture(image, map => { uniform.value = map })
          if (task) {
            loading.add(task)
            task.finally(() => loading.delete(task))
          }
        }
        mat.onBeforeCompile = shader => {
          shader.uniforms.uPark = park
          shader.uniforms.uMeadow = meadow
          shader.fragmentShader = 'uniform sampler2D uPark, uMeadow;\n' + shader.fragmentShader.replace('#include <map_fragment>', `
            #ifdef USE_MAP
              vec2 p = vMapUv;
              float boundary = max(abs(p.x) / 1.99, abs(p.y) / 1.35);
              vec2 parkUV = mat2(0.274, 0.115, -0.115, 0.274) * p + vec2(0.53, 0.11);
              parkUV += sin(p.yx * 1.11) * 0.039;
              vec3 shrubs = texture2D(uPark, parkUV).rgb;
              vec3 cut = texture2D(map, p).rgb;
              float edge = smoothstep(0.72, 1.2, boundary + 0.08 * sin(2.0 * p.y) * sin(3.8 * p.x));
              float belt = 1.0 - smoothstep(1.64, 3.2, boundary);
              vec3 verge = texture2D(uMeadow, mat2(0.21, -0.12, 0.12, 0.21) * p + sin(p.yx * 0.73) * 0.083).rgb;
              float rough = 0.18 + 0.82 * smoothstep(0.87, 1.8, boundary);
              vec3 turf = mix(cut, verge * vec3(1.11, 0.87, 1.28), rough * step(0.001, verge.g));
              vec3 field = mix(turf, shrubs, edge * (0.05 + belt * 0.42) * step(0.001, shrubs.g));
              float lawnLuma = dot(field, vec3(0.2126, 0.7152, 0.0722));
              diffuseColor.rgb *= mix(field, vec3(lawnLuma), 0.32) * vec3(1.01, 0.97, 1.27);
            #endif
          `)
          shader.vertexShader = shader.vertexShader.replace('#include <uv_vertex>', `
            #include <uv_vertex>
            #ifdef USE_NORMALMAP
              vNormalMapUv *= 12.0;
            #endif
          `)
        }
      } else if (name === 'yard') {
        bind(mat, 'map', 'yard-slab.webp')
        bind(mat, 'normalMap', 'concrete/nor.jpg')
        mat.normalScale.setScalar(0.213)
        mat.roughness = 0.73
      } else if (name === 'gardenView' || name === 'fieldView') {
        bind(mat, 'map', name === 'gardenView' ? 'terrace-view.webp' : 'hill-country.webp')
      } else if (name === 'granite') {
        styles.get(mat).map = mat.map = own(flagstones())
        mat.roughness = 0.49
        mat.bumpMap = mat.map
        mat.bumpScale = 0.002
      } else if (name === 'pondGravel') bind(mat, 'map', 'pond-gravel.webp')
      else if (name === 'dockBoards') bind(mat, 'map', 'dock-boards.webp')
      else if (name === 'riceFields') bind(mat, 'map', 'rice-paddies.webp')
      else if (name === 'foliage') bind(mat, 'map', 'broadleaf.webp')
      else if (name === 'terrain') {
        bind(mat, 'map', 'meadow.webp')
        bind(mat, 'normalMap', 'grass/nor.jpg')
        // The meadow provides broad variations. Sample the grass normals at
        // the much finer scale of the blades, without changing shared textures.
        mat.onBeforeCompile = shader => {
          shader.fragmentShader = shader.fragmentShader.replace('#include <map_fragment>', `
            #include <map_fragment>
            #ifdef USE_MAP
              float luma = dot(diffuseColor.rgb, vec3(0.22, 0.66, 0.12));
              diffuseColor.rgb = mix(diffuseColor.rgb, vec3(luma), 0.48) * vec3(1.21, 0.9, 1.29);
            #endif
          `)
          shader.vertexShader = shader.vertexShader.replace('#include <uv_vertex>', `
            #include <uv_vertex>
            #ifdef USE_MAP
              vMapUv += vec2(0.46, 0.51) + 0.061 * sin(vMapUv.yx * vec2(7.0, 5.0));
            #endif
            #ifdef USE_NORMALMAP
              vNormalMapUv *= 35.0;
            #endif
          `)
        }
      } else bind(mat, 'normalMap', 'waternormals.jpg')
      return mat
    } })
  }
  function apply(mat, style) {
    const fixture = /^(beacon|lamp|display|crownLed)/.test(mat.name)
    const blue = active === 'blueprint' && (style.body || fixture)
    mat.wireframe = blue && (fixture || mat.name === 'glassRoof')
    mat.color.copy(style.color)
    if (blue) mat.color.set(mat.wireframe ? '#78bbf5' : '#0f3b82')
    mat.map = blue ? null : style.map
    mat.normalMap = blue ? null : style.normalMap || null
    mat.roughnessMap = blue ? null : style.roughnessMap || null
    mat.emissiveMap = blue ? null : style.lit
    mat.transparent = blue || style.transparent
    mat.opacity = blue ? (mat.wireframe ? 0.68 : 0.46) : style.opacity
    mat.depthWrite = !mat.transparent
    mat.emissiveIntensity = blue ? 0 : active === 'day' ? Math.min(0.1, style.glow * 0.06) : style.glow
    mat.emissive.copy(style.emissive)
    if (mat.name.startsWith('auto') || mat.name === 'rim' || mat.name === 'windscreen') {
      mat.metalness = mat.name === 'rim' ? 0.74 : mat.name === 'windscreen' ? 0.29 : 0.26
      mat.roughness = mat.name === 'windscreen' ? 0.095 : 0.24
      mat.envMapIntensity = mat.name === 'windscreen' ? 1.68 : 1.15
    }
    if (mat.name === 'riceFields') {
      mat.onBeforeCompile = shader => {
        shader.vertexShader = shader.vertexShader.replace('#include <uv_vertex>', `
          #include <uv_vertex>
          #ifdef USE_MAP
            vMapUv += vec2(0.53, 0.46);
          #endif
        `)
        shader.fragmentShader = shader.fragmentShader.replace('#include <map_fragment>', `
          #include <map_fragment>
          float brightness = dot(diffuseColor.rgb, vec3(0.2126, 0.7152, 0.0722));
          diffuseColor.rgb = mix(diffuseColor.rgb, vec3(brightness), 0.30);
        `)
      }
    }
    if (mat.name === 'foliage') {
      mat.alphaTest = 0.39
      mat.side = THREE.FrontSide
      mat.visible = !!mat.map
      mat.shadowSide = THREE.FrontSide
    }
    if (mat.name === 'reeds' || mat.name === 'wetShell' || mat.name === 'workwear') {
      mat.vertexColors = true
      mat.side = THREE.DoubleSide
    }
    if (mat.name === 'wetShell' || mat.name === 'workwear') {
      const wet = mat.name === 'wetShell'
      mat.roughness = wet ? 0.28 : 0.86
      // Object-space variation stays attached as the animal/worker moves.
      mat.defines.GRAIN_SCALE = wet ? '143.0' : '59.0'
      mat.defines.GRAIN_WEIGHT = wet ? '1.0' : '0.22'
      mat.onBeforeCompile = shader => {
        shader.vertexShader = 'varying vec3 vLocal;\n' +
          shader.vertexShader.replace('#include <begin_vertex>', '#include <begin_vertex>\n vLocal = position;')
        shader.fragmentShader = 'varying vec3 vLocal;\n' +
          shader.fragmentShader.replace('#include <color_fragment>', `
            #include <color_fragment>
            vec3 p = vLocal * GRAIN_SCALE;
            float grain = dot(sin(p + sin(p.yzx * 2.2)), cos(p.zxy + sin(p * 1.6)));
            float fleck = dot(sin(7.4 * p), cos(p.yzx * 6.8));
            diffuseColor.rgb *= clamp(0.91 + (grain * 0.21 + fleck * 0.15) * GRAIN_WEIGHT, 0.33, 1.62);
          `)
      }
    }
    if (mat.name === 'contact') {
      mat.transparent = true; mat.depthWrite = false
      mat.opacity = active === 'night' ? 0.64 : 0.49
      mat.visible = !blue
    }
    if (mat.name === 'gardenView' || mat.name === 'fieldView') {
      mat.visible = !!mat.map
      mat.transparent = true
      mat.depthWrite = false
      mat.onBeforeCompile = shader => {
        shader.fragmentShader = shader.fragmentShader.replace('#include <opaque_fragment>', `
          #ifdef USE_MAP
            outgoingLight = diffuseColor.rgb;
            diffuseColor.a *= 1.0 - smoothstep(0.72, 0.995, vMapUv.y);
          #endif
          #include <opaque_fragment>
        `)
      }
    }
    if (mat.name === 'spillway') chuteMaterial(mat)
    if (mat.name === 'whitewater' || mat.name === 'netRipple') {
      mat.transparent = true
      mat.opacity = mat.name === 'netRipple' ? 0.42 : 0.76
      mat.depthWrite = false
    }
    if (mat.name === 'water' || mat.name === 'pondWater') {
      mat.color.set(waterColors[active])
      mat.opacity = 0.96
      // Even without planar reflections, ripples should catch the sky at
      // grazing angles. This path also runs on low-power GPUs and in previews.
      if (mat.name === 'pondWater') mat.defines.POND_WATER = 1
      mat.onBeforeCompile = shader => {
        if (mat.name === 'pondWater') applyShallows(shader)
        shader.fragmentShader = shader.fragmentShader.replace('#include <opaque_fragment>', `
          float grazing = 1.0 - max(dot(normal, normalize(vViewPosition)), 0.0);
          float sky = 0.015 + 0.20 * pow(grazing, 3.0);
          outgoingLight += vec3(0.49, 0.75, 0.84) * sky * clamp(diffuseColor.g * 19.0, 0.24, 1.0);
          #include <opaque_fragment>
        `)
      }
    }
    if (mat.name === 'streetPool') {
      mat.transparent = true; mat.depthWrite = false; mat.blending = THREE.AdditiveBlending
      // Soft pools are light falling on the paving, not glowing discs. Keep
      // the linear contribution low before tone mapping the high-quality view.
      mat.color.set('#2d3034')
      mat.emissiveMap = style.map; mat.emissiveIntensity = 0.178
      mat.opacity = active === 'night' ? 0.5 : 0
      mat.visible = active === 'night'
    }
    if (active === 'night') {
      const name = mat.name
      if (style.body) {
        const terrain = /^(terrain|grass|earth|soil|rock|cliff|sand|leaf|leafLight|pitch|crabPondBottom|lawn)$/.test(name)
        if (terrain) mat.color.multiplyScalar(0.46).lerp(new THREE.Color('#233e63'), 0.22)
        else if (name === 'gardenView' || name === 'fieldView') mat.color.set('#26395c')
        else mat.color.multiplyScalar(0.86).lerp(new THREE.Color('#325783'), 0.23)
      }
      if (name === 'water' || name === 'pondWater') {
        mat.emissive.set('#164760')
        mat.emissiveIntensity = 0.33
      } else if (name === 'marking') {
        mat.emissive.set('#93c5fd')
        mat.emissiveIntensity = 0.28
      } else if (name === 'glassRoof') {
        mat.emissive.set('#38bdf8')
        mat.emissiveIntensity = 0.2
        mat.opacity = 0.23
      } else if (name === 'greenhouseGlass') {
        mat.emissive.set('#bce8dc')
        mat.emissiveIntensity = 0.92
      } else if (name === 'curtain wall') {
        mat.emissiveIntensity = 3.15
      } else if (name === 'crownLed') {
        mat.emissive.set('#4fd1ff'); mat.emissiveIntensity = 2.6
      } else if (name === 'lamp') mat.emissiveIntensity = 3.6
      else if (name === 'display') {
        mat.emissive.set('#309df5')
        mat.emissiveIntensity = 2.7
      } else if (/^beacon/.test(name)) mat.emissiveIntensity = 3.2
    }
    mat.needsUpdate = true
  }
  function updateTheme(next) {
    if (!['day', 'night', 'blueprint'].includes(next)) throw new RangeError(`Unknown BIM theme: ${next}`)
    active = next
    styles.forEach((style, mat) => apply(mat, style))
    outlines.forEach((line) => {
      if (!line.userData.selection) line.visible = next === 'blueprint'
    })
  }
  let glazing, loadingGlass = false
  function glazingMap(previous) {
    // A renderer tracks allocations by Source. Never mutate the source of
    // an uploaded texture when the offline glass arrives. Replace the clone
    // and release its original allocation under the same source it used.
    const next = own(glazing.clone())
    // Eight bays by four floors. The procedural atlas has twice as many.
    next.repeat.copy(previous.repeat).multiplyScalar(2)
    next.offset.copy(previous.offset).multiplyScalar(2)
    next.needsUpdate = true
    if (resources.delete(previous)) previous.dispose()
    return next
  }
  function facadeMaterial(length, tint = '#e3eff4', height = 12) {
    if (!loadingGlass) {
      loadingGlass = true
      const task = loadOfflineTexture('curtain-glass.webp', texture => {
        glazing = texture
        styles.forEach((style, mat) => {
          if (mat.name !== 'curtain wall') return
          style.map = glazingMap(style.map)
          apply(mat, style)
        })
      })
      if (task) {
        loading.add(task)
        task.finally(() => loading.delete(task))
      }
    }
    const number = ++serial,
      maps = [glassMap, litMaps[number % litMaps.length]].map((source) => {
        const map = own(source.clone())
        map.repeat.set(Math.max(1, Math.round(length / 3.4)) / 16, Math.max(1, Math.round(height / 4)) / 8)
        map.offset.set(((number * 7) % 16) / 16, (number % 4) / 4)
        map.needsUpdate = true
        return map
      })
    if (glazing) maps[0] = glazingMap(maps[0])
    const mat = styled(
      'curtain wall',
      tint,
      {
        map: maps[0],
        emissive: '#ffffff',
        emissiveMap: maps[1],
        metalness: 0.35,
        roughness: 0.24,
        envMapIntensity: 0.84,
      },
      0.85,
    )
    apply(mat, styles.get(mat))
    return mat
  }
  function releaseFacade(mat) {
    const style = styles.get(mat)
    if (mat.name !== 'curtain wall' || !style) return
    styles.delete(mat)
    for (const owned of [mat, style.map, style.lit]) if (resources.delete(owned)) owned.dispose()
  }
  function makeBlueprintOutline(meshOrGeo, color = '#60a5fa') {
    if (!lines.has(color))
      lines.set(
        color,
        own(new THREE.LineBasicMaterial({ color, toneMapped: false, transparent: true, opacity: 0.85 })),
      )
    const geometry = own(new THREE.EdgesGeometry(meshOrGeo.geometry || meshOrGeo, 24))
    const line = new THREE.LineSegments(geometry, lines.get(color))
    geometry.addEventListener('dispose', () => {
      resources.delete(geometry)
      outlines.delete(line)
    })
    line.raycast = () => {}
    line.visible = active === 'blueprint'
    line.userData.blueprint = true
    outlines.add(line)
    return line
  }
  function tintMaterial(color) {
    const id = 'tint:' + color
    if (!mats[id]) {
      mats[id] = styled(id, color, { roughness: 0.48 })
      apply(mats[id], styles.get(mats[id]))
    }
    return mats[id]
  }
  function dispose() {
    resources.forEach((item) => item.dispose())
    resources.clear()
    styles.clear()
    outlines.clear()
    lines.clear()
  }
  const lib = {
    get themeId() {
      return active
    },
    mats,
    glassMap,
    litMaps,
    facadeMaterial,
    releaseFacade,
    whenReady: () => loading.size ? Promise.all(loading) : null,
    tintMaterial,
    makeBlueprintOutline,
    updateTheme,
    dispose,
  }
  Object.defineProperty(mats, 'library', { value: lib })
  updateTheme(themeId)
  return lib
}
