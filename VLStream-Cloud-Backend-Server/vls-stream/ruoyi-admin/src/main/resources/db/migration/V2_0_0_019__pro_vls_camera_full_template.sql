-- Upgrade official VLStream AI camera template (VLS-AI-IPC) to align with VLS-Protocol v1.14
-- and attach the companion bidirectional Lua codec (parser-vls-camera-v22-lua).
-- Note: pure UPDATE + INSERT IGNORE keeps MySQL 8, H2 MySQL mode, and SQLite extraction compatible.

UPDATE iot_product
SET category = '视频监控',
    vendor = 'OortCloud / VLStream',
    trait_codes_json = '["basic_hardware","video_stream","ptz_control","recording","edge_ai","ota"]',
    icon_url = 'video-camera',
    description = '内置官方 VLStream AI 摄像机全能力模板（对齐 VLS-Protocol v1.14）：内置 27 项硬件/码流/位置/AI/Smart/OTA 运行属性、4 类核心事件、6 项 V2.2 板端原生控制服务及配套双向 Lua 编解码器。',
    detail_html = '<p>面向 VLStream 自研 AI 摄像机，开箱兼容 VLS-Protocol v2.2/v1.14 原生双向总线（vlstream/v2.2/dev/{deviceId}/bus），自动桥接心跳遥测、服务状态、WGS84 坐标、安全码流统计、Smart 规则摘要、OTA 升级进度与板端控制指令回执；配套 Lua 编解码器可用于报文试跑与扩展接入。</p>',
    update_time = NOW()
WHERE id = 'prod-tpl-vls-ai-ipc'
  AND tenant_id = '000000'
  AND is_template = 1;

