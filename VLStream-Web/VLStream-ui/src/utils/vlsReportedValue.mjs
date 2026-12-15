const hasOwn = (obj, key) => Object.prototype.hasOwnProperty.call(obj, key)

function isPlainObject(value) {
  return value !== null && typeof value === 'object' && !Array.isArray(value)
}

function isPresentValue(value) {
  if (value === undefined || value === null) {
    return false
  }
  if (typeof value === 'string') {
    return value.trim() !== ''
  }
  if (typeof value === 'number') {
    return Number.isFinite(value)
  }
  return true
}

function parseJsonValue(raw) {
  if (typeof raw === 'string') {
    const trimmed = raw.trim()
    if (!trimmed) {
      return undefined
    }
    try {
      return JSON.parse(trimmed)
    } catch {
      return undefined
    }
  }
  return raw
}

function parseJsonObject(raw) {
  const parsed = parseJsonValue(raw)
  return isPlainObject(parsed) ? parsed : undefined
}

function parseJsonArray(raw) {
  const parsed = parseJsonValue(raw)
  return Array.isArray(parsed) ? parsed : undefined
}

function readOwnPresent(obj, key) {
  if (!isPlainObject(obj) || !hasOwn(obj, key)) {
    return undefined
  }
  const value = obj[key]
  return isPresentValue(value) ? value : undefined
}

export function vlsReportedValue(device, reported, identifier) {
  if (typeof identifier !== 'string' || identifier.length === 0) {
    return undefined
  }

  const reportedValue = readOwnPresent(reported, identifier)
  if (reportedValue !== undefined) {
    return reportedValue
  }

  if (!isPlainObject(device)) {
    return undefined
  }

  switch (identifier) {
    case 'firmware_version':
      return readOwnPresent(device, 'firmwareVersion')
    case 'cpu_usage': {
      const telemetry = hasOwn(device, 'telemetryJson') ? parseJsonObject(device.telemetryJson) : undefined
      return readOwnPresent(telemetry, 'cpu')
    }
    case 'mem_usage': {
      const telemetry = hasOwn(device, 'telemetryJson') ? parseJsonObject(device.telemetryJson) : undefined
      return readOwnPresent(telemetry, 'mem')
    }
    case 'ai_enabled': {
      const serviceStatus = hasOwn(device, 'serviceStatusJson') ? parseJsonObject(device.serviceStatusJson) : undefined
      return readOwnPresent(serviceStatus, 'aiInfer')
    }
    case 'deployed_models':
      return hasOwn(device, 'modelsJson') ? parseJsonArray(device.modelsJson) : undefined
    default:
      return undefined
  }
}

export default vlsReportedValue
