import smCrypto from 'sm-crypto'

// Only the public half of the deployment's SM2 pair belongs in the web app.
export function cmsLoginPublicKey(config) {
  const key = typeof config?.loginPublicKey === 'string' ? config.loginPublicKey.trim() : ''
  return /^04[0-9a-f]{128}$/i.test(key) && smCrypto.sm2.verifyPublicKey(key) ? key : ''
}
