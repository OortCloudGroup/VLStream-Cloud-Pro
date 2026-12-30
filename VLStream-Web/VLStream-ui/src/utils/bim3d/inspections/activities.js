import { parkActivities } from './parks.js'
import { cateringActivities } from './catering.js'
import { civicActivities } from './civic.js'
import { studioActivities } from './studio.js'
import { careActivities } from './care.js'
import { accessActivities } from './access.js'
import { safetyActivities } from './safety.js'
import { factoryActivities } from './factory.js'
import { logisticsActivities } from './logistics.js'
import { vehicleActivities } from './vehicles.js'
import { waterActivities } from './waterworks.js'
import { utilityActivities } from './utilities.js'
import { harvestActivities } from './harvest.js'
import { farmActivities } from './livestock.js'
import { person } from './people.js'
import { contact } from './tools.js'

export const activities = {
  ...parkActivities,
  ...cateringActivities,
  ...civicActivities,
  ...studioActivities,
  ...careActivities,
  ...accessActivities,
  ...safetyActivities,
  ...factoryActivities,
  ...logisticsActivities,
  ...vehicleActivities,
  ...waterActivities,
  ...utilityActivities,
  ...harvestActivities,
  ...farmActivities,
}

// One choreography for the site and both inspection cameras. Keeping the
// operator and the equipment in the same local frame preserves moving grips.
export function buildActivity(kit, entry) {
  const shot = activities[entry.action](kit, entry.action)
  const operator = person(kit, entry.role, shot).parent
  contact(kit, operator.position.x, operator.position.z, 1.41, 1.04, 0.007)
  return { shot, operator }
}
