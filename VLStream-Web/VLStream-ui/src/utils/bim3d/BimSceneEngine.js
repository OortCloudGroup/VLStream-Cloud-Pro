import * as THREE from 'three'
import { OrbitControls } from 'three/addons/controls/OrbitControls.js'
import { createWorldAtmosphere } from './environment.js'
import { applyLighting, configureSun, measureOverview, placeCaptions } from './siteView.js'
import { inspectionZoom, locateInspection } from './inspections/stage.js'
import { createWorkDolly, projectActivities } from './inspections/workView.js'
import { syncWaterTheme } from './waterSystem.js'
import { createContactLighting } from './contactLighting.js'
import { UnrealBloomPass } from 'three/addons/postprocessing/UnrealBloomPass.js'
import { CSS2DObject, CSS2DRenderer } from 'three/addons/renderers/CSS2DRenderer.js'
import { BIM_THEMES } from '../bimTemplateCatalog.mjs'
import { planToWorld, worldToPlan } from './bimCoordinates.mjs'
import { applyBuildingLevel, buildSceneFromTemplate } from './sceneBuilder.js'
import { createPinLayer } from './pinLayer.js'
import { normalizeImportedModel, parseGlbBuffer } from './glbImporter.js'

const ease = value => { const fraction = THREE.MathUtils.clamp(value, 0, 1); return fraction * fraction * (3 - 2 * fraction) }

export function siteIndex(site, imported) {
  const down = new THREE.Raycaster(new THREE.Vector3(), new THREE.Vector3(0, -1, 0)), roofHeights = new Map()
  const footprints = site.recipe.entities.map((entity, index) => {
    const model = site.models[index], roofs = []
    if (site.recipe.mode === 'exterior') for (const floor of model.userData.buildingData?.levels || []) {
      floor.roofGroup.traverseVisible(node => { if (node.isMesh) roofs.push(node) })
    }
    return { entity, model, roofs, cosine: Math.cos(entity.rot), sine: Math.sin(entity.rot),
      levels: site.recipe.levels.filter(level => entity.levels.includes(level.index)) }
  })
  let ground
  site.terrain.traverse(node => { if (node.userData.siteGround) ground = node.geometry })
  function terrainHeight(x, z) {
    if (!ground?.parameters) return 0
    const { width, height, widthSegments, heightSegments } = ground.parameters
    const col = THREE.MathUtils.clamp((x / width + 0.5) * widthSegments, 0, widthSegments)
    const row = THREE.MathUtils.clamp((z / height + 0.5) * heightSegments, 0, heightSegments)
    const left = Math.min(Math.floor(col), widthSegments - 1), top = Math.min(Math.floor(row), heightSegments - 1)
    const stride = widthSegments + 1, start = top * stride + left, dx = col - left, dz = row - top
    const vertex = index => ground.attributes.position.getY(index)
    return dx + dz <= 1 ? (1 - dx - dz) * vertex(start) + dx * vertex(start + 1) + dz * vertex(start + stride)
      : (dx + dz - 1) * vertex(start + stride + 1) + (1 - dx) * vertex(start + stride) + (1 - dz) * vertex(start + 1)
  }
  return (x, z, requested, overview) => {
    if (imported) {
      down.ray.origin.set(x, imported.bounds.max.y + 1, z)
      const hit = down.intersectObjects(imported.meshes, false)[0]
      return { height: hit?.point.y ?? terrainHeight(x, z), floorIndex: requested ?? 0 }
    }
    const hits = footprints.filter(({ entity, cosine, sine }) => {
      const dx = x - entity.x, dz = z - entity.z
      return Math.abs(dx * cosine - dz * sine) <= entity.params.w / 2 && Math.abs(dx * sine + dz * cosine) <= entity.params.d / 2
    })
    const building = hits.find(item => item.levels.some(level => level.index === requested)) || hits[0]
    const levels = building?.model.userData.buildingData?.levels
    const floors = levels?.length ? levels : building?.levels || []
    const level = floors.find(level => level.index === requested) ?? floors[0]
    let height = level?.elevation ?? building?.entity.params.baseY ?? terrainHeight(x, z)
    if (overview && hits.some(item => item.roofs.length)) {
      const key = `${x}/${z}`
      if (!roofHeights.has(key)) {
        down.ray.origin.set(x, 3200, z)
        const top = down.intersectObjects(hits.flatMap(item => item.roofs), false)[0]
        if (roofHeights.size >= 1024) roofHeights.clear()
        roofHeights.set(key, top?.point.y ?? -Infinity)
      }
      height = Math.max(height, roofHeights.get(key))
    }
    return { height, floorIndex: level?.index ?? 0 }
  }
}

