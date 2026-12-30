import { DetailMesh } from './detailMesh.js'

// Lighter silhouettes for colleagues and visitors around the main operator.
export function occupant(kit, x, y, z, yaw, scale, variant = 'visitor', index = 0) {
  const seated = variant === 'desk', highVis = variant === 'technician'
  const skin = index % 3 ? '#bc8261' : '#ddaa84', trousers = index % 2 ? '#273f53' : '#323942'
  const coat = highVis ? '#ee9226' : variant === 'medical' ? '#59b4a8' : variant === 'chef' ? '#f3efe3'
    : ['#e7ddc6', '#27617c', '#8e5033', '#5b738d', '#34495c', '#edb570'][index % 6]
  const body = new DetailMesh(), hip = seated ? 0.56 : 0.9
  body.profile(coat, [[hip - 0.06, 0.162, 0.123], [hip + 0.18, 0.146, 0.114, 0.014],
    [hip + 0.43, 0.223, 0.126, 0.046], [hip + 0.53, 0.182, 0.096, 0.065], [hip + 0.56, 0.073, 0.083, 0.069]], 9)
  body.span(skin, [0, hip + 0.51, 0.07], [0, hip + 0.66, 0.095], 0.07)
  body.oval(skin, [0, hip + 0.708, 0.1], [0.108, 0.147, 0.127], 0.12, 0, 8)
  const cap = highVis || ['chef', 'medical'].includes(variant)
  body.oval(cap ? variant === 'medical' ? '#66c5c5' : '#f6f3df' : '#251e19',
    [0, hip + 0.782, 0.08], [cap ? 0.142 : 0.114, cap ? 0.12 : 0.105, cap ? 0.165 : 0.132], 0.28, 0, 8)
  if (highVis) {
    body.oval('#ede8cf', [0, hip + 0.769, 0.105], [0.16, 0.014, 0.193], 0.09)
    body.span('#f5ea9b', [0, hip + 0.19, 0.016], [0, hip + 0.23, 0.021], 0.15, 0.16)
  }
  for (const s of [-1, 1]) {
    const stride = s * (index % 2 ? 0.148 : 0.084)
    const knee = [s * 0.107, 0.47, seated ? 0.398 : 0.069 + stride * 0.6]
    const foot = [s * 0.119, 0.11, seated ? 0.434 : stride]
    body.span(trousers, [s * 0.082, hip, 0], knee, 0.099, 0.077, 6)
    body.span(trousers, knee, foot, 0.077, 0.055, 6)
    body.oval('#211f1e', [foot[0], 0.063, foot[2] + 0.039], [0.072, 0.061, 0.139], 0, 0, 6)
    const elbow = [s * 0.235, hip + 0.198, seated ? 0.176 : -0.016 - stride * 0.3]
    const wrist = [s * 0.17, hip + (seated ? 0.239 : -0.046), seated ? 0.457 : 0.12 - stride]
    body.span(coat, [s * 0.18, hip + 0.432, 0.042], elbow, 0.079, 0.062, 6)
    body.span(coat, elbow, wrist, 0.065, 0.046, 6)
    body.oval(skin, wrist, [0.044, 0.07, 0.058], seated ? 1.1 : 0, 0, 6)
  }
  // Rigid mount keeps a person together when a storey is clipped at waist height.
  const pose = kit.moving('occupant', x, y, z)
  pose.parent.rotation.y = yaw
  pose.parent.scale.setScalar(scale)
  body.mount(pose, 'staff and visitors')
}
