import * as THREE from 'three'

export const waterColors = { day: '#175461', night: '#0a2234', blueprint: '#194b83' }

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
      texture.wrapS = texture.wrapT = THREE.RepeatWrapping
      texture.colorSpace = path.endsWith('/diff.jpg') ? THREE.SRGBColorSpace : THREE.NoColorSpace
      texture.anisotropy = 8
      entry.texture = texture
      return texture
    }).catch(() => { offline.delete(url); return null })
  }
  if (entry.texture) onReady(entry.texture)
  else entry.pending.then(texture => texture ? onReady(texture) : onFailure?.())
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
    rect(lights ? '#02050a' : '#253d51', 0, 0, 1024, 512)
    for (let skip = 0; skip < lights * 17; skip++) random()
    for (let row = 0; row < 8; row++) {
      const y = row * 64, lit = random() > 0.32, warm = random() > 0.25
      const band = brush.createLinearGradient(0, y, 18, y + 64)
      band.addColorStop(0, lights ? '#171d25' : '#98b5c4')
      band.addColorStop(0.46, lights ? '#131925' : '#56788e')
      band.addColorStop(1, lights ? '#050910' : '#243f56')
      if (!lights || lit) rect(band, 0, y + 2, 1024, 54)
      if (lights && lit) {
        const start = 64 * Math.floor(random() * 4), span = 640 + 64 * Math.floor(random() * 6)
        rect(warm ? '#8e724e' : '#697e8d', start, y + 7, span, 13)
        rect(warm ? '#ffcf7a' : '#d8ecff', start, y + 8, span, 5)
      }
      rect(lights ? '#080d13' : '#8296a0', 0, y + 55, 1024, 4)
      for (let col = 0; col < 16; col++) {
        rect(lights ? '#060a11' : '#263d4b', col * 64, y, 4, 64)
        if (!lights) rect('#9eafb4', col * 64 + 4, y, 2, 58)
      }
    }
  })
}

