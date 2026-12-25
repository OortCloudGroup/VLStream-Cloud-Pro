'use strict'
const {randomBytes}=require('node:crypto')
const platform='https://workup.oortcloudsmart.com:2443'
const login='/bus/apaas-web/loginPage/index.html'
const callback='/bus/vls-ui/cloud-platform/callback'
const lifetime=30*60*1000

function begin(href,origin){
  let url
  try{url=new URL(href)}catch{return}
  if(url.origin!==platform || url.pathname!==login || url.username || url.password ||
    url.searchParams.get('appname')!=='VLStream' || url.searchParams.get('redirect_uri')!==origin+callback)return
  const state=randomBytes(24).toString('hex')
  const destination=new URL(callback,origin)
  destination.searchParams.set('state',state)
  const start=new URL(login,platform)
  start.searchParams.set('appname','VLStream')
  start.searchParams.set('redirect_uri',destination.href)
  start.hash='/'
  return {start:start.href,state,origin,expires:Date.now()+lifetime}
}

function finish(href,flow){
  const url=new URL(href), p=url.searchParams
  if(url.origin!==flow.origin || url.pathname!==callback || url.username || url.password ||
     url.hash || p.has('error') || Date.now()>=flow.expires || p.getAll('state').length!==1 ||
     p.get('state')!==flow.state)return
  const tokens=['access_token','accessToken','token'].flatMap(k=>p.getAll(k))
  const tenants=['tenant_id','tenantId'].flatMap(k=>p.getAll(k))
  if(tokens.length!==1 || !tokens[0] || tokens[0].length>8192 || tenants.length>1 ||
    (tenants[0]||'').length>256 || [...tokens,...tenants].some(s=>/[^\x21-\x7e]/.test(s)))return
  // The Vue callback consumes the fragment synchronously and replaces the URL.
  // Never send the proof in a request to the loopback HTTP server.
  return flow.origin+callback+'#access_token='+encodeURIComponent(tokens[0])+
    (tenants[0]?'&tenant_id='+encodeURIComponent(tenants[0]):'')
}

function bindCloudLogin(parent,consoleView,origin){
  const {BrowserWindow,dialog}=require('electron')
  let active
  const warn=detail=>{
    if(!parent.isDestroyed())dialog.showMessageBox(parent,{type:'warning',message:'OortCloud 授权未完成',detail,buttons:['知道了']})
  }
  function open(href){
    const flow=begin(href,origin)
    if(!flow)return false
    if(active){active.win.focus();return true}
    const win=new BrowserWindow({
      parent,modal:true,show:false,width:940,height:730,minWidth:640,minHeight:540,
      title:'登录 OortCloud · VLStream CMS',autoHideMenuBar:true,
      webPreferences:{partition:'cloud-'+randomBytes(16).toString('hex'),nodeIntegration:false,
        contextIsolation:true,sandbox:true,webSecurity:true,allowRunningInsecureContent:false,devTools:false}
    })
    const auth=win.webContents, ses=auth.session
    const job={win}
    active=job
    const timer=setTimeout(()=>end(null,'授权已超时，请重新登录。'),lifetime)
    function end(result,problem){
      if(active!==job)return
      active=null
      clearTimeout(timer)
      if(!win.isDestroyed())win.destroy()
      ses.clearStorageData().catch(()=>{})
      ses.clearCache().catch(()=>{})
      if(consoleView.isDestroyed() || !consoleView.getURL().startsWith(origin+'/bus/vls-ui/'))return
      if(result){
        consoleView.loadURL(result).catch(()=>warn('返回工作区失败，请重试。'))
      }else{
        consoleView.executeJavaScript("for(const k of ['modelHubAuthPendingAt','modelHubReturnLocation','modelHubAuthCallbackPath','pendingPublishToModelHub'])sessionStorage.removeItem(k)").catch(()=>{})
        if(problem && !job.cancelled)warn(problem)
      }
    }
    function navigate(event,target){
      const url=new URL(target)
      if(url.origin===platform && !url.username && !url.password)return
      event.preventDefault()
      if(url.origin===origin && url.pathname===callback){
        const trusted=auth.getURL().startsWith(platform+'/')
        const result=trusted && finish(target,flow)
        end(result,'登录回调已过期或不匹配，请重新授权。')
      }else{
        end(null,'请使用 OortCloud 账号、手机号或扫码登录。')
      }
    }
    ses.setPermissionRequestHandler((_w,_p,answer)=>answer(false))
    ses.setPermissionCheckHandler(()=>false)
    ses.on('will-download',e=>e.preventDefault())
    // A remote page never receives the local window key or access to localhost.
    ses.webRequest.onBeforeRequest({urls:['http://127.0.0.1/*','http://localhost/*']},(_d,done)=>done({cancel:true}))
    auth.setWindowOpenHandler(()=>({action:'deny'}))
    auth.on('will-attach-webview',event=>event.preventDefault())
    auth.on('will-navigate',navigate)
    auth.on('will-redirect',(event,url,_same,main)=>{if(main)navigate(event,url)})
    auth.on('did-fail-load',(_e,code,_desc,_url,main)=>{
      if(main && code!==-3)end(null,'无法连接 OortCloud，请检查网络后重试。')
    })
    auth.on('render-process-gone',()=>end(null,'登录窗口已关闭，请重试。'))
    win.once('close',()=>{job.cancelled=true})
    win.once('closed',()=>end())
    win.once('ready-to-show',()=>{if(active===job)win.show()})
    win.loadURL(flow.start).catch(()=>end(null,'无法打开 OortCloud 登录页，请检查网络后重试。'))
    return true
  }
  consoleView.on('destroyed',()=>{if(active)active.win.destroy()})
  return open
}
module.exports={bindCloudLogin,begin,finish}
