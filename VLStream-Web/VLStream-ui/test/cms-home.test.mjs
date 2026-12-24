import test from 'node:test'
import assert from 'node:assert/strict'
import { guestReturnPath, takeGuestDraft } from '../src/utils/cmsHome.mjs'
import { safeAuthReturnPath } from '../src/utils/authRedirect.mjs'

function memory() {
  const values = new Map()
  return {
    getItem: key => values.get(key),
    setItem: (key, value) => values.set(key, value),
    removeItem: key => values.delete(key),
    get size() { return values.size }
  }
}

test('guest prompt stays outside the login URL and can be restored only once in the same tab', () => {
  const tab = memory()
  const prompt = '查看设备\n北门 & 东门'
  const path = guestReturnPath(prompt, tab)
  assert.match(path, /^\/ai\?resume=[0-9a-f]{32}$/)
  assert.equal(safeAuthReturnPath(path, '/bus/vls-ui/', 'https://example.invalid'), path)
  const ref = path.split('=')[1]
  assert.equal(takeGuestDraft(ref, memory()), '')
  assert.equal(takeGuestDraft(ref, tab), prompt)
  assert.equal(takeGuestDraft(ref, tab), '')
  assert.equal(tab.size, 0)
})

test('cancelled, mismatched, expired and future login drafts never populate another session', () => {
  const tab = memory()
  const save = () => guestReturnPath('inspect', tab, 500).split('=')[1]
  const first = save()
  save()
  assert.equal(takeGuestDraft(first, tab, 501), '')
  assert.equal(takeGuestDraft(save(), tab, 500 + 600000), '')
  assert.equal(takeGuestDraft(save(), tab, 499), '')
  save()
  assert.equal(guestReturnPath(' ', tab), '/ai')
  assert.equal(tab.size, 0)
})

test('draft length is limited and bad browser state does not stop login', () => {
  const tab = memory()
  const id = guestReturnPath('x'.repeat(2000), tab).split('=')[1]
  assert.equal(takeGuestDraft(id, tab).length, 1000)
  assert.equal(takeGuestDraft(id, { getItem: () => 'bad', removeItem() {} }), '')
  assert.equal(takeGuestDraft(id, { getItem() { throw Error('unavailable') } }), '')
})
