'use strict'
const {test}=require('node:test')
const assert=require('node:assert/strict')
const {begin,finish}=require('./app/cloud-login.cjs')
const origin='http://127.0.0.1:31267'
const callback=origin+'/bus/vls-ui/cloud-platform/callback'
const platform='https://workup.oortcloudsmart.com:2443'
const signIn=platform+'/bus/apaas-web/loginPage/index.html?appname=VLStream&redirect_uri='+encodeURIComponent(callback)+'#/'
const attempt=()=>begin(signIn,origin)
function complete(flow,payload='access_token=test-proof&tenant_id=tenant'){
  return callback+'?state='+flow.state+'&'+payload
}

test('only the official login page requesting this exact desktop callback opens',()=>{
  const flow=attempt()
  const start=new URL(flow.start)
  assert.equal(start.origin,platform)
  assert.equal(start.searchParams.get('redirect_uri'),callback+'?state='+flow.state)
  assert.notEqual(attempt().state,flow.state)
  for(const u of [
    signIn.replace('https:','http:'),signIn.replace(':2443',':443'),
    signIn.replace('workup.','workup.invalid.'),signIn.replace('/index.html','/account'),
    signIn.replace('VLStream','other'),signIn.replace('31267','31268'),
    signIn.replace('callback','external'),signIn.replace('https://','https://user@')
  ])assert.equal(begin(u,origin),undefined)
})

test('the SSO response travels as a fragment and retains no extraneous fields',()=>{
  const flow=attempt()
  const result=new URL(finish(complete(flow,'access_token=test%2Bproof&tenant_id=tenant&other=secret'),flow))
  assert.equal(result.origin+result.pathname,callback)
  assert.equal(result.search,'')
  assert.equal(result.hash,'#access_token=test%2Bproof&tenant_id=tenant')
  assert.equal(finish(complete(flow,'accessToken=ok&tenantId=t'),flow),callback+'#access_token=ok&tenant_id=t')
})

test('reject stale, confused or untrusted callbacks before reloading the console',()=>{
  const flow=attempt()
  const ok=complete(flow)
  for(const u of [ok.replace('127.0.0.1','localhost'),ok.replace(':31267',':31268'),
    ok.replace('/callback','/another-page'),ok.replace('http://','http://user@'),
    ok+'&token=duplicate',ok+'&tenant_id=other',ok+'&error=cancelled',ok+'#unexpected',
    ok+'&state=duplicate',complete(flow,'access_token=bad%0aheader'),complete(flow,'access_token='),
    complete(flow,'access_token='+'a'.repeat(8193))])assert.equal(finish(u,flow),undefined)
  assert.equal(finish(ok,attempt()),undefined)
  assert.equal(finish(ok,{...flow,expires:Date.now()-10}),undefined)
})
