'use strict'
const {app,BrowserWindow,WebContentsView,ipcMain,Menu,shell,dialog,session}=require('electron')
const {fork}=require('node:child_process')
const path=require('node:path')
const fs=require('node:fs')
const install=path.resolve(__dirname,'../..')
const home=path.join(process.env.LOCALAPPDATA,'VLStream CMS')
const data=path.join(home,'Instance')
const profile=path.join(home,'Profile')
for(const dir of [profile,data])fs.mkdirSync(dir,{recursive:true})
app.setPath('userData',profile)
app.setAppUserModelId('OortCloud.VLStreamCMS')
let win,view,worker,origin,closing=false,prepared=false
const validPath=['ai','workspace']
function notify(m){ if(win&&!win.isDestroyed())win.webContents.send('state',m) }
function enlarge(){
  const {width,height}=win.getContentBounds()
  if(view)view.setBounds({x:0,y:42,width,height:Math.max(1,height-42)})
}
function removeView(){
  if(!view)return
  const old=view
  view=null
  win.contentView.removeChildView(old)
  old.webContents.close()
}
function trusted(sender){return win&&!win.isDestroyed()&&sender===win.webContents}
function stop(){
  if(closing)return
  closing=true
  removeView()
  if(worker?.connected){
    notify({label:'正在关闭本机服务，请稍候',percent:88})
    worker.disconnect()
  }else win?.destroy()
}
function fail(reason){
  if(closing)return
  removeView()
  notify({error:reason})
}
async function desktop({port,key}){
  if(closing)return
  origin='http://127.0.0.1:'+port
  const ses=session.fromPartition('persist:console')
  ses.setPermissionRequestHandler((_w,_p,answer)=>answer(false))
  ses.setPermissionCheckHandler(()=>false)
  ses.webRequest.onBeforeSendHeaders((details,finish)=>{
    const requestHeaders=details.requestHeaders
    const url=new URL(details.url)
    if(url.origin===origin||url.origin===origin.replace('http:','ws:'))requestHeaders['x-vlstream-window']=key
    else delete requestHeaders['x-vlstream-window']
    finish({requestHeaders})
  })
  const v=new WebContentsView({webPreferences:{session:ses,nodeIntegration:false,contextIsolation:true,sandbox:true,webSecurity:true,allowRunningInsecureContent:false}})
  const w=v.webContents
  const cloudLogin=require('./cloud-login.cjs').bindCloudLogin(win,w,origin)
  w.setWindowOpenHandler(({url})=>{
    if(cloudLogin(url))return {action:'deny'}
    if(url.startsWith(origin+'/bus/vls-ui/'))w.loadURL(url)
    else if(/^https?:\/\//i.test(url)&&!url.startsWith(origin+'/')){
      dialog.showMessageBox(win,{message:'在浏览器中打开外部网站？',detail:new URL(url).origin,buttons:['取消','打开'],defaultId:0,cancelId:0}).then(({response})=>{if(response===1)shell.openExternal(url)})
    }
    return {action:'deny'}
  })
  w.on('will-navigate',(event,url)=>{
    if(url.startsWith(origin+'/bus/vls-ui/'))return
    event.preventDefault()
    cloudLogin(url)
  })
  w.on('will-attach-webview',event=>event.preventDefault())
  w.on('render-process-gone',()=>{if(!closing&&view===v)fail('窗口已停止响应，请重新启动。')})
  const signal=()=>{
    if(view!==v||w.isDestroyed())return
    const route=new URL(w.getURL()).pathname.split('/bus/vls-ui/')[1]||'ai'
    notify({page:route,back:w.navigationHistory.canGoBack(),forward:w.navigationHistory.canGoForward()})
  }
  w.on('did-navigate-in-page',signal)
  w.on('did-finish-load',signal)
  w.on('before-input-event',(event,input)=>{
    if(input.type!=='keyDown')return
    if(input.key==='F5'||(input.control&&input.key.toLowerCase()==='r')){event.preventDefault();w.reload()}
    if(input.alt&&input.key==='ArrowLeft'&&w.navigationHistory.canGoBack()){event.preventDefault();w.navigationHistory.goBack()}
    if(input.alt&&input.key==='ArrowRight'&&w.navigationHistory.canGoForward()){event.preventDefault();w.navigationHistory.goForward()}
  })
  await w.loadURL(origin+'/bus/vls-ui/')
  if(closing||win.isDestroyed()){w.close();return}
  win.contentView.addChildView(v)
  view=v
  win.setMinimumSize(990,620)
  enlarge()
  win.maximize()
  w.focus()
  signal()
}
function start(password){
  if(worker||closing)return
  const env={}
  for(const name of ['SystemRoot','SystemDrive','WINDIR','TEMP','TMP','USERPROFILE','LOCALAPPDATA','APPDATA','PROGRAMDATA','PROGRAMFILES','COMPUTERNAME','USERNAME','OS','PROCESSOR_ARCHITECTURE','NUMBER_OF_PROCESSORS','PATHEXT','COMSPEC']){
    if(process.env[name])env[name]=process.env[name]
  }
  env.PATH=path.join(env.SystemRoot,'System32')+';'+env.SystemRoot
  notify({label:'正在准备工作区',percent:5})
  worker=fork(path.join(__dirname,'services.cjs'),[],{cwd:data,env,windowsHide:true,execPath:path.join(install,'node/node.exe'),stdio:['ignore','ignore','ignore','ipc']})
  let failed=false
  worker.on('error',()=>{failed=true;fail('无法启动本机服务，请检查安装文件。')})
  worker.on('message',m=>{
    if(closing)return
    if(m.error){failed=true;fail(m.error)}
    else if(m.ready)desktop(m).catch(()=>fail('无法打开控制台，请退出后重试。'))
    else notify(m)
  })
  worker.on('exit',()=>{
    worker=null
    if(closing)win?.destroy()
    else if(!failed)fail('本机服务退出，请查看运行日志。')
  })
  worker.send({password})
}
if(!app.requestSingleInstanceLock())app.quit()
else {
  app.on('second-instance',()=>{if(win){if(win.isMinimized())win.restore();win.show();win.focus()}})
  app.whenReady().then(()=>{
    Menu.setApplicationMenu(null)
    win=new BrowserWindow({width:648,height:524,minWidth:580,minHeight:460,show:false,
      title:'VLStream CMS',icon:path.join(install,'VLStream.ico'),backgroundColor:'#f7faff',
      titleBarStyle:'hidden',titleBarOverlay:{color:'#eaf1fc',symbolColor:'#28374f',height:41},
      webPreferences:{preload:path.join(__dirname,'preload.cjs'),sandbox:true,contextIsolation:true,nodeIntegration:false}})
    win.on('resize',enlarge)
    win.on('close',e=>{e.preventDefault();stop()})
    win.on('closed',()=>{win=null;app.quit()})
    win.webContents.setWindowOpenHandler(()=>({action:'deny'}))
    win.webContents.on('will-navigate',e=>e.preventDefault())
    win.once('ready-to-show',()=>win.show())
    ipcMain.on('action',(event,action,arg)=>{
      if(!trusted(event.sender))return
      if(action==='boot'&&!prepared){
        prepared=true
        if(fs.existsSync(path.join(data,'mysql')))start()
        else notify({setup:true})
      }else if(action==='initialize' && typeof arg==='string' && !worker && !fs.existsSync(path.join(data,'mysql')))start(arg)
      else if(action==='quit')stop()
      else if(action==='logs')shell.openPath(path.join(data,'logs'))
      else if(action==='folder')shell.openPath(data)
      else if(action==='help')dialog.showMessageBox(win,{type:'info',title:'关于 VLStream CMS',message:'VLStream CMS  0.1.2',detail:'本机独立版 · Windows x64\n\n使用 admin 和首次启动时设置的密码登录。登录后可在「个人设置」中修改密码。\n\n已内置设备管理和媒体服务。使用真实视频需接入摄像机。使用现场服务时可在数据目录的 integrations.json 中配置 WVP_ORIGIN 和媒体地址。使用 AI 请点击右上角 OortCloud 登录并确认授权，在「大模型管理」查看可用模型。\n\n此目录含有私密配置，请勿分享。',buttons:['打开数据目录','关闭'],defaultId:1,cancelId:1}).then(({response})=>{if(response===0)shell.openPath(data)})
      else if(view){
        const w=view.webContents
        if(action==='back'&&w.navigationHistory.canGoBack())w.navigationHistory.goBack()
        if(action==='forward'&&w.navigationHistory.canGoForward())w.navigationHistory.goForward()
        if(action==='reload')w.reload()
        if(validPath.includes(action))w.loadURL(origin+'/bus/vls-ui/'+action)
      }
    })
    win.loadFile(path.join(__dirname,'shell.html'))
  })
}