UPDATE iot_thing_model
SET tsl_json = '{"properties":[{"identifier":"online","name":"在线状态","dataType":"BOOL","accessMode":"r","specs":{}},{"identifier":"firmware_version","name":"固件版本","dataType":"STRING","accessMode":"r","specs":{"maxLength":64}},{"identifier":"device_serial","name":"硬件序列号","dataType":"STRING","accessMode":"r","specs":{"maxLength":64}},{"identifier":"ip_addr","name":"局域网IP","dataType":"STRING","accessMode":"r","specs":{"maxLength":64}},{"identifier":"mac_addr","name":"MAC地址","dataType":"STRING","accessMode":"r","specs":{"maxLength":32}},{"identifier":"cpu_usage","name":"CPU使用率","dataType":"DOUBLE","accessMode":"r","specs":{"min":0,"max":100,"unit":"%"}},{"identifier":"mem_usage","name":"内存使用率","dataType":"DOUBLE","accessMode":"r","specs":{"min":0,"max":100,"unit":"%"}},{"identifier":"disk_used","name":"磁盘使用率","dataType":"DOUBLE","accessMode":"r","specs":{"min":0,"max":100,"unit":"%"}},{"identifier":"disk_total_mb","name":"磁盘总容量","dataType":"DOUBLE","accessMode":"r","specs":{"min":0,"unit":"MB"}},{"identifier":"device_temp","name":"设备温度","dataType":"DOUBLE","accessMode":"r","specs":{"min":-40,"max":125,"unit":"℃"}},{"identifier":"net_up_mbps","name":"上行带宽","dataType":"DOUBLE","accessMode":"r","specs":{"min":0,"unit":"Mbps"}},{"identifier":"net_down_mbps","name":"下行带宽","dataType":"DOUBLE","accessMode":"r","specs":{"min":0,"unit":"Mbps"}},{"identifier":"stream_online","name":"视频流在线","dataType":"BOOL","accessMode":"r","specs":{}},{"identifier":"stream_count","name":"可用码流数","dataType":"INT","accessMode":"r","specs":{"min":0,"max":64}},{"identifier":"gb28181_enabled","name":"GB28181服务状态","dataType":"BOOL","accessMode":"r","specs":{}},{"identifier":"ai_enabled","name":"端侧AI服务状态","dataType":"BOOL","accessMode":"r","specs":{}},{"identifier":"inference_fps","name":"推理帧率","dataType":"DOUBLE","accessMode":"r","specs":{"min":0,"max":120,"unit":"fps"}},{"identifier":"longitude","name":"经度(WGS84)","dataType":"DOUBLE","accessMode":"r","specs":{"min":-180,"max":180,"unit":"°"}},{"identifier":"latitude","name":"纬度(WGS84)","dataType":"DOUBLE","accessMode":"r","specs":{"min":-90,"max":90,"unit":"°"}},{"identifier":"heartbeat_index","name":"心跳序号","dataType":"INT","accessMode":"r","specs":{"min":0}},{"identifier":"capabilities","name":"设备能力清单","dataType":"JSON","accessMode":"r","specs":{}},{"identifier":"deployed_models","name":"已部署推理模型","dataType":"JSON","accessMode":"r","specs":{}},{"identifier":"smart_rules_running","name":"运行中Smart规则数","dataType":"INT","accessMode":"r","specs":{"min":0,"max":128}},{"identifier":"smart_rules_revision","name":"Smart规则快照版本","dataType":"STRING","accessMode":"r","specs":{"maxLength":64}},{"identifier":"record_status","name":"录像状态","dataType":"STRING","accessMode":"r","specs":{"enumMap":{"IDLE":"未录制","RECORDING":"正在录制","STOPPING":"停止中"}}},{"identifier":"ota_status","name":"OTA升级状态","dataType":"STRING","accessMode":"r","specs":{"enumMap":{"IDLE":"空闲","DOWNLOADING":"下载中","FLASHING":"烧录中","SUCCESS":"升级成功","FAILED":"升级失败"}}},{"identifier":"ota_progress","name":"OTA升级进度","dataType":"INT","accessMode":"r","specs":{"min":0,"max":100,"unit":"%"}}],"events":[{"identifier":"ai_detection_alert","name":"AI结构化检测告警","level":"alert","outputParams":[{"identifier":"targetType","name":"目标类型","dataType":"STRING"},{"identifier":"label","name":"目标类别","dataType":"STRING"},{"identifier":"confidence","name":"置信度","dataType":"DOUBLE"},{"identifier":"plateNo","name":"车牌号","dataType":"STRING"},{"identifier":"imageUrl","name":"抓拍图地址","dataType":"STRING"}]},{"identifier":"face_recognition_event","name":"人脸识别与抓拍事件","level":"info","outputParams":[{"identifier":"personId","name":"人员ID","dataType":"STRING"},{"identifier":"personName","name":"人员姓名","dataType":"STRING"},{"identifier":"score","name":"相似度","dataType":"DOUBLE"},{"identifier":"stranger","name":"是否陌生人","dataType":"BOOL"},{"identifier":"imageUrl","name":"抓拍图地址","dataType":"STRING"}]},{"identifier":"smart_rules_reported","name":"Smart规则快照同步","level":"info","outputParams":[{"identifier":"revision","name":"快照版本","dataType":"STRING"},{"identifier":"configRevision","name":"配置修订号","dataType":"INT"},{"identifier":"modelCount","name":"规则类型数","dataType":"INT"},{"identifier":"runningCount","name":"运行中规则数","dataType":"INT"}]},{"identifier":"ota_status_changed","name":"OTA固件升级状态变更","level":"info","outputParams":[{"identifier":"status","name":"升级状态","dataType":"STRING"},{"identifier":"progress","name":"升级进度","dataType":"INT"},{"identifier":"version","name":"目标版本","dataType":"STRING"},{"identifier":"message","name":"状态说明","dataType":"STRING"}]}],"services":[{"identifier":"reboot","name":"设备重启","callType":"async","inputParams":[],"outputParams":[]},{"identifier":"snapshot","name":"即时抓拍","callType":"sync","inputParams":[{"identifier":"snapChannel","name":"抓拍通道号","dataType":"INT"}],"outputParams":[]},{"identifier":"time_sync","name":"设备校时","callType":"sync","inputParams":[{"identifier":"time","name":"校时时间(yyyy-MM-dd HH:mm:ss)","dataType":"STRING"}],"outputParams":[]},{"identifier":"record_start","name":"开始本地录像","callType":"sync","inputParams":[],"outputParams":[]},{"identifier":"record_stop","name":"停止本地录像","callType":"sync","inputParams":[],"outputParams":[]},{"identifier":"query_models","name":"查询端侧模型清单","callType":"sync","inputParams":[],"outputParams":[]}],"viewConfig":{"defaultViewKeys":["detail","telemetry","shadow","control","av"],"detail":{"baseFields":["deviceName","deviceId","online","lastHeartbeatTime","capabilities","location"],"properties":["firmware_version","ip_addr","cpu_usage","mem_usage","disk_used","device_temp","stream_online","stream_count","ai_enabled","smart_rules_running","record_status","ota_status"]}}}',
    update_time = NOW()
WHERE id = 'tm-tpl-vls-ai-ipc-v1'
  AND tenant_id = '000000'
  AND product_id = 'prod-tpl-vls-ai-ipc';

