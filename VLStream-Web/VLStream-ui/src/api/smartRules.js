import request from '@/utils/request'
import { authManager } from '@/utils/auth'
import { verifySmartReadback } from '@/utils/smartRuleProtocol.mjs'

const SMART_RULES_BASE = '/vls/smart-rules'
const DEFAULT_TIMEOUT = 28000

export const getSmartRuleCapabilities = (deviceId, options = {}) => request({
  url: `${SMART_RULES_BASE}/capabilities`,
  method: 'get',
  params: { deviceId },
  timeout: options.timeout ?? DEFAULT_TIMEOUT,
  silentError: true,
  signal: options.signal
})

export const getSmartRuleConfig = (deviceId, options = {}) => request({
  url: `${SMART_RULES_BASE}/config`,
  method: 'get',
  params: { deviceId },
  timeout: options.timeout ?? DEFAULT_TIMEOUT,
  silentError: true,
  signal: options.signal
})

export const saveSmartRuleConfig = (deviceId, { revision, rules }, options = {}) => request({
  url: `${SMART_RULES_BASE}/config`,
  method: 'post',
  data: { deviceId, revision, rules },
  timeout: options.timeout ?? DEFAULT_TIMEOUT,
  silentError: true,
  signal: options.signal
})

export const captureSmartRuleReference = (deviceId, { rule_id, revision }, options = {}) => request({
  url: `${SMART_RULES_BASE}/reference`,
  method: 'post',
  data: { deviceId, rule_id, revision },
  timeout: options.timeout ?? DEFAULT_TIMEOUT,
  silentError: true,
  signal: options.signal
})

export const listSmartRuleFaces = (deviceId, ruleId, options = {}) => request({
  url: `${SMART_RULES_BASE}/faces`,
  method: 'get',
  params: { deviceId, ruleId },
  timeout: options.timeout ?? DEFAULT_TIMEOUT,
  silentError: true,
  signal: options.signal
})

export const labelSmartRuleFace = (deviceId, payload, options = {}) => request({
  url: `${SMART_RULES_BASE}/faces/label`,
  method: 'post',
  data: { deviceId, ...payload },
  timeout: options.timeout ?? DEFAULT_TIMEOUT,
  silentError: true,
  signal: options.signal
})

export function parseSmartRuleError(error, fallback = '操作失败，请稍后重试') {
  const payload = error?.data || error?.response?.data || {}
  const meta = payload?.data && typeof payload.data === 'object' ? payload.data : {}
  const code = Number(meta.deviceCode ?? payload.code ?? error?.response?.status ?? 0)
  const errCode = Number(meta.errCode ?? 0)
  const errDetail = String(meta.errDetail || '')
  const rawMessage = String(payload.msg || error?.message || fallback)
  const isNetworkTimeout = /timeout|超时/i.test(rawMessage) || code === 504 || error?.code === 'ECONNABORTED'
  const isNotDeployed = error?.response?.status === 404 || (code === 404 && !errCode)
  const message = isNotDeployed
    ? '当前后端尚未提供 Smart 规则控制接口，请更新并重启 VLS 后端后重试'
    : rawMessage
  return {
    code,
    errCode,
    errDetail,
    deviceMsg: String(meta.deviceMsg || ''),
    message,
    isTimeout: isNetworkTimeout,
    isNotDeployed,
    isRevisionConflict: errCode === 4091 || (code === 409 && errCode !== 4092 && errCode !== 4093),
    isReferencePrecondition: errCode === 4092,
    isFaceConflict: errCode === 4093,
    isFaceOversize: errCode === 4131 || code === 413,
    isFaceLowQuality: errCode === 4221 || code === 422,
    isFaceLimitReached: errCode === 4291 || code === 429
  }
}

export async function saveAndReadSmartConfig(deviceId, validated, dataOnly) {
  const identity = authManager.getIdentitySnapshot()
  const check = () => {
    if (!authManager.isIdentityCurrent(identity)) throw new Error('登录账户或租户已变化，请刷新后重试')
  }
  const { data } = await saveSmartRuleConfig(deviceId, validated)
  check()
  if (!dataOnly) return data
  const { data: confirmed } = await getSmartRuleConfig(deviceId)
  check()
  return verifySmartReadback(validated, data, confirmed)
}
