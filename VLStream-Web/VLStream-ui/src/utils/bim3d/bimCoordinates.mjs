export const WORLD_WIDTH = 400
export const WORLD_DEPTH = 248
export const PLAN_WIDTH = 1000
export const PLAN_HEIGHT = 620
export const PLAN_BOUNDS = Object.freeze({ minX: 24, maxX: 976, minY: 24, maxY: 596 })

const scale = PLAN_WIDTH / WORLD_WIDTH
const clamp = (value, min, max) => Math.min(max, Math.max(min, value))

export function clampPlanPoint(x, y) {
  return { x: clamp(x, PLAN_BOUNDS.minX, PLAN_BOUNDS.maxX), y: clamp(y, PLAN_BOUNDS.minY, PLAN_BOUNDS.maxY) }
}

export function worldToPlan(wx, wz) {
  return clampPlanPoint((wx + WORLD_WIDTH / 2) * scale, (wz + WORLD_DEPTH / 2) * scale)
}

export function planToWorld(x, y) {
  return { wx: clamp(x, 0, PLAN_WIDTH) / scale - WORLD_WIDTH / 2, wz: clamp(y, 0, PLAN_HEIGHT) / scale - WORLD_DEPTH / 2 }
}
