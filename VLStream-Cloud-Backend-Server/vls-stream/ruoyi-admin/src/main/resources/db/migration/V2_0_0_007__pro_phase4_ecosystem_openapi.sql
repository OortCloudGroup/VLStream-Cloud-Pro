CREATE TABLE IF NOT EXISTS iot_scene_linkage (
    id VARCHAR(36) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    name VARCHAR(128) NOT NULL,
    description VARCHAR(512),
    trigger_logic VARCHAR(16) NOT NULL DEFAULT 'AND',
    conditions_json MEDIUMTEXT NOT NULL,
    actions_json MEDIUMTEXT NOT NULL,
    time_window_json VARCHAR(512),
    cooldown_seconds INT NOT NULL DEFAULT 60,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    last_triggered_at DATETIME,
    revision INT NOT NULL DEFAULT 1,
    del_flag CHAR(1) NOT NULL DEFAULT '0',
    create_by VARCHAR(64),
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_scene_tenant (tenant_id, del_flag)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS iot_scene_linkage_log (
    id VARCHAR(36) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    rule_id VARCHAR(36) NOT NULL,
    rule_name VARCHAR(128),
    source_device_id VARCHAR(64),
    trigger_event VARCHAR(128),
    matched_conditions_json TEXT,
    action_results_json MEDIUMTEXT,
    status VARCHAR(32) NOT NULL,
    triggered_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_scene_log_tenant (tenant_id, triggered_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS iot_notification_channel (
    id VARCHAR(36) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    name VARCHAR(128) NOT NULL,
    channel_type VARCHAR(32) NOT NULL,
    endpoint_url VARCHAR(512),
    secret_encrypted VARCHAR(512),
    extra_config_json TEXT,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    last_test_status VARCHAR(32),
    last_test_at DATETIME,
    last_error VARCHAR(512),
    revision INT NOT NULL DEFAULT 1,
    del_flag CHAR(1) NOT NULL DEFAULT '0',
    create_by VARCHAR(64),
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_notify_tenant (tenant_id, del_flag)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS vls_sim_carrier_config (
    id VARCHAR(36) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    provider_name VARCHAR(128) NOT NULL DEFAULT 'HTTP_CARRIER',
    endpoint_template VARCHAR(512) NOT NULL,
    http_method VARCHAR(16) NOT NULL DEFAULT 'GET',
    auth_header_name VARCHAR(64) NOT NULL DEFAULT 'Authorization',
    api_key_encrypted VARCHAR(512),
    extra_headers_json TEXT,
    used_mb_json_path VARCHAR(128) NOT NULL DEFAULT 'data.usedMb',
    quota_mb_json_path VARCHAR(128) NOT NULL DEFAULT 'data.monthlyQuotaMb',
    timeout_ms INT NOT NULL DEFAULT 5000,
    enabled TINYINT(1) NOT NULL DEFAULT 0,
    last_status VARCHAR(32),
    last_error VARCHAR(512),
    last_tested_at DATETIME,
    revision INT NOT NULL DEFAULT 1,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_sim_cfg_tenant (tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS iot_open_api_app (
    id VARCHAR(36) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    app_name VARCHAR(128) NOT NULL,
    app_key VARCHAR(64) NOT NULL,
    app_secret_encrypted VARCHAR(512) NOT NULL,
    scopes_json VARCHAR(1024) NOT NULL,
    ip_allowlist_json VARCHAR(1024),
    rate_limit_qps INT NOT NULL DEFAULT 20,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    description VARCHAR(512),
    last_used_at DATETIME,
    call_count BIGINT NOT NULL DEFAULT 0,
    revision INT NOT NULL DEFAULT 1,
    del_flag CHAR(1) NOT NULL DEFAULT '0',
    create_by VARCHAR(64),
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_open_app_key (app_key),
    KEY idx_open_app_tenant (tenant_id, del_flag)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS iot_open_api_audit_log (
    id VARCHAR(36) PRIMARY KEY,
    tenant_id VARCHAR(64),
    app_id VARCHAR(36),
    app_key VARCHAR(64),
    http_method VARCHAR(16) NOT NULL,
    request_path VARCHAR(255) NOT NULL,
    client_ip VARCHAR(64),
    nonce VARCHAR(128),
    response_status INT NOT NULL,
    latency_ms BIGINT NOT NULL DEFAULT 0,
    error_message VARCHAR(512),
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_open_audit_tenant (tenant_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT 930110, '场景联动', 920000, 22, '/iot-scene-linkage', 'VideoAggregation/IotSceneLinkage', 1, 0, 'C', '0', '0', 'vls:iot:linkage:list', '设备模型', 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id = 930110 OR perms = 'vls:iot:linkage:list');

INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT 930111, '开放平台', 920000, 23, '/iot-open-platform', 'VideoAggregation/IotOpenPlatform', 1, 0, 'C', '0', '0', 'vls:iot:openapi:list', '设备模型', 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id = 930111 OR perms = 'vls:iot:openapi:list');

INSERT INTO sys_role_menu (role_id, tenant_id, menu_id)
SELECT DISTINCT r.role_id, r.tenant_id, m.menu_id
FROM sys_role r
JOIN sys_role_menu old_grant ON old_grant.role_id = r.role_id AND old_grant.tenant_id = r.tenant_id
JOIN sys_menu old_page ON old_page.menu_id = old_grant.menu_id AND old_page.perms IN ('vls:menu:vlstream:device', 'vls:iot:product:list')
JOIN sys_menu m ON m.menu_id IN (930110, 930111) AND m.perms IN ('vls:iot:linkage:list', 'vls:iot:openapi:list')
WHERE r.status = '0' AND r.del_flag = '0'
  AND r.tenant_id IS NOT NULL AND TRIM(r.tenant_id) <> ''
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_menu existing
      WHERE existing.role_id = r.role_id AND existing.menu_id = m.menu_id
  );
