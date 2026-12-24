const draftKey = 'vls.cms.guest-draft'
const maxAge = 10 * 60 * 1000

// Pass only a random reference through the sign-in redirect. No command is queued.
export function guestReturnPath(text, storage, now = Date.now()) {
  storage.removeItem(draftKey)
  if (!text?.trim()) return '/ai'
  const id = Array.from(crypto.getRandomValues(new Uint32Array(4)), n => n.toString(16).padStart(8, '0')).join('')
  storage.setItem(draftKey, JSON.stringify({ id, text: text.slice(0, 1000), created: now }))
  return '/ai?resume=' + id
}

export function takeGuestDraft(id, storage, now = Date.now()) {
  try {
    const saved = storage.getItem(draftKey)
    storage.removeItem(draftKey)
    if (!saved || typeof id !== 'string' || !/^[a-f0-9]{32}$/.test(id)) return ''
    const draft = JSON.parse(saved)
    if (id !== draft.id || !Number.isFinite(draft.created) || typeof draft.text !== 'string') return ''
    const age = now - draft.created
    return age >= 0 && age < maxAge ? draft.text.slice(0, 1000) : ''
  } catch {
    return ''
  }
}
