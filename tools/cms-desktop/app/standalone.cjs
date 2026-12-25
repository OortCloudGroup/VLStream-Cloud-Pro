'use strict'
// Data normally provisioned by the full platform. Insert only missing built-in rows,
// after Flyway has run and before opening a renderer that may issue parallel reads.
exports.seed = eventSecret => {
  if(!/^[a-f0-9]{32}$/.test(eventSecret)) throw Error('本机事件配置不完整，请恢复 instance.json。')
  const id='818301f0e77f4cd8a117414cbeb32d9e'
  return [
    "START TRANSACTION;",
    "INSERT INTO workorder_app (app_id, application_name, application_id, application_secret, tenant_id, create_by, create_time, update_by, update_time, del_flag, app_flag, app_package)",
    "SELECT '000000-event-management-app','事件管理','"+id+"','"+eventSecret+"','000000','system',NOW(),'system',NOW(),'0','0','vls-ui'",
    "WHERE NOT EXISTS (SELECT 1 FROM workorder_app WHERE app_id='000000-event-management-app' OR (tenant_id='000000' AND application_id='"+id+"'));",
    "INSERT INTO wf_form_app (category_id, application_id, application_name, application_secret, tenant_id, category_name, code, create_by, create_time, update_by, update_time, del_flag, type, app_flag)",
    "SELECT '000000-event-management-form-app','"+id+"','事件管理','"+eventSecret+"','000000','事件管理','event_management','system',NOW(),'system',NOW(),'0','1','0'",
    "WHERE NOT EXISTS (SELECT 1 FROM wf_form_app WHERE category_id='000000-event-management-form-app' OR (tenant_id='000000' AND application_id='"+id+"'));",
    "INSERT INTO vls_llm_provider (id,tenant_id,name,base_url,model_name,api_key_ciphertext,timeout_seconds,enabled,create_time,status,is_deleted)",
    "SELECT UUID_SHORT() & 9223372036854775807,'000000','OortCloud','https://workup.oortcloudsmart.com:2443/bus/apaas-newapi/v1/chat/completions','glm-5.3-Flash','',120,1,NOW(),1,0",
    "WHERE NOT EXISTS (SELECT 1 FROM vls_llm_provider WHERE tenant_id='000000' AND name='OortCloud' AND is_deleted=0);",
    "COMMIT;"
  ].join('\n')
}
exports.mediaConfig = ({secret,http,rtsp,rtmp,rtp,rtc,devicePort}) => [
  '[api]','secret='+secret,'apiDebug=0','snapRoot=./snap','downloadRoot=./www',
  '[general]','listen_ip=127.0.0.1','mediaServerId=zlmediakit-local',
  '[http]','port='+http,'sslport=0','rootPath=./www','dirMenu=0','allow_ip_range=127.0.0.1',
  '[rtsp]','port='+rtsp,'sslport=0','[rtmp]','port='+rtmp,'sslport=0',
  '[rtp_proxy]','port='+rtp,'[srt]','port=0','[onvif]','port=0','[shell]','port=0',
  '[rtc]','port='+rtc,'tcpPort='+rtc,'externIP=127.0.0.1','signalingPort=0','signalingSslPort=0','icePort=0','iceTcpPort=0','enableTurn=0',
  // WVP updates the callback addresses during discovery. Its 10 second heartbeat
  // must match on first contact to avoid a native process self-restart on Windows.
  '[protocol]','hls_save_path=./www','mp4_save_path=./www','[hook]','enable=1','alive_interval=10',
  // ZLM registers its heartbeat timer only when the callback is present at startup.
  'on_server_keepalive=http://127.0.0.1:'+devicePort+'/index/hook/on_server_keepalive',''
].join('\n')
