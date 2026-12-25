'use strict'
const {test} = require('node:test')
const assert = require('node:assert/strict')
const {createServer} = require('node:http')
const gateway = require('./app/gateway.cjs')
const {mediaConfig,seed} = require('./app/standalone.cjs')

test('desktop gateway confines the window key and platform headers', async t => {
  const api = createServer((req,res) => {
    res.writeHead(200, {'Content-Type':'application/json'})
    res.end(JSON.stringify({url:req.url,headers:req.headers}))
  })
  await new Promise(resolve => api.listen(0,'127.0.0.1',resolve))
  t.after(()=>api.close())
  const extra = {CMS_PLATFORM_APP_ID:'example', CMS_PLATFORM_SECRET_KEY:'dummy'}
  const server = await gateway({at:()=>__dirname,port:0,key:'test-window',pub:'public-key',apiPort:api.address().port,extra})
  t.after(()=>server.close())
  const root = 'http://127.0.0.1:'+server.address().port
  const get = (route) => fetch(root+route,{headers:{'x-vlstream-window':'test-window',secretkey:'from-browser',appid:'ignored'}})
  assert.equal((await fetch(root+'/bus/vls-ui/cms-config.js')).status,403)
  const config = await (await get('/bus/vls-ui/cms-config.js')).text()
  assert.match(config,/"videoConfigured":false/)
  assert.doesNotMatch(config,/dummy|test-window|from-browser/)
  assert.equal((await get('/bus/wvp-server/devices')).status,503)
  assert.equal((await get('/bus/apaas-vls-server/actuator/health')).status,404)
  assert.equal((await get('/bus/vls-server/%69nternal/test')).status,404)
  for(const route of ['/task/v1/event_list','/task/v2/event_group_list']){
    const response=await fetch(root+route+'?page=1',{method:'POST',headers:{'x-vlstream-window':'test-window'},body:'{}'})
    const request=await response.json()
    assert.equal(request.url,route+'?page=1')
    assert.equal(request.headers['x-vlstream-window'],undefined)
    assert.equal(request.headers.secretkey,undefined)
    assert.equal((await get(route)).status,404)
  }
  for(const route of ['/task/v3/event_list','/task/v1/internal/check','/task/v2/%61ctuator']){
    assert.equal((await fetch(root+route,{method:'POST',headers:{'x-vlstream-window':'test-window'}})).status,404)
  }
  const normal = await (await get('/bus/apaas-vls-server/system/dept/list?active=1')).json()
  assert.equal(normal.url,'/system/dept/list?active=1')
  assert.equal(normal.headers['x-vlstream-window'],undefined)
  assert.equal(normal.headers.secretkey,undefined)
  assert.equal(normal.headers.appid,undefined)
  const assistant = await (await get('/bus/vls-server/vls/assistant/access')).json()
  assert.equal(assistant.headers.secretkey,'dummy')
  assert.equal(assistant.headers.appid,'example')
  assert.equal(assistant.headers['x-vlstream-window'],undefined)
})

test('device requests preserve the CMS session and never send local window or platform keys', async t => {
  const api=createServer((req,res)=>{
    res.setHeader('Content-Type','application/json')
    res.end(JSON.stringify({url:req.url,headers:req.headers}))
  })
  await new Promise(resolve=>api.listen(0,'127.0.0.1',resolve))
  t.after(()=>api.close())
  const extra={WVP_ORIGIN:'http://127.0.0.1:'+api.address().port,CMS_PLATFORM_SECRET_KEY:'example'}
  const server=await gateway({at:()=>__dirname,port:0,key:'window',pub:'public',apiPort:1,extra})
  t.after(()=>server.close())
  const origin='http://127.0.0.1:'+server.address().port
  for(const path of ['/device/classification/tree?categoryType=REGION','/vlstream/device/list','/vlstream/device/media/status']){
    const url=origin+'/bus/wvp-server'+path
    assert.equal((await fetch(url)).status,403)
    const result=await (await fetch(url,{headers:{'x-vlstream-window':'window','x-wvp-auth-source':'vlstream',authorization:'Bearer sample',secretkey:'drop'}})).json()
    assert.equal(result.url,path)
    assert.equal(result.headers.authorization,'Bearer sample')
    assert.equal(result.headers['x-wvp-auth-source'],'vlstream')
    assert.equal(result.headers['x-vlstream-window'],undefined)
    assert.equal(result.headers.secretkey,undefined)
  }
})

test('standalone media registers the WVP heartbeat on boot and enables loopback WebRTC',()=>{
  const ini=mediaConfig({http:28080,rtsp:28554,rtmp:21935,rtp:21000,rtc:28000,devicePort:29080,secret:'test'})
  assert.match(ini,/^listen_ip=127\.0\.0\.1$/m)
  assert.match(ini,/^\[rtc\]\nport=28000\ntcpPort=28000\nexternIP=127\.0\.0\.1$/m)
  assert.match(ini,/^\[hook\]\nenable=1\nalive_interval=10\non_server_keepalive=http:\/\/127\.0\.0\.1:29080\/index\/hook\/on_server_keepalive$/m)
  assert.doesNotMatch(ini,/undefined|0\.0\.0\.0/)
})

test('event applications and provider setup only add missing rows',()=>{
  assert.throws(()=>seed('invalid'))
  const sql=seed('1'.repeat(32))
  for(const table of ['workorder_app','wf_form_app','vls_llm_provider']){
    assert.ok(sql.includes('INSERT INTO '+table+' '))
    assert.ok(sql.includes('WHERE NOT EXISTS (SELECT 1 FROM '+table+' WHERE'))
  }
  assert.doesNotMatch(sql,/\b(?:DELETE|TRUNCATE|DROP|UPDATE|REPLACE)\b/i)
})
