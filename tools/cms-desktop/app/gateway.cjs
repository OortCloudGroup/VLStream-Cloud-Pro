'use strict'
const http=require('node:http')
const https=require('node:https')
const path=require('node:path')
const fs=require('node:fs')
const {pipeline}=require('node:stream')
const mime={js:'text/javascript',mjs:'text/javascript',json:'application/json',css:'text/css',html:'text/html',wasm:'application/wasm',png:'image/png',webp:'image/webp',svg:'image/svg+xml',jpg:'image/jpeg',jpeg:'image/jpeg',gif:'image/gif',ttf:'font/ttf',woff:'font/woff',woff2:'font/woff2',ico:'image/x-icon',mp4:'video/mp4',mp3:'audio/mpeg',wav:'audio/wav',glb:'model/gltf-binary',gltf:'model/gltf+json'}
module.exports=async function gateway({at,apiPort,extra,key,pub,port}){
  const base='/bus/vls-ui/', root=at('cms/frontend')
  const dests={'wvp-server':extra.WVP_ORIGIN,'camera-rtc':extra.CAMERA_RTC_ORIGIN,'vls-server':'http://127.0.0.1:'+apiPort}
  const server=http.createServer((req,res)=>route(req,res))
  server.on('upgrade',(req,socket,head)=>route(req,null,socket,head))
  function route(req,res,socket,head) {
    const refuse=(code=404)=>{if(socket)socket.destroy();else if(!res.headersSent){res.writeHead(code);res.end()}else res.destroy()}
    const host='127.0.0.1:'+server.address().port
    if(req.headers.host!==host || req.headers['x-vlstream-window']!==key)return refuse(403)
    const raw=req.url.split('?')[0]
    let name
    try{name=decodeURIComponent(raw)}catch{return refuse(400)}
    if(/[\x00-\x1f\\:%]|(?:^|\/)\.\.?(?:$|\/)/.test(name))return refuse()
    if(res && name.startsWith(base)){
      if(!['GET','HEAD'].includes(req.method))return refuse(405)
      res.setHeader('X-Content-Type-Options','nosniff')
      res.setHeader('Cache-Control','no-store')
      res.setHeader('X-Frame-Options','SAMEORIGIN')
      if(name===base+'cms-config.js'){
        res.setHeader('Content-Type','text/javascript')
        return res.end('window.__VLSTREAM_CMS__='+JSON.stringify({loginPublicKey:pub,videoConfigured:!!extra.WVP_ORIGIN,desktop:true})+';')
      }
      let file=path.resolve(root,name.slice(base.length)||'index.html')
      if(!file.startsWith(root+path.sep))return refuse()
      if(!fs.statSync(file,{throwIfNoEntry:false})?.isFile())file=path.join(root,'index.html')
      res.setHeader('Content-Type',mime[path.extname(file).slice(1).toLowerCase()]||'application/octet-stream')
      res.setHeader('Content-Length',fs.statSync(file).size)
      return pipeline(fs.createReadStream(file),res,()=>{})
    }
    const m=raw.match(/^\/bus\/(?:apaas-)?(vls-server|wvp-server|camera-rtc)\//)
    // LocationTaskCompatController serves the event API at the origin, outside /bus.
    const task=res && req.method==='POST' && /^\/task\/v[12]\/[a-zA-Z0-9_]+$/.test(raw)
    if((!m && !task) || /\/(internal|actuator|druid|swagger-ui|v3\/api-docs)(?:[;/]|$)/i.test(name))return refuse()
    const kind=task?'vls-server':m[1],suffix=task?req.url:req.url.slice(m[0].length-1)
    if(!dests[kind] && res){
      res.writeHead(503,{'Content-Type':'application/json; charset=utf-8'})
      return res.end(JSON.stringify({code:503,msg:'视频服务尚未配置，请从顶部信息按钮打开本机数据目录，编辑 integrations.json。'}))
    }
    let dest
    try{dest=new URL(dests[kind])}catch{return refuse(502)}
    if(!['http:','https:'].includes(dest.protocol)||dest.username||dest.password||dest.pathname!=='/')return refuse(502)
    const headers={...req.headers,host:kind==='vls-server'?host:dest.host}
    for(const h of ['x-vlstream-window','appid','secretkey','requesttype','x-forwarded-for','x-real-ip','forwarded','proxy-authorization'])delete headers[h]
    if(kind==='vls-server'){
      headers['x-forwarded-for']='127.0.0.1'
      headers['x-forwarded-proto']='http'
      headers.requesttype='app'
      if(/^\/vls\/assistant(?:\/|\?|$)/.test(suffix)){
        headers.appid=extra.CMS_PLATFORM_APP_ID||''
        headers.secretkey=extra.CMS_PLATFORM_SECRET_KEY||''
      }
    }
    const lib=dest.protocol==='https:'?https:http
    try{
      const upstream=lib.request(dest,{method:req.method,headers,path:suffix,timeout:900000})
      upstream.on('error',()=>refuse(502)).on('timeout',()=>upstream.destroy())
      upstream.on('response',reply=>{
        if(!res){reply.destroy();return refuse(502)}
        res.writeHead(reply.statusCode,reply.headers)
        pipeline(reply,res,()=>{})
      })
      if(socket){
        upstream.once('upgrade',(reply,remote,buffer)=>{
          const lines=['HTTP/1.1 101 Switching Protocols']
          for(let i=0;i<reply.rawHeaders.length;i+=2)lines.push(reply.rawHeaders[i]+': '+reply.rawHeaders[i+1])
          socket.write(lines.join('\r\n')+'\r\n\r\n')
          if(buffer.length)socket.write(buffer)
          if(head.length)remote.write(head)
          socket.on('error',()=>remote.destroy()).on('close',()=>remote.destroy())
          remote.on('error',()=>socket.destroy()).on('close',()=>socket.destroy())
          remote.pipe(socket).pipe(remote)
        })
        upstream.end()
      }else{
        res.on('close',()=>{if(!res.writableEnded)upstream.destroy()})
        req.on('aborted',()=>upstream.destroy()).pipe(upstream)
      }
    }catch{return refuse(502)}
  }
  await new Promise((resolve,reject)=>{
    server.once('error',e=>{
      if(e.code==='EADDRINUSE'||e.code==='EACCES'){server.once('error',reject);server.listen(0,'127.0.0.1',resolve)}
      else reject(e)
    })
    server.listen(port,'127.0.0.1',resolve)
  })
  return server
}
