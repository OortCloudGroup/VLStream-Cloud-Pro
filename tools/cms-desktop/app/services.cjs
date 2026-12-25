'use strict'
// Private node.exe worker. Data belongs to this Windows profile, never to the program directory.
const fs = require('node:fs')
const path = require('node:path')
const { randomBytes, randomInt, createECDH } = require('node:crypto')
const { spawn } = require('node:child_process')
const { pathToFileURL } = require('node:url')
const net = require('node:net')
const dgram = require('node:dgram')
const os = require('node:os')
const { setTimeout: sleep } = require('node:timers/promises')
const root = path.resolve(__dirname, '../..')
const data = process.cwd()
const at = (...p) => path.join(root,...p)
const read = f => fs.readFileSync(f,'utf8')
const hex = (n=32) => randomBytes(n).toString('hex')
const send = msg => { if(process.connected) process.send(msg) }
let mysql, redis, backend, ui, stopping = false, ready = false, settings, dbPort, cachePort, apiPort
let javaLink, devices, mediaServer
let unfinished
function javaBinary(){
  // HotSpot 8 expands even 8.3 filenames to the original path when loading native ZIP support.
  // Give only the read-only runtime a short, ASCII junction. No data or secrets go under it.
  if(/^[\x20-\x7e]+$/.test(root))return 'jre/bin/java.exe'
  for(const parent of new Set([os.tmpdir(),process.env.ProgramData,process.env.PROGRAMDATA])){
    if(!parent||!/^[\x20-\x7e]+$/.test(parent))continue
    const candidate=path.join(parent,'VLStream-JRE-'+hex(16))
    try{fs.symlinkSync(at('jre'),candidate,'junction')}catch{continue}
    javaLink=candidate
    return path.relative(root,path.join(candidate,'bin/java.exe'))
  }
  throw Error('无法创建本机运行环境。请检查临时目录写入权限。')
}
const live = child => child && child.exitCode === null && child.signalCode === null && child.pid
const children = new Set()
const logs = path.join(data,'logs')
fs.mkdirSync(logs,{recursive:true})
for (const file of ['desktop.log','database.log','cache.log','server.log','devices.log','media.log']) {
  const log=path.join(logs,file)
  if(fs.existsSync(log) && fs.statSync(log).size>8*1024*1024) fs.renameSync(log,log+'.1')
}
function status(percent,label) {
  fs.appendFileSync('logs/desktop.log',new Date().toISOString()+' '+label+'\n')
  send({percent,label})
}
function run(file,args,log,env={},cwd=data,stdin) {
  const fd=fs.openSync(path.join(logs,log+'.log'),'a')
  const child=spawn(path.resolve(root,file),args,{cwd,env:{...process.env,...env},windowsHide:true,stdio:[stdin?'pipe':'ignore',fd,fd]})
  fs.closeSync(fd)
  children.add(child)
  child.done=new Promise(resolve=>{
    child.once('error',()=>resolve(-1))
    child.once('close',code=>{
      children.delete(child)
      resolve(code)
      if(ready && !stopping && [mysql,redis,backend,devices,mediaServer].includes(child)) fail('本机服务意外退出，请检查日志后重新启动。')
    })
  })
  if(stdin) {child.stdin.on('error',()=>{});child.stdin.end(stdin)}
  return child
}
async function wait(child,limit=60000) {
  const result=await Promise.race([child.done,sleep(limit,-2,{ref:false})])
  if(result===-2 && live(child))child.kill()
  return result
}
async function check(child,msg,ms) {
  if(await wait(child,ms)!==0)throw Error(msg)
  if(stopping)throw Error('已取消')
}
async function freePort(preferred=0) {
  return new Promise((resolve,reject)=>{
    const s=net.createServer()
    s.once('error',e=>preferred ? freePort().then(resolve,reject) : reject(e))
    s.listen(preferred,'127.0.0.1',()=>{ const p=s.address().port;s.close(()=>resolve(p)) })
  })
}
async function pairPort(pick) {
  // SIP / RTP / WebRTC use both transports. A free TCP port may already be in use by UDP.
  for(let i=0;i<32;i++){
    // Windows can allocate consecutive ephemeral TCP ports inside one large
    // excluded UDP range. Probe independent candidates on both transports.
    const port=await pick(randomInt(20000,49000))
    const free=await new Promise(resolve=>{
      const s=dgram.createSocket('udp4')
      s.once('error',()=>{s.close();resolve(false)})
      s.bind(port,'127.0.0.1',()=>s.close(()=>resolve(true)))
    })
    if(free)return port
  }
  throw Error('本机没有可用的媒体端口。')
}
async function until(proc,probe,timeout,msg) {
  const end=Date.now()+timeout
  while(!stopping && live(proc) && Date.now()<end){
    try{ if(await probe())return }catch{}
    await sleep(900)
  }
  throw Error(msg)
}
function save(file,contents){
  fs.writeFileSync(file+'.tmp',contents,{encoding:'utf8',mode:0o600})
  fs.renameSync(file+'.tmp',file)
}
const opts=['--no-defaults','--protocol=TCP','-h127.0.0.1','--connect-timeout=3','--default-character-set=utf8mb4']
function dbQuery(sql) {
  return run('mysql/bin/mysql.exe',[...opts,'-ucms','-P'+dbPort,'--binary-mode','cms'],'database',{MYSQL_PWD:settings.db},data,sql)
}
const mysqlArgs=['--no-defaults','--console','--basedir='+at('mysql'),'--mysqlx=OFF','--skip-log-bin','--bind-address=127.0.0.1','--skip-name-resolve','--secure-file-priv=NULL','--innodb-buffer-pool-size=64M','--performance-schema=OFF','--character-set-server=utf8mb4','--collation-server=utf8mb4_general_ci','--max-connections=120']
async function startDb(dir,setup=false) {
  // Own the server directly. MySQL's Windows monitor can truncate non-ASCII paths on respawn.
  mysql=run('mysql/bin/mysqld.exe',[...mysqlArgs,'--no-monitor','--datadir=.','--port='+dbPort,...(setup?['--init-file=bootstrap.sql']:[])],'database',{},path.resolve(dir))
  await until(mysql,async()=>await wait(dbQuery('DO 1;'),5000)===0,100000,'数据库未能启动，请查看 database.log。')
}
async function closeDb(){
  if(!live(mysql))return
  await wait(run('mysql/bin/mysqladmin.exe',['--no-defaults','--protocol=TCP','-h127.0.0.1','--connect-timeout=3','-uroot','-P'+dbPort,'shutdown'],'database',{MYSQL_PWD:settings.root}),15000)
  if(await wait(mysql,16000)!==0&&!stopping)throw Error('无法完成数据库初始化。')
}
async function bootstrap(password){
  if(fs.existsSync('mysql'))throw Error('已有本机数据，无法重新初始化。')
  if(typeof password!=='string'||password.length<5||password.length>20||!password.trim())throw Error('请输入 5 至 20 个字符的管理员密码。')
  const sm=createECDH('SM2')
  settings={db:hex(),root:hex(),cache:hex(),pub:sm.generateKeys('hex','uncompressed'),key:sm.getPrivateKey('hex').padStart(64,'0'),token:hex(),model:hex(),llm:hex(16),event:hex(16),port:await freePort()}
  const {hashSync}=await import(pathToFileURL(at('cms/vendor/bcryptjs-3.0.3.mjs')).href)
  const hash=hashSync(password,12)
  const seed=read(at('cms/db/admin.sql.template')).replace('__CMS_ADMIN_BCRYPT__',()=>hash)
  const tmp='new-'+hex(6)
  fs.mkdirSync(tmp)
  unfinished=tmp
  status(12,'正在创建本机数据库')
  save('bootstrap.sql',[
    "ALTER USER 'root'@'localhost' IDENTIFIED BY '"+settings.root+"';",
    "CREATE USER 'root'@'127.0.0.1' IDENTIFIED BY '"+settings.root+"';",
    "GRANT SHUTDOWN ON *.* TO 'root'@'127.0.0.1';",
    "CREATE DATABASE cms CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;",
    "CREATE USER 'cms'@'127.0.0.1' IDENTIFIED BY '"+settings.db+"';",
    "GRANT ALL ON cms.* TO 'cms'@'127.0.0.1';",""
  ].join('\n'))
  await check(run('mysql/bin/mysqld.exe',[...mysqlArgs,'--datadir=.','--initialize-insecure'],'database',{},path.resolve(tmp)),'创建数据库失败，请检查可用空间及 database.log。',240000)
  fs.renameSync('bootstrap.sql',tmp+'/bootstrap.sql')
  await startDb(tmp,true)
  fs.unlinkSync(tmp+'/bootstrap.sql')
  status(27,'正在建立管理员账户')
  // Linux's baseline includes ACT_EVT_LOG and its identical lowercase copy.
  // Windows MySQL folds both names. Only skip the verified duplicate at initial import.
  const schema=read(at('cms/db/initialize.sql'))
  const events=schema.match(/^CREATE TABLE `act_evt_log`[\s\S]*?;\s*$/gim)
  if(events?.length!==2 || events[0].trim().toLowerCase()!==events[1].trim().toLowerCase())throw Error('初始化表结构与当前版本不匹配。')
  await check(dbQuery(schema.replace(events[1],'')+'\n'+seed),'导入数据库失败，请查看 database.log。',240000)
  await closeDb()
  if(stopping)throw Error('已取消')
  save('instance.json',JSON.stringify(settings))
  fs.renameSync(tmp,'mysql')
  unfinished=undefined
}
function cacheCli(...args) {
  return run('redis/redis-cli.exe',['-h','127.0.0.1','-p',String(cachePort),...args],'cache',{REDISCLI_AUTH:settings.cache},path.resolve('cache'))
}
async function startStorage(localDevices) {
  if(!localDevices || settings.devices) return startDb('mysql')
  // A new schema per attempt. Never import a baseline over a user's video or business data.
  const name='devices_'+hex(6)
  const password=hex()
  const init='mysql/bootstrap.sql'
  save(init,[
    'CREATE DATABASE '+name+' CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;',
    "CREATE USER '"+name+"'@'127.0.0.1' IDENTIFIED BY '"+password+"';",
    "GRANT ALL ON "+name+".* TO '"+name+"'@'127.0.0.1';",""
  ].join('\n'))
  try{await startDb('mysql',true)}finally{fs.rmSync(init,{force:true})}
  status(44,'正在建立本机设备库')
  const schema=read(at('devices/initialize.sql')).replace('__WVP_DISABLED_LOGIN__','!'+hex(24))
  await check(run('mysql/bin/mysql.exe',[...opts,'-u'+name,'-P'+dbPort,'--binary-mode',name],'database',{MYSQL_PWD:password},data,schema),'设备库初始化失败，请查看 database.log。',120000)
  settings.devices={name,password,token:hex(),sip:hex(12),media:hex(),binding:hex()}
  save('instance.json',JSON.stringify(settings))
}
async function startMedia(extra,pick,devicePort) {
  if(extra.VLSTREAM_ZLM_SECRET || (extra.VLSTREAM_ZLM_BASE_URL && !/^http:\/\/127\.0\.0\.1(?::80)?\/?$/.test(extra.VLSTREAM_ZLM_BASE_URL))) return
  status(55,'正在启动本机媒体服务')
  const http=await pick(),secret=settings.devices.media
  fs.mkdirSync('media/www',{recursive:true})
  save('media/media.ini',require('./standalone.cjs').mediaConfig({secret,http,rtsp:await pick(),rtmp:await pick(),rtp:await pairPort(pick),rtc:await pairPort(pick),devicePort}))
  extra.VLSTREAM_ZLM_BASE_URL='http://127.0.0.1:'+http
  extra.VLSTREAM_ZLM_SECRET=secret
  mediaServer=run('media/MediaServer.exe',['-c','media.ini','-t','2','--log-dir','./logs'],'media',{},path.resolve('media'))
  await until(mediaServer,async()=>{
    const r=await fetch(extra.VLSTREAM_ZLM_BASE_URL+'/index/api/getServerConfig',{method:'POST',body:new URLSearchParams({secret}),signal:AbortSignal.timeout(2000)})
    return r.ok && (await r.json()).data?.[0]?.['general.mediaServerId']==='zlmediakit-local'
  },20000,'媒体服务启动失败，请查看 media.log。')
}
function startDevices(java,extra,port,sipPort) {
  const d=settings.devices
  const media=new URL(extra.VLSTREAM_ZLM_BASE_URL||'http://127.0.0.1:80')
  fs.mkdirSync('devices',{recursive:true})
  const cwd=path.resolve('devices')
  devices=run(java,['-Dfile.encoding=UTF-8','-Djava.awt.headless=true','-Duser.timezone=Asia/Shanghai','-Xms64m','-Xmx640m','-XX:ActiveProcessorCount=3','-XX:+UseG1GC','-jar',path.relative(cwd,at('devices/devices.jar'))],'devices',{
    SERVER_ADDRESS:'127.0.0.1',SERVER_PORT:String(port),SSO_TENANT_TYPE:'single',WVP_AUTH_MODE:'local',
    DB_URL:'jdbc:mysql://127.0.0.1:'+dbPort+'/'+d.name+'?useUnicode=true&characterEncoding=utf8&useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&rewriteBatchedStatements=true&allowMultiQueries=true',
    DB_USERNAME:d.name,DB_PASSWORD:d.password,REDIS_HOST:'127.0.0.1',REDIS_PORT:String(cachePort),REDIS_PASSWORD:settings.cache,
    TOKEN_SECRET:d.token,VLSTREAM_VERIFY_TOKEN:'http://127.0.0.1:'+apiPort+'/blade-system/user/info',
    SIP_PORT:String(sipPort),SIP_PASSWORD:d.sip,VLSTREAM_DEVICE_TENANT_BINDING_SECRET:d.binding,
    VLSTREAM_WVP_PUBLIC_URL:extra.WVP_ORIGIN,VLSTREAM_MQTT_ENABLED:String(!!extra.VLSTREAM_MQTT_USERNAME),
    EHOME_ENABLED:'false',EHOME_LINUX_ENABLED:'false',DAHUA_ENABLED:'false',ISUP_IP:'127.0.0.1',
    ZLMEDIAKIT_HOST:media.hostname,ZLMEDIAKIT_HTTP_PORT:media.port||'80',ZLMEDIAKIT_SECRET:extra.VLSTREAM_ZLM_SECRET||d.media,ZLMEDIAKIT_HOOK_HOST:'127.0.0.1',
    ...Object.fromEntries(Object.entries(extra).filter(([k])=>/^VLSTREAM_MQTT_(HOST|PORT|USERNAME|PASSWORD)$/.test(k)))
  },cwd)
}
function backendEnv(extra) {
  return {
    SERVER_PORT:String(apiPort),SERVER_ADDRESS:'127.0.0.1',SPRING_PROFILES_ACTIVE:'prod',
    SSO_TENANT_TYPE:'single',SINGLE_TENANT_ID:'000000',VLSTREAM_COMPUTE_SHAREDPOOL_ENVIRONMENTID:'local',
    ...(!extra.VLS_MODEL_HUB_APP_ID && !extra.VLS_MODEL_HUB_SECRET_KEY ? {VLS_MODEL_HUB_BASE_URL:''}:{}),
    SPRING_DATASOURCE_DYNAMIC_DATASOURCE_MASTER_URL:'jdbc:mysql://127.0.0.1:'+dbPort+'/cms?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai&allowMultiQueries=true&tinyInt1isBit=false&useSSL=false&allowPublicKeyRetrieval=true',
    SPRING_DATASOURCE_DYNAMIC_DATASOURCE_MASTER_USERNAME:'cms',SPRING_DATASOURCE_DYNAMIC_DATASOURCE_MASTER_PASSWORD:settings.db,
    SPRING_REDIS_HOST:'127.0.0.1',SPRING_REDIS_PORT:String(cachePort),SPRING_REDIS_PASSWORD:settings.cache,
    FLYWAY_ENABLED:'true',VLS_DATA_INITIALIZATION_ENABLED:'false',VLS_APAAS_SYNC_ENABLED:'false',
    BLADE_OAUTH2_PUBLIC_KEY:settings.pub,BLADE_OAUTH2_PRIVATE_KEY:settings.key,
    SA_TOKEN_JWT_SECRET_KEY:settings.token,VLSTREAM_LLM_REVIEW_ENCRYPTION_KEY:settings.llm,
    VLS_EVENT_MANAGEMENT_APPLICATION_SECRET:settings.event,VLSTREAM_MODEL_DOWNLOAD_SIGNING_SECRET:settings.model,
    VLSTREAM_COMPUTE_ENCRYPTION_KEY_FILE:path.resolve('data/security/compute-credential.key').replaceAll('\\','/'),
    VLSTREAM_WVP_INTERNAL_BASE_URL:extra.WVP_ORIGIN||'http://127.0.0.1:1',VLSTREAM_WVP_DEVICE_BASE_URL:extra.WVP_ORIGIN||'http://127.0.0.1:1',VLSTREAM_WVP_BASE_URL:extra.WVP_ORIGIN||'http://127.0.0.1:1',
    VLSTREAM_NATIVE_DEVICE_LEGACY_ENABLED:'false',VLSTREAM_DEVICE_MEDIA_ALLOW_UNAUTHENTICATED:'false',
    VLSTREAM_TUNNEL_ENABLED:'false',VLSTREAM_WEBRTC_ENABLED:'false',VLSTREAM_RTSP_RECORDING_ENABLED:'false',
    VLSTREAM_MODEL_PUBLIC_BASE_URL:'http://127.0.0.1:'+settings.port+'/bus/apaas-vls-server',
    ...Object.fromEntries(Object.entries(extra).filter(([k])=>/^(VLSTREAM_(ZLM_(BASE_URL|SECRET)|MQTT_(HOST|PORT|USERNAME|PASSWORD))|VLS_MODEL_HUB_(APP_ID|SECRET_KEY))$/.test(k)))
  }
}
async function start(password){
  const used=new Set()
  async function pick(preferred=0){
    let p=await freePort(preferred)
    while(used.has(p))p=await freePort()
    used.add(p)
    return p
  }
  dbPort=await pick()
  if(!fs.existsSync('mysql'))await bootstrap(password)
  if(!fs.existsSync('instance.json'))throw Error('本机配置缺失，请恢复 instance.json，已有数据已保留。')
  settings=JSON.parse(read('instance.json'))
  if(!settings.key||!settings.root||!settings.cache||!settings.db)throw Error('本机配置不完整，请恢复 instance.json。')
  const integrations='integrations.json'
  if(!fs.existsSync(integrations))save(integrations,JSON.stringify({WVP_ORIGIN:'',CAMERA_RTC_ORIGIN:'',CMS_PLATFORM_APP_ID:'',CMS_PLATFORM_SECRET_KEY:'',VLSTREAM_ZLM_BASE_URL:'http://127.0.0.1:80',VLSTREAM_ZLM_SECRET:'',VLSTREAM_MQTT_HOST:'127.0.0.1',VLSTREAM_MQTT_PORT:'1883',VLSTREAM_MQTT_USERNAME:'',VLSTREAM_MQTT_PASSWORD:'',VLS_MODEL_HUB_APP_ID:'',VLS_MODEL_HUB_SECRET_KEY:''},null,2))
  const extra=JSON.parse(read(integrations))
  status(38,'正在连接本机数据库')
  const localDevices=!extra.WVP_ORIGIN
  await startStorage(localDevices)
  if(stopping)return
  cachePort=await pick()
  apiPort=await pick()
  status(49,'正在启动缓存')
  fs.mkdirSync('cache',{recursive:true})
  save('cache/redis.conf',['bind 127.0.0.1','port '+cachePort,'protected-mode yes','requirepass '+settings.cache,'save ""','appendonly yes','appendfsync everysec','dir ./',''].join('\n'))
  redis=run('redis/redis-server.exe',['redis.conf'],'cache',{},path.resolve('cache'))
  await until(redis,async()=>await wait(cacheCli('ping'),5000)===0,35000,'缓存启动失败，请查看 cache.log。')
  const devicePort=localDevices?await pick():null
  if(localDevices)await startMedia(extra,pick,devicePort)
  status(61,'正在加载业务和设备服务')
  const java=javaBinary()
  if(localDevices){
    extra.WVP_ORIGIN='http://127.0.0.1:'+devicePort
    startDevices(java,extra,devicePort,await pairPort(pick))
  }
  backend=run(java,['-Dfile.encoding=UTF-8','-Djava.awt.headless=true','-Dvlstream.cms.desktop=true','-Duser.timezone=Asia/Shanghai','-Xms96m','-Xmx1024m','-XX:ActiveProcessorCount=4','-XX:+UseG1GC','-jar',path.relative(data,at('cms/backend/vls-stream.jar'))],'server',backendEnv(extra))
  let migrated=false
  await until(backend,async()=>{
    if(!migrated && fs.existsSync('logs/server.log')){
      const fd=fs.openSync('logs/server.log','r')
      const buf=Buffer.alloc(8192)
      try{fs.readSync(fd,buf,0,8192,Math.max(0,fs.fstatSync(fd).size-8192))}finally{fs.closeSync(fd)}
      if(/Migrating schema|Successfully applied|up to date/.test(buf.toString())){status(77,'正在检查业务数据');migrated=true}
    }
    const r=await fetch('http://127.0.0.1:'+apiPort+'/sso/v1/mode',{signal:AbortSignal.timeout(3000)})
    return r.ok&&(await r.json()).data?.tenantType==='single'
  },900000,'业务服务启动失败，请检查可用内存和 server.log。')
  await check(dbQuery(require('./standalone.cjs').seed(settings.event)),'本机业务数据初始化失败，请查看 database.log。')
  if(localDevices){
    status(88,'正在检查设备服务')
    await until(devices,async()=>{
      const r=await fetch(extra.WVP_ORIGIN+'/',{signal:AbortSignal.timeout(3000)})
      return r.ok&&(await r.text()).includes('后台管理框架')
    },180000,'设备服务启动失败，请查看 devices.log。')
  }
  if(mediaServer && !live(mediaServer))throw Error('媒体服务意外退出，请查看 media.log。')
  status(96,'正在打开 AI 首页')
  const key=hex()
  ui=await require('./gateway.cjs')({at,apiPort,extra,key,pub:settings.pub,port:settings.port})
  ready=true
  send({ready:true,port:ui.address().port,key})
}
async function stop(){
  if(stopping)return
  stopping=true
  if(ui)ui.close()
  for(const svc of [devices,mediaServer,backend])if(live(svc)){svc.kill();await wait(svc,6000)}
  if(javaLink){try{fs.unlinkSync(javaLink)}catch{}}
  if(live(redis))await wait(cacheCli('shutdown','nosave'),5000)
  if(live(mysql))await closeDb().catch(()=>{})
  const active=[...children]
  for(const c of active)if(live(c))c.kill()
  await Promise.all(active.map(c=>wait(c,3000)))
  // Only this process's newly created, uncommitted database is disposable.
  if(unfinished && /^new-[a-f0-9]{12}$/.test(unfinished)){
    try{
      if(fs.lstatSync(unfinished).isDirectory())fs.rmSync(unfinished,{recursive:true,maxRetries:3})
      if(fs.existsSync('bootstrap.sql'))fs.unlinkSync('bootstrap.sql')
    }catch{}
  }
  process.exit(0)
}
function fail(message){
  if(stopping)return
  send({error:message})
  stop()
}
process.once('message',({password})=>start(password).catch(e=>{
  fs.appendFileSync('logs/desktop.log',new Date().toISOString()+' '+(e.code||e.name)+'\n')
  fail(/^[\u4e00-\u9fff]/.test(e.message)?e.message:'启动失败，请检查本机配置、磁盘空间和运行日志。')
}))
process.once('disconnect',stop)