// OrbitControls reads the mouse binding once, on pointerdown. Choose the action
// during capture so crossing a building in the middle of a pan never changes it.
export function bindScenePointer({ canvas, controls, signal, pick, hitsModel, hover, choose }) {
  let press
  const moved = event => Math.hypot(event.clientX - press.x, event.clientY - press.y) > 4
  const updateHover = building => {
    canvas.style.cursor = building ? 'pointer' : 'grab'
    hover(building)
  }
  canvas.addEventListener('pointerdown', event => {
    press = null
    if (!controls.enabled || event.button !== 0 || !event.isPrimary) return
    const building = pick(event)
    const modified = event.ctrlKey || event.metaKey || event.shiftKey
    if (event.pointerType !== 'touch') {
      // Modified left drag already pans with the default ROTATE binding.
      controls.mouseButtons.LEFT = modified || !controls.enablePan || building || hitsModel(event)
        ? THREE.MOUSE.ROTATE : THREE.MOUSE.PAN
    }
    if (building && !modified) press = { id: event.pointerId, x: event.clientX, y: event.clientY, building }
    canvas.style.cursor = 'grabbing'
    hover(null)
  }, { capture: true, signal })
  canvas.addEventListener('pointermove', event => {
    if (press && moved(event)) press = null
    if (!event.buttons) updateHover(pick(event))
  }, { signal })
  canvas.addEventListener('pointerup', event => {
    const building = pick(event)
    if (press && press.id === event.pointerId && !moved(event) && building === press.building) choose(building)
    press = null
    updateHover(building)
  }, { signal })
  canvas.addEventListener('pointercancel', () => { press = null; updateHover(null) }, { signal })
  canvas.addEventListener('pointerleave', () => updateHover(null), { signal })
}