const finishes = {
  rackGrille(brush, rect) {
    rect('#354550', 0, 0, 128, 128)
    for (let row = 0; row < 24; row++) for (let col = 0; col < 18; col++)
      rect('#101e25', col * 7 + (row % 2) * 3, row * 5, 4, 3)
  },
  streetPool(brush, rect) {
    const glow = brush.createRadialGradient?.(64, 64, 0, 64, 64, 64)
    if (!glow) return
    glow.addColorStop(0, '#ffb85c'); glow.addColorStop(0.45, 'rgba(255,168,65,.40)'); glow.addColorStop(1, 'rgba(255,150,50,0)')
    rect(glow, 0, 0, 128, 128)
  },
  antiStaticFloor(brush, rect) {
    rect('#4e6270', 0, 0, 128, 128); rect('#acb7bc', 2, 2, 124, 124)
    for (const x of [5, 121]) for (const y of [5, 121]) rect('#69747a', x, y, 2, 2)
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
  tile(brush, rect) {
    rect('#aebdc3', 0, 0, 128, 128)
    for (let index = 0; index < 128; index += 16) {
      rect('#788c94', index, 0, 1, 128)
      rect('#81969d', 0, index, 128, 1)
    }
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
  ripple(brush, rect) {
    rect('#90c9cd', 0, 0, 128, 128)
    for (let row = 0; row < 18; row++) {
      brush.strokeStyle = row % 3 ? '#a6d4d6' : '#cee9e4'
      brush.beginPath()
      for (let x = 0; x <= 128; x += 2) {
        const y = row * 8 + 2.5 * Math.sin((x * Math.PI) / 32 + row)
        if (x === 0) brush.moveTo(x, y)
        else brush.lineTo(x, y)
      }
      brush.stroke()
    }
  },
}
const colors = {
  cityBlock: '#667f92', studioFloor: '#2c3a50',
  cliff: '#898577', rock: '#bcb2a4', soil: '#836346', paving: '#e0ded6', roof_tile: '#e3cec4',
  rackGrille: '#b4c5d0', bankTurf: '#526c39', boardwalk: '#624936', penstock: '#416951',
  damConcrete: '#8e9288', whitewater: '#d3e8e9', quayOrange: '#e6752c',
  crownLed: '#b5c6ce', streetPool: '#ffffff', antiStaticFloor: '#d2d9de',
  concrete: '#ced1c7',
  plinth: '#829799',
  ivory: '#f1edde',
  dark: '#283a47',
  steel: '#778c9a',
  metal: '#c3d1d2',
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
  glassRoof: '#9bd7df',
  greenhouseGlass: '#c0ece1',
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
  const resources = new Set(),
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
      water = name === 'water',
      light = /^(beacon|lamp|display|crownLed|streetPool)/.test(name),
      metallic = /steel|metal|solarPanel|factoryRoof|corrugated/.test(name)
    mats[name] = styled(
      name,
      color,
      {
        map: name === 'cityBlock' ? glassMap : textures[{ steel: 'corrugated', factoryRoof: 'corrugated', water: 'ripple' }[name] || name] || null,
        emissiveMap: name === 'cityBlock' ? litMaps[0] : null,
        metalness: name === 'antiStaticFloor' ? 0.25 : metallic ? 0.54 : glass ? 0.24 : 0.07,
        roughness: name === 'antiStaticFloor' ? 0.32 : water ? 0.19 : glass ? 0.14 : metallic ? 0.36 : 0.76,
        transparent: glass || water,
        opacity: glass ? 0.43 : water ? 0.65 : 1,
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
  const sets = { concrete: 'concrete', plinth: 'concrete', asphalt: 'asphalt', grass: 'grass', terrain: 'grass',
    rock: 'rock', cliff: 'rock', soil: 'soil', earth: 'soil', corrugated: 'corrugated', factoryRoof: 'corrugated',
    steel: 'corrugated', metal: 'metal', tile: 'paving', paving: 'paving', brick: 'brick', roof_tile: 'roof_tile',
    bankTurf: 'grass', damConcrete: 'concrete', water: null }
  for (const [name, set] of Object.entries(sets)) {
    const mat = mats[name]
    Object.defineProperty(mats, name, { enumerable: true, configurable: true, get() {
      Object.defineProperty(mats, name, { enumerable: true, value: mat })
      mat.normalScale.setScalar(name === 'cliff' ? 1.05 : name === 'water' ? 0.44 : 0.65)
      const bind = (slot, path) => loadOfflineTexture(path, texture => {
        const style = styles.get(mat)
        if (!style) return
        style[slot] = texture
        apply(mat, style)
      })
      if (set) {
        bind('map', `${set}/diff.jpg`); bind('normalMap', `${set}/nor.jpg`); bind('roughnessMap', `${set}/rough.jpg`)
      } else bind('normalMap', 'waternormals.jpg')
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
    const daylightGlass = active === 'day' && mat.name === 'curtain wall'
    mat.transparent = blue || style.transparent || daylightGlass
    mat.opacity = blue ? (mat.wireframe ? 0.68 : 0.46) : daylightGlass ? 0.91 : style.opacity
    mat.depthWrite = !mat.transparent
    mat.emissiveIntensity = blue ? 0 : active === 'day' ? Math.min(0.1, style.glow * 0.06) : style.glow
    mat.emissive.copy(style.emissive)
    if (mat.name === 'whitewater') { mat.transparent = true; mat.opacity = 0.76; mat.depthWrite = false }
    if (mat.name === 'water') {
      mat.color.set(waterColors[active])
      mat.opacity = 0.96
    }
    if (mat.name === 'streetPool') {
      mat.transparent = true; mat.depthWrite = false; mat.blending = THREE.AdditiveBlending
      mat.emissiveMap = style.map; mat.emissiveIntensity = 0.8
      mat.opacity = active === 'night' ? 0.55 : 0
      mat.visible = active === 'night'
    }
    if (active === 'night') {
      const name = mat.name
      if (style.body) {
        const terrain = /^(terrain|grass|earth|soil|rock|cliff|sand|leaf|leafLight|pitch|crabPondBottom)$/.test(name)
        mat.color.multiplyScalar(terrain ? 0.46 : 0.62).lerp(new THREE.Color('#233e63'), 0.22)
      }
      if (name === 'water') {
        mat.emissive.set('#163b53')
        mat.emissiveIntensity = 0.2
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
        mat.emissiveIntensity = 1.85
      } else if (name === 'cityBlock') {
        mat.emissive.set('#b2c1d0'); mat.emissiveIntensity = 0.2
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
  function facadeMaterial(length, tint = '#e3eff4', height = 12) {
    const number = ++serial,
      maps = [glassMap, litMaps[number % litMaps.length]].map((source) => {
        const map = own(source.clone())
        map.repeat.set(Math.max(0.22, length / 49), Math.max(0.125, height / 26))
        map.offset.set(((number * 7) % 16) / 16, (number % 4) / 4)
        map.needsUpdate = true
        return map
      })
    const mat = styled(
      'curtain wall',
      tint,
      {
        map: maps[0],
        emissive: '#ffffff',
        emissiveMap: maps[1],
        metalness: 0.43,
        roughness: 0.18,
        envMapIntensity: 1.3,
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
    tintMaterial,
    makeBlueprintOutline,
    updateTheme,
    dispose,
  }
  Object.defineProperty(mats, 'library', { value: lib })
  updateTheme(themeId)
  return lib
}
