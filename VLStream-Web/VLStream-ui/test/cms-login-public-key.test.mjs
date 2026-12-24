import test from 'node:test'
import assert from 'node:assert/strict'
import smCrypto from 'sm-crypto'
import { cmsLoginPublicKey } from '../src/utils/cmsLoginPublicKey.mjs'

test('CMS accepts a deployment SM2 public key for the existing login cipher mode', () => {
  const { publicKey, privateKey } = smCrypto.sm2.generateKeyPairHex()
  const key = cmsLoginPublicKey({ loginPublicKey: ' ' + publicKey + ' ' })
  const encrypted = smCrypto.sm2.doEncrypt('test-only', key, 0)
  assert.equal(smCrypto.sm2.doDecrypt(encrypted, privateKey, 0), 'test-only')
})

test('CMS rejects missing, malformed and invalid public keys without a fallback', () => {
  assert.equal(cmsLoginPublicKey(), '')
  for (const loginPublicKey of [null, 123, {}, '', '04', 'g'.repeat(130), '04' + '0'.repeat(128)]) {
    assert.equal(cmsLoginPublicKey({ loginPublicKey }), '')
  }
})
