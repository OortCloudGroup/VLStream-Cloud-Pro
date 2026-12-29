import test from 'node:test'
import assert from 'node:assert/strict'
import * as THREE from 'three'
import { createThumbnailRenderer } from '../src/utils/bim3d/thumbnailRenderer.js'

function fixture(whenReady) {
  const frames = [], captures = [], releases = []
  const queue = createThumbnailRenderer({
    scheduleNext: fn => frames.push(fn), now: () => 0, getTemplate: id => ({ id }),
    createRenderer: () => ({ setSize() {}, render() {}, domElement: { toDataURL: () => `data:image/webp,${captures.at(-1)}` },
      dispose: () => releases.push('renderer'), forceContextLoss: () => releases.push('context') }),
    createMaterialLib: theme => ({ theme, whenReady, dispose: () => releases.push(theme) }),
    buildScene({ id }, { quality, themeId, lib, sunDir }) {
      assert.equal(quality, 'low'); assert.equal(lib.theme, themeId); assert.ok(Math.abs(sunDir.length() - 1) < 1e-10)
      captures.push(id); return { root: new THREE.Group(), dispose: () => releases.push(id) }
    },
  })
  return { ...queue, frames, captures, releases, step() { assert.equal(frames.length, 1); frames.shift()() } }
}

test('one capture per frame; same key shares a promise, promotes priority and caches by theme', async () => {
  const q = fixture(), first = q.renderTemplateThumbnail('a'), second = q.renderTemplateThumbnail('b')
  assert.equal(second, q.renderTemplateThumbnail('b', { priority: 9 }))
  q.step(); assert.deepEqual(q.captures, ['b']); assert.equal(await second, 'data:image/webp,b')
  q.step(); assert.equal(await first, await q.renderTemplateThumbnail('a')); assert.equal(q.frames.length, 0)
  const day = q.renderTemplateThumbnail('a', { theme: 'day' }); q.step(); await day
  q.dispose(); assert.deepEqual(q.releases, ['b','a','a','night','day','renderer','context']); assert.equal(q.getCachedThumbnail('a'), null)
})

test('card, batch and disposal cancellation settle promises without capturing cancelled jobs', async () => {
  const q = fixture(), a = q.renderTemplateThumbnail('a'), b = q.renderTemplateThumbnail('b')
  q.cancelThumbnail('a'); assert.equal(await a, null); q.step(); await b
  const batch = ['a','c'].map(id => q.renderTemplateThumbnail(id)); q.cancelPendingThumbnails()
  assert.deepEqual(await Promise.all(batch), [null, null]); const last = q.renderTemplateThumbnail('d')
  q.dispose(); assert.equal(await last, null); q.step(); assert.deepEqual(q.captures, ['b'])
})

test('an in-flight texture load cannot populate the cache after cancellation', async () => {
  let resolve
  const load = new Promise(done => { resolve = done })
  const q = fixture(() => load)
  const first = q.renderTemplateThumbnail('first')
  q.step()
  q.cancelThumbnail('first')
  const second = q.renderTemplateThumbnail('second')
  assert.equal(await first, null)
  resolve()
  await new Promise(done => setImmediate(done))
  assert.equal(q.getCachedThumbnail('first'), null)
  assert.deepEqual(q.releases, ['first'])
  q.step()
  assert.equal(await second, 'data:image/webp,second')
  q.dispose()
})

test('unavailable WebGL resolves null without repeatedly allocating contexts', async () => {
  const frames = []; let attempts = 0
  const q = createThumbnailRenderer({ scheduleNext: fn => frames.push(fn), createRenderer() { attempts++; throw Error('no WebGL') } })
  const job = q.renderTemplateThumbnail('smart-park-01'); frames.shift()(); assert.equal(await job, null)
  assert.equal(await q.renderTemplateThumbnail('smart-agri-02'), null); assert.equal(attempts, 1); q.dispose()
})