export function createBimSceneEngine({ container, quality = 'auto', callbacks = {} }) {
  let renderer
  try { renderer = new THREE.WebGLRenderer({ antialias: true, alpha: false, powerPreference: 'high-performance' }) }
  catch (cause) { throw new Error('无法创建 BIM WebGL 渲染器，将使用 SVG 视图', { cause }) }
  const cleanup = [], events = new AbortController(), handlers = { ...callbacks }
  let site, disposed = false, tags = [], proxies = [], querySurface = () => ({ height: 0, floorIndex: 0 })
  let custom, modelSeq = 0, templateSurface, hiddenModels = []
  let station, inspectionMode = null, stationTag, section
  function releaseCustom() {
    custom?.dispose(); custom = null
    for (const [model, visible] of hiddenModels) model.visible = visible
    hiddenModels = []
  }
  function releaseSite() {
    modelSeq++; releaseCustom(); templateSurface = null
    station?.dispose?.()
    stationTag = station = section = null
    for (const tag of tags) tag.element.remove()
    tags = []; proxies = []
    site?.dispose(); site = null
    querySurface = () => ({ height: 0, floorIndex: 0 })
  }
  function dispose() {
    if (disposed) return
    disposed = true
    renderer.setAnimationLoop(null)
    events.abort()
    releaseSite()
    for (const release of cleanup.reverse()) release()
    renderer.dispose(); renderer.forceContextLoss(); renderer.domElement.remove()
  }
  try {
    const scene = new THREE.Scene(), camera = new THREE.PerspectiveCamera(38, 1, 0.25, 3200)
    renderer.toneMapping = THREE.ACESFilmicToneMapping
    renderer.shadowMap.enabled = quality !== 'low'
    renderer.shadowMap.type = THREE.PCFShadowMap
    renderer.shadowMap.autoUpdate = false
    renderer.setPixelRatio(quality === 'low' ? 1 : Math.min(devicePixelRatio, 2))
    const canvas = renderer.domElement
    container.append(canvas)
    const labels = new CSS2DRenderer()
    labels.domElement.className = 'b3-labels'
    Object.assign(labels.domElement.style, { position: 'absolute', inset: '0', pointerEvents: 'none', overflow: 'hidden' })
    container.append(labels.domElement)
    cleanup.push(() => labels.domElement.remove())
    const controls = new OrbitControls(camera, canvas)
    cleanup.push(() => controls.dispose())
    Object.assign(controls, { enableDamping: true, dampingFactor: 0.07, maxPolarAngle: Math.PI * 0.48,
      minDistance: 1.05, maxDistance: 720, zoomToCursor: true, zoomSpeed: 1.75 })
    const dolly = createWorkDolly(camera, controls)
    const sky = createWorldAtmosphere({ scene, renderer, themes: BIM_THEMES, quality, onEnvReady: id => handlers.onEnvReady?.(id) })
    const hemi = new THREE.HemisphereLight('#e0f1ff', '#838493'), sun = new THREE.DirectionalLight()
    cleanup.push(() => sky.dispose(), () => sun.shadow.dispose())
    scene.add(sun, sun.target, hemi)
    configureSun(sun, 2048)
    const bloom = new UnrealBloomPass(new THREE.Vector2(1, 1), 0, 0.48, 1)
    const lighting = createContactLighting(renderer, scene, bloom)
    cleanup.push(() => lighting.dispose(), () => bloom.dispose())
    let themeId = 'night', fade, flight, focused, hovered, tier = quality === 'low' ? 3 : 0
    let autoFrame = false, manualAspect, toolbarInset = 0, shadowTime = 0, closeWork
    const colorKeys = ['skyTop', 'skyHorizon', 'fogColor', 'sunColor']
    const numberKeys = ['envIntensity', 'exposure', 'hemiIntensity', 'sunIntensity', 'bloomStrength', 'bloomThreshold', 'stars', 'fogDensity', 'daylight', 'sunElevation']
    function palette(id) {
      const values = { ...BIM_THEMES[id], stars: id === 'night' ? 0.65 : 0, daylight: Number(id === 'day') }
      for (const key of colorKeys) values[key] = new THREE.Color(values[key])
      return values
    }
    let current = palette(themeId)
    function paint() {
      sky.paint(current); sun.position.copy(sky.sunDir).multiplyScalar(420).add(sun.target.position)
      for (const water of site?.waters || []) syncWaterTheme(water, themeId, sky.sunDir)
      section?.paint(themeId, sky.sunDir)
      const inside = section ? section.indoor : site?.recipe.mode === 'cutaway'
      applyLighting(scene, renderer, hemi, sun, current, inside && themeId !== 'blueprint')
      renderer.shadowMap.needsUpdate = true
      bloom.strength = tier < 2 && BIM_THEMES[themeId].bloomStrength > 0 ? current.bloomStrength : 0
      bloom.enabled = bloom.strength > 0.001; bloom.threshold = current.bloomThreshold
    }
    function setTheme(id) {
      if (!Object.hasOwn(BIM_THEMES, id) || id === themeId) return
      themeId = id
      sky.setTheme(id)
      fade = { from: current, to: palette(id), start: performance.now() }
      current = palette(id)
      if (site) { site.ctx.themeId = id; site.lib.updateTheme(id) }
      pins.setTheme(id)
      advanceTheme(fade.start)
    }
    function advanceTheme(now) {
      if (!fade) return
      const fraction = ease((now - fade.start) / 400)
      for (const key of colorKeys) current[key].lerpColors(fade.from[key], fade.to[key], fraction)
      for (const key of numberKeys) current[key] = THREE.MathUtils.lerp(fade.from[key], fade.to[key], fraction)
      paint(); if (fraction === 1) fade = null
    }
    paint()
    const ray = new THREE.Raycaster(), cursor = new THREE.Vector2()
    function rayFor(event) {
      const rect = canvas.getBoundingClientRect()
      cursor.set((event.clientX - rect.left) / rect.width * 2 - 1, 1 - (event.clientY - rect.top) / rect.height * 2)
      ray.setFromCamera(cursor, camera)
      return ray
    }
    const pins = createPinLayer({ scene, controls, rayFor, surfaceAt: (...point) => querySurface(...point), callbacks: handlers,
      pointerSurface: ray => custom && ray.intersectObjects(custom.meshes, false)[0]?.point })
    cleanup.push(() => pins.dispose())
    function highlight() {
      for (const building of site?.buildings || []) {
        building.outline.visible = building === hovered && building !== focused
        building.tag?.element.classList.toggle('is-focused', building === focused)
      }
    }
    function fly(position, target) {
      dolly.reset()
      manualAspect = null
      flight = { start: performance.now(), from: camera.position.clone(), origin: controls.target.clone(), position, target }
    }
    function inspect(mode) {
      dolly.reset()
      if (mode === inspectionMode) return
      closeWork = null
      inspectionMode = mode
      // Keep the shadow texel size below the dimensions of a hand or tool.
      if (mode) {
        section = station.open?.(scene)
        const span = mode === 'detail' ? 4 : section ? 7 : 14
        sun.target.position.copy(station.pose(mode, camera.aspect).target)
        Object.assign(sun.shadow.camera, { left: -span, right: span, bottom: -span, top: span })
        sun.shadow.normalBias = 0.003
        sun.shadow.bias = -0.000003
        sun.shadow.camera.updateProjectionMatrix()
      } else {
        station?.close?.()
        section = null
        sun.target.position.set(0, 0, 0)
        configureSun(sun, 2048)
      }
      controls.minDistance = section ? 0.36 : 1.05
      controls.zoomToCursor = !mode
      controls.zoomSpeed = mode ? 1 : 1.75
      controls.maxDistance = section ? Math.max(9.5, 6.5 / Math.max(0.36, camera.aspect)) : 720
      controls.enablePan = !section
      camera.near = section ? 0.032 : 0.25
      camera.zoom = section ? inspectionZoom(camera.aspect) : 1
      camera.updateProjectionMatrix()
      pins.setVisible(!mode)
      labels.domElement.hidden = !!mode
      paint()
    }
    function focusBuilding(id) {
      if (custom) return
      const building = site?.buildings.find(item => item.buildingId === id && item.proxy.parent.userData.pickable)
      if (!building) return
      const leaving = !!section
      inspect(null)
      autoFrame = false; controls.autoRotate = false; focused = building; highlight()
      const bounds = new THREE.Box3().setFromObject(building.proxy), center = bounds.getCenter(new THREE.Vector3())
      const distance = bounds.getSize(new THREE.Vector3()).length() * 0.63 / Math.tan(THREE.MathUtils.degToRad(camera.fov / 2)) / Math.min(camera.aspect, 1)
      const indoors = site.recipe.mode === 'cutaway'
      const aerator = site.recipe.entities.some(e => e.id === id && e.type === 'paddle_aerator')
      if (aerator && site.recipe.id === 'smart-agri-02') center.x += 2.7
      const direction = new THREE.Vector3(0.55, indoors ? 1.26 : 0.54, 1).normalize()
      const position = center.clone().addScaledVector(direction, Math.max(22, distance))
      if (leaving) cut(position, center)
      else fly(position, center)
    }
    function overviewPose() {
      const { position, target } = site.frame(camera.aspect, camera.fov)
      controls.maxDistance = Math.max(720, position.distanceTo(target) * 1.2)
      return { position, target }
    }
    function setCameraPreset(preset) {
      if (!custom && station && (preset === 'work' || preset === 'detail')) {
        focused = hovered = null; highlight()
        autoFrame = true; controls.autoRotate = false
        const opening = !inspectionMode
        inspect(preset)
        const { position, target } = station.pose(preset, camera.aspect)
        if (opening && section) cut(position, target)
        else fly(position, target)
        return
      }
      const pose = site?.recipe.camera[preset]
      if (!pose) return focusBuilding(preset)
      const leaving = !!section
      inspect(null)
      focused = hovered = null; highlight()
      autoFrame = !custom && preset === 'overview' && !!pose.fit
      controls.autoRotate = preset === 'orbit'; controls.autoRotateSpeed = site.recipe.camera.orbit?.autoRotateSpeed || 0.65
      if (custom) {
        const sphere = custom.bounds.getBoundingSphere(new THREE.Sphere())
        const halfFov = THREE.MathUtils.degToRad(camera.fov / 2)
        const angle = Math.min(halfFov, Math.atan(Math.tan(halfFov) * camera.aspect))
        const direction = new THREE.Vector3(...pose.pos).sub(new THREE.Vector3(...pose.target)).normalize()
        const distance = Math.max(controls.minDistance, 1.08 * sphere.radius / Math.sin(angle))
        controls.maxDistance = Math.max(720, distance * 1.25)
        fly(sphere.center.clone().addScaledVector(direction, distance), sphere.center)
        return
      }
      const move = leaving ? cut : fly
      if (autoFrame) {
        const { position, target } = overviewPose()
        move(position, target)
      } else move(new THREE.Vector3(...pose.pos), new THREE.Vector3(...pose.target))
    }
    function cut(position, target) {
      flight = null
      manualAspect = null
      controls.target.copy(target)
      camera.position.copy(position)
      controls.update()
    }
    controls.addEventListener('start', () => {
      flight = null; autoFrame = false; manualAspect = camera.aspect; dolly.reset()
    })
    function workAreas() {
      if (custom || inspectionMode || !stationTag?.visible) return []
      return projectActivities(site?.work, camera, canvas.clientWidth, canvas.clientHeight)
    }
    function adaptDetail(areas) {
      const area = areas.find(a => a.depth < a.work.scale * 16)
      const next = area?.work ?? null
      if (next !== closeWork) {
        closeWork = next
        if (next) {
          // Fit the same shadow map to the work bench when the rest of the
          // site is out of view. The full-site frustum returns on zoom out.
          const span = Math.max(24, next.scale * 12)
          sun.target.position.copy(area.focus)
          Object.assign(sun.shadow.camera, { left: -span, right: span, bottom: -span, top: span })
          sun.shadow.normalBias = 0.019
          sun.shadow.bias = -0.000025
          sun.shadow.camera.updateProjectionMatrix()
        } else {
          sun.target.position.set(0, 0, 0)
          configureSun(sun, 2048)
        }
        paint()
      }
      const near = controls.getDistance() < 21 ? 0.04 : 0.25
      if (near !== camera.near) { camera.near = near; camera.updateProjectionMatrix() }
    }
    container.addEventListener('wheel', event => {
      if (!controls.enabled || !controls.enableZoom || custom || inspectionMode || !stationTag?.visible) return
      const rect = canvas.getBoundingClientRect()
      const units = event.deltaMode === 1 ? 16 : event.deltaMode === 2 ? rect.height : 1
      if (!dolly.move(workAreas(), event.clientX - rect.left, event.clientY - rect.top,
        event.deltaY * units, event.target === stationTag.element)) return
      event.preventDefault()
      event.stopPropagation()
      flight = null; autoFrame = false; manualAspect = camera.aspect; controls.autoRotate = false
      hovered = null; highlight()
      controls.update()
    }, { capture: true, passive: false, signal: events.signal })
    function pick(event) { return !custom && !inspectionMode && rayFor(event).intersectObjects(proxies, false).find(hit => hit.object.visible)?.object.parent.userData.buildingData }
    function choose(building) { if (building) { focusBuilding(building.buildingId); handlers.onBuildingClick?.(building.buildingId) } }
    bindScenePointer({
      canvas, controls, signal: events.signal, pick, choose,
      hitsModel: event => inspectionMode || (custom && rayFor(event).intersectObjects(custom.meshes, false).some(hit => hit.object.visible)),
      hover: building => { hovered = building; highlight() },
    })
    function setActiveLevel(index) {
      dolly.reset()
      for (const building of site?.buildings || []) {
        const height = applyBuildingLevel(building, index)
        if (building.tag) { building.tag.position.y = height + 2; building.tag.visible = building.proxy.visible }
      }
      pins.setLevel(index)
      renderer.shadowMap.needsUpdate = true
    }
    let windowStart = 0, frames = 0, last = 0, elapsed = 0
    async function loadCustomGlb(arrayBuffer, fileName) {
      if (disposed || !site) throw new Error('请先加载 BIM 模板')
      const seq = ++modelSeq
      const gltf = await parseGlbBuffer(arrayBuffer, { fileName })
      const next = normalizeImportedModel(gltf.scene, { scenes: gltf.scenes })
      if (seq !== modelSeq) { next.dispose(); return false }
      next.meshes = []; next.group.traverseVisible(node => { if (node.isMesh) next.meshes.push(node) })
      releaseCustom(); custom = next; custom.fileName = fileName
      hiddenModels = [...site.models, site.landscaping].map(model => [model, model.visible])
      for (const [model] of hiddenModels) model.visible = false
      renderer.shadowMap.needsUpdate = true
      scene.add(next.group); querySurface = siteIndex(site, next)
      pins.refresh(); setCameraPreset('overview'); return true
    }
    function clearCustomGlb() {
      modelSeq++
      if (!custom) return
      releaseCustom(); querySurface = templateSurface; controls.maxDistance = 720
      renderer.shadowMap.needsUpdate = true
      pins.refresh(); setCameraPreset('overview')
    }
    function loadTemplate(template) {
      inspect(null)
      pins.reset(); releaseSite()
      controls.maxDistance = 720
      focused = hovered = flight = null
      site = buildSceneFromTemplate(template, { themeId, quality: tier >= 2 ? 'low' : 'high',
        enableReflectiveWater: quality !== 'low', sunDir: sky.sunDir })
      site.waters = []; site.root.traverse(node => { if (node.isWater) site.waters.push(node) })
      scene.add(site.root); site.root.updateMatrixWorld(true)
      site.frame = measureOverview(site)
      const loaded = site
      site.lib.whenReady()?.then(() => { if (site === loaded) renderer.shadowMap.needsUpdate = true })
      paint()
      templateSurface = querySurface = siteIndex(site)
      station = locateInspection(site)
      if (station) {
        const element = document.createElement('button')
        element.type = 'button'; element.className = 'b3-station'
        element.textContent = handlers.inspectionLabel?.(station.entry.work) || station.entry.work
        element.onclick = () => {
          if (custom || !stationTag?.visible) return
          setCameraPreset('work')
          handlers.onVisit?.()
        }
        stationTag = new CSS2DObject(element)
        stationTag.position.fromArray(station.marker)
        stationTag.renderOrder = 3
        stationTag.userData.station = true
        stationTag.userData.halfWidth = Math.max(54, 20 + 4 * element.textContent.length)
        station.anchor.add(stationTag)
        tags.push(stationTag)
      }
      for (const building of site.buildings.filter(item => item.proxy.parent.userData.pickable)) {
        proxies.push(building.proxy)
        const element = document.createElement('button')
        element.type = 'button'; element.className = 'b3-building'; element.textContent = building.label
        element.onclick = () => choose(building)
        element.onpointerenter = () => { hovered = building; highlight() }
        element.onpointerleave = () => { hovered = null; highlight() }
        const tag = new CSS2DObject(element)
        tag.userData.halfWidth = 15 + 6 * building.label.length
        const { height, depth } = building.proxy.geometry.parameters
        tag.userData.cutaway = site.recipe.mode === 'cutaway'
        tag.position.y = height + (tag.userData.cutaway ? 3 : 1.5)
        // In an open room the central table or instrument is the subject.
        // Start the room label near the rear wall, away from the operator.
        if (tag.userData.cutaway) tag.position.z = -depth * 0.318
        building.proxy.parent.add(tag); building.tag = tag; tags.push(tag)
      }
      const pose = site.recipe.camera.overview
      autoFrame = !!pose.fit
      manualAspect = null
      controls.autoRotate = false; controls.target.fromArray(pose.target); camera.position.fromArray(pose.pos); controls.update()
      windowStart = frames = 0
      resize(true)
    }
    function resize(reframe = false) {
      if (!container.clientWidth || !container.clientHeight) return
      const width = Math.max(1, container.clientWidth), height = Math.max(1, container.clientHeight)
      toolbarInset = parseFloat(getComputedStyle(container).getPropertyValue('--toolbar-inset')) || 0
      const previousAspect = camera.aspect
      const aspectChanged = previousAspect !== width / height
      camera.aspect = width / height
      camera.zoom = section ? inspectionZoom(camera.aspect) : 1
      camera.updateProjectionMatrix()
      if (autoFrame && site && (aspectChanged || reframe === true)) {
        const { position, target } = inspectionMode ? station.pose(inspectionMode, camera.aspect) : overviewPose()
        flight = null
        controls.target.copy(target); camera.position.copy(position); controls.update()
      } else if (aspectChanged && site && !flight && !inspectionMode) {
        // Fit the user's current view into a narrower pane without replacing
        // their pan, rotation or zoom. Expanding back restores the distance.
        manualAspect ??= previousAspect
        const ratio = Math.min(previousAspect, manualAspect) / Math.min(camera.aspect, manualAspect)
        camera.position.sub(controls.target).multiplyScalar(ratio).add(controls.target)
        dolly.reset()
        controls.update()
      }
      renderer.setSize(width, height); labels.setSize(width, height); lighting.resize(width, height)
    }
    const observer = new ResizeObserver(resize); observer.observe(container); cleanup.push(() => observer.disconnect()); resize()
    const waterPoint = new THREE.Vector3()
    function updateNearWater() {
      if ((station?.entry.action !== 'pond' && tier < 2) || !site?.waters.length) return
      // On slower devices a pond grid should cost at most one reflected view.
      // Check in local space so this also works for a transformed water tank.
      let nearest = null, best = 25
      if (!custom && camera.position.distanceTo(controls.target) < 130) {
        for (const water of site.waters) {
          if (!water.geometry.boundingBox) water.geometry.computeBoundingBox()
          water.worldToLocal(waterPoint.copy(controls.target))
          const distance = water.geometry.boundingBox.distanceToPoint(waterPoint)
          if (distance < best) { best = distance; nearest = water }
        }
      }
      for (const water of site.waters) water.userData.setReflectionActive(water === nearest, themeId, sky.sunDir)
    }
    const unavailable = error => { renderer.setAnimationLoop(null); handlers.onUnavailable?.(error) }
    canvas.addEventListener('webglcontextlost', unavailable, { signal: events.signal })
    const tick = now => {
      if (!container.clientWidth || !container.clientHeight || document.hidden) { last = windowStart = frames = 0; return }
      if (canvas.width <= 2 || canvas.height <= 2 || Math.abs(canvas.clientWidth - container.clientWidth) > 2 || Math.abs(canvas.clientHeight - container.clientHeight) > 2) resize()
      const delta = last ? Math.min(0.1, (now - last) / 1000) : 0
      last = now; elapsed += delta
      advanceTheme(now)
      if (flight) {
        const fraction = ease((now - flight.start) / 650)
        camera.position.lerpVectors(flight.from, flight.position, fraction); controls.target.lerpVectors(flight.origin, flight.target, fraction)
        if (fraction === 1) flight = null
      }
      controls.update(delta)
      if (section) section.update(delta, elapsed, camera)
      else {
        site?.animators.forEach(fn => fn(delta, elapsed, camera))
        updateNearWater()
      }
      let areas
      if (!inspectionMode) {
        camera.updateMatrixWorld()
        areas = workAreas()
        adaptDetail(areas)
        pins.update(elapsed, camera, areas, canvas.clientWidth, canvas.clientHeight)
      }
      // Static architecture keeps its shadow map even when a slower GPU drops reflections.
      if ((section || site?.animators.length) && now - shadowTime >= (tier ? 400 : 90)) {
        renderer.shadowMap.needsUpdate = true
        shadowTime = now
      }
      const radius = tier >= 2 || custom || themeId === 'blueprint' ? 0 :
        inspectionMode === 'detail' ? 0.092 : inspectionMode ? 0.245 : THREE.MathUtils.clamp(controls.getDistance() * 0.029, 0.09, 3.75)
      lighting.draw(camera, radius, delta)
      if (!inspectionMode) {
        labels.render(scene, camera)
        if (!custom) placeCaptions(tags, pins.markers, camera, canvas.clientWidth, canvas.clientHeight, areas, toolbarInset)
      }
      if (quality === 'auto' && tier < 3 && site) {
        windowStart ||= now; frames++
        if (now - windowStart >= 1500) {
          const fps = frames * 1000 / (now - windowStart)
          if (fps < 40) {
            tier++
            if (tier === 1) { renderer.setPixelRatio(Math.min(devicePixelRatio, 1.25)); resize() }
            if (tier === 2) paint()
            if (tier === 3) { renderer.setPixelRatio(1); resize() }
            handlers.onQualityChange?.({ tier, fps })
          }
          frames = 0; windowStart = now
        }
      }
    }
    renderer.setAnimationLoop(now => { try { tick(now) } catch (error) { unavailable(error) } })
    function setEditMode(editing) {
      dolly.reset()
      pins.setEditMode(editing)
      if (stationTag) stationTag.visible = !editing
    }
    return { loadTemplate, setTheme, setCameraPreset, focusBuilding, setActiveLevel, setPins: pins.setPins, setEditMode,
      canInspect: () => !!station && !custom,
      loadCustomGlb, clearCustomGlb, hasCustomGlb: () => !!custom, getCustomGlbName: () => custom?.fileName || '', resize,
      setCallbacks: next => Object.assign(handlers, next), planToWorld, worldToPlan, dispose,
      getBuildings: () => custom ? [] : proxies.map(proxy => { const { buildingId, label } = proxy.parent.userData.buildingData; return { buildingId, label } }) }
  } catch (error) { dispose(); throw error }
}