INSERT IGNORE INTO iot_protocol_codec (
    id, tenant_id, product_id, name, codec_type, direction,
    source_parser_uid, source_parser_version,
    script_content, mapping_json, enabled, revision, del_flag, create_by, create_time, update_time
) VALUES (
    'codec-tpl-vls-camera-v22-lua',
    '000000',
    'prod-tpl-vls-ai-ipc',
    'VLStream 摄像机 V2.2 协议编解码器',
    'SANDBOX_SCRIPT',
    'BOTH',
    'parser-vls-camera-v22-lua',
    '1.0.0',
    'function decode(hex, text, bytes)
  local env = json.decode(text)
  if type(env) ~= ''table'' then return {} end
  if type(env.payload) == ''table'' then
    local p = env.payload
    if env.subBizType == ''modelReport'' and p.contentType == ''smartRules'' then
      local running = 0
      if type(p.models) == ''table'' then
        for i = 1, #p.models do
          local m = p.models[i]
          if type(m) == ''table'' and m.runningCount ~= nil then
            running = running + tonumber(m.runningCount)
          end
        end
      end
      local out = { smart_rules_running = running }
      if p.revision ~= nil then out.smart_rules_revision = tostring(p.revision) end
      return out
    end
    local out = {}
    if p.online ~= nil then out.online = (p.online == true) end
    if p.version ~= nil then out.firmware_version = tostring(p.version) end
    if out.firmware_version == nil and p.firmwareVersion ~= nil then out.firmware_version = tostring(p.firmwareVersion) end
    if p.deviceSerial ~= nil then out.device_serial = tostring(p.deviceSerial) end
    if p.ipAddr ~= nil then out.ip_addr = tostring(p.ipAddr) end
    if p.mac ~= nil then out.mac_addr = tostring(p.mac) end
    if p.heartbeatIndex ~= nil then out.heartbeat_index = tonumber(p.heartbeatIndex) end
    if p.cpuUsage ~= nil then out.cpu_usage = tonumber(p.cpuUsage) end
    if p.memUsage ~= nil then out.mem_usage = tonumber(p.memUsage) end
    if p.inferenceFps ~= nil then out.inference_fps = tonumber(p.inferenceFps) end
    if type(p.telemetry) == ''table'' then
      local t = p.telemetry
      if t.cpu ~= nil then out.cpu_usage = tonumber(t.cpu) end
      if t.mem ~= nil then out.mem_usage = tonumber(t.mem) end
      if t.diskUsed ~= nil then out.disk_used = tonumber(t.diskUsed) end
      if t.diskTotalMB ~= nil then out.disk_total_mb = tonumber(t.diskTotalMB) end
      if t.temp ~= nil then out.device_temp = tonumber(t.temp) end
      if t.netUpMbps ~= nil then out.net_up_mbps = tonumber(t.netUpMbps) end
      if t.netDownMbps ~= nil then out.net_down_mbps = tonumber(t.netDownMbps) end
      if t.inferenceFps ~= nil then out.inference_fps = tonumber(t.inferenceFps) end
    end
    if type(p.serviceStatus) == ''table'' then
      local s = p.serviceStatus
      if s.rtsp ~= nil then out.stream_online = (s.rtsp == true) end
      if s.gb28181 ~= nil then out.gb28181_enabled = (s.gb28181 == true) end
      if s.aiInfer ~= nil then out.ai_enabled = (s.aiInfer == true) end
    end
    if type(p.streams) == ''table'' then
      local cnt = 0
      for i = 1, #p.streams do
        local st = p.streams[i]
        if type(st) == ''table'' and st.available ~= false then cnt = cnt + 1 end
      end
      out.stream_count = cnt
      if out.stream_online == nil then out.stream_online = (cnt > 0) end
    end
    if type(p.location) == ''table'' and p.location.longitude ~= nil and p.location.latitude ~= nil then
      out.longitude = tonumber(p.location.longitude)
      out.latitude = tonumber(p.location.latitude)
    end
    if type(p.capabilities) == ''table'' then out.capabilities = p.capabilities end
    if type(p.models) == ''table'' then out.deployed_models = p.models end
    return out
  end
  return env
end

function encode(command)
  if type(command) ~= ''table'' then return { text = ''{}'' } end
  local svc = tostring(command.serviceIdentifier or '''')
  local params = type(command.params) == ''table'' and command.params or {}
  local mainBiz = ''device''
  local subBiz = ''ctrl''
  local body = {}
  if svc == ''reboot'' then
    body = { ctrlAction = ''reboot'', param = {} }
  elseif svc == ''record_start'' then
    body = { ctrlAction = ''recordStart'', param = {} }
  elseif svc == ''record_stop'' then
    body = { ctrlAction = ''recordStop'', param = {} }
  elseif svc == ''snapshot'' then
    subBiz = ''snapshot''
    local ch = tonumber(params.snapChannel or 1) or 1
    body = { ctrlAction = ''SnapShot'', type = ''Directly'', snapChannel = ch }
  elseif svc == ''time_sync'' then
    subBiz = ''time''
    body = { time = tostring(params.time or '''') }
  elseif svc == ''query_models'' then
    mainBiz = ''aiBiz''
    subBiz = ''modelQuery''
    body = {}
  else
    body = { serviceIdentifier = svc, params = params }
  end
  return { text = json.encode({ protocolVersion = ''2.2'', msgDir = ''platform2dev'', mainBizType = mainBiz, subBizType = subBiz, payload = body }) }
end',
    '{}',
    1,
    1,
    '0',
    'system',
    NOW(),
    NOW()
);
