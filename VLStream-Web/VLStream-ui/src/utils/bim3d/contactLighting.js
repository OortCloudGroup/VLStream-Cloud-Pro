import * as THREE from 'three'
import { EffectComposer } from 'three/addons/postprocessing/EffectComposer.js'
import { RenderPass } from 'three/addons/postprocessing/RenderPass.js'
import { ShaderPass } from 'three/addons/postprocessing/ShaderPass.js'
import { OutputPass } from 'three/addons/postprocessing/OutputPass.js'

// Reconstruct the local tangent plane from the existing depth attachment.
// No normal buffer, second draw of the model or frame-dependent noise. Choose
// the short derivative at silhouettes so the sky never shades a foreground rim.
const contactFragment = `
  uniform sampler2D tDiffuse, tDepth;
  uniform vec2 pixel, frustum, clip;
  uniform float radius;
  varying vec2 vUv;
  vec3 positionAt(vec2 uv) {
    float d = texture2D(tDepth, uv).x;
    float z = clip.x / (1.0 - d * clip.y);
    return vec3((uv * 2.0 - 1.0) * frustum, -1.0) * z;
  }
  vec3 tangentAt(vec3 p, vec2 axis) {
    vec3 f = positionAt(vUv + axis) - p;
    vec3 b = p - positionAt(vUv - axis);
    return abs(f.z) < abs(b.z) ? f : b;
  }
  void main() {
    vec4 color = texture2D(tDiffuse, vUv);
    vec3 p = positionAt(vUv);
    if (radius > 0.0 && p.z > -1650.0) {
      vec3 tx = tangentAt(p, vec2(pixel.x, 0.0));
      vec3 ty = tangentAt(p, vec2(0.0, pixel.y));
      vec3 n = cross(tx, ty);
      n *= inversesqrt(max(1.e-18, dot(n,n)));
      float metersPerPixel = -2.0 * p.z * frustum.y * pixel.y;
      float span = clamp(radius / metersPerPixel, 3.5, 31.0);
      float reach = min(radius, span * metersPerPixel * 2.2);
      float shade = 0.0;
      vec2 dir = vec2(1.0,0.0);
      const mat2 turn = mat2(-0.737369, 0.67549, -0.67549, -0.737369);
      for(int i=0; i<12; ++i) {
        float s = (float(i)+0.6) / 12.0;
        vec2 offset = floor(dir * (1.2 + span * s*s) + 0.5);
        vec3 v = positionAt(vUv + pixel * offset) - p;
        float len = max(0.00001, length(v));
        float cosine = max(dot(v,n)/len - 0.115, 0.0);
        shade += cosine * (1.0 - smoothstep(0.48, 1.94, len / reach));
        dir = turn * dir;
      }
      // Preserve ambient fill, including dark workwear and night lighting.
      color.rgb *= 1.0 - min(0.49, 0.17 * shade);
    }
    gl_FragColor = color;
  }
`

export function createContactLighting(renderer, scene, bloom) {
  const composer = new EffectComposer(renderer)
  const render = new RenderPass(scene, null)
  const surface = new ShaderPass({
    name: 'BimContactLighting',
    uniforms: {
      tDiffuse: { value: null }, tDepth: { value: null }, radius: { value: 0 },
      pixel: { value: new THREE.Vector2() }, frustum: { value: new THREE.Vector2() }, clip: { value: new THREE.Vector2() },
    },
    vertexShader: 'varying vec2 vUv; void main(){ vUv=uv; gl_Position=vec4(position.xy,0.,1.); }',
    fragmentShader: contactFragment,
  })
  const output = new OutputPass()
  composer.addPass(render)
  composer.addPass(surface)
  if (bloom) composer.addPass(bloom)
  composer.addPass(output)
  const source = composer.readBuffer
  source.depthTexture = new THREE.DepthTexture(source.width, source.height)
  composer.writeBuffer.depthBuffer = false
  const u = surface.uniforms
  u.tDepth.value = source.depthTexture
  const supported = renderer.extensions.has('EXT_color_buffer_float') || renderer.extensions.has('EXT_color_buffer_half_float')
  function resize(w, h) {
    composer.setPixelRatio(renderer.getPixelRatio())
    composer.setSize(w, h)
    // Budget multisampling for only the first pass. The second pass and output
    // swap twice, returning the depth attachment to the scene for the next frame.
    const samples = source.width * source.height <= 2350000 ? Math.min(4, renderer.capabilities.maxSamples) : 0
    if (samples !== source.samples) { source.dispose(); source.samples = samples }
    u.pixel.value.set(1 / source.width, 1 / source.height)
  }
  function draw(camera, radius, delta = 0) {
    if (!supported || (!radius && !bloom?.enabled)) return renderer.render(scene, camera)
    render.camera = camera
    u.radius.value = radius
    u.clip.value.set(camera.near, 1 - camera.near / camera.far)
    const projection = camera.projectionMatrix.elements
    u.frustum.value.set(1 / projection[0], 1 / projection[5])
    composer.render(delta)
  }
  function dispose() {
    composer.dispose()
    render.dispose()
    surface.dispose()
    output.dispose()
  }
  return { resize, draw, dispose }
}
