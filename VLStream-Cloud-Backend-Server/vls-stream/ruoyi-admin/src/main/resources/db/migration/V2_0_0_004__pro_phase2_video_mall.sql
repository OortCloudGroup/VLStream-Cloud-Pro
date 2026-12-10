SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'iot_video_restream_task' AND column_name = 'source_stream_url') = 0,
    'ALTER TABLE iot_video_restream_task ADD COLUMN source_stream_url VARCHAR(512) NULL', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'iot_video_restream_task' AND column_name = 'zlm_proxy_key') = 0,
    'ALTER TABLE iot_video_restream_task ADD COLUMN zlm_proxy_key VARCHAR(128) NULL', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'iot_video_restream_task' AND column_name = 'last_error') = 0,
    'ALTER TABLE iot_video_restream_task ADD COLUMN last_error VARCHAR(512) NULL', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'iot_video_restream_task' AND column_name = 'last_synced_at') = 0,
    'ALTER TABLE iot_video_restream_task ADD COLUMN last_synced_at DATETIME NULL', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'vls_smart_service_binding' AND column_name = 'external_provision_ref') = 0,
    'ALTER TABLE vls_smart_service_binding ADD COLUMN external_provision_ref VARCHAR(128) NULL', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'vls_smart_service_binding' AND column_name = 'provision_detail') = 0,
    'ALTER TABLE vls_smart_service_binding ADD COLUMN provision_detail VARCHAR(512) NULL', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS vls_recording_oss_archive (
    id VARCHAR(36) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    source_id VARCHAR(36) NULL,
    segment_id VARCHAR(64) NULL,
    device_id VARCHAR(64) NULL,
    oss_config_key VARCHAR(64) NULL,
    oss_object_key VARCHAR(512) NULL,
    size_bytes BIGINT NOT NULL DEFAULT 0,
    status VARCHAR(32) NOT NULL,
    error_message VARCHAR(512) NULL,
    archived_at DATETIME NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_rec_arch_tenant (tenant_id, create_time),
    KEY idx_rec_arch_segment (tenant_id, segment_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS vls_mall_policy_config (
    tenant_id VARCHAR(64) PRIMARY KEY,
    enforce_recording_entitlement TINYINT(1) NOT NULL DEFAULT 0,
    enforce_retention_limit TINYINT(1) NOT NULL DEFAULT 0,
    auto_oss_archive TINYINT(1) NOT NULL DEFAULT 0,
    updated_by VARCHAR(64) NULL,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

UPDATE iot_thing_model SET tsl_json=JSON_ARRAY_APPEND(tsl_json,'$.services',JSON_OBJECT('identifier','deploy_smart_service','name','deploy_smart_service','callType','async'))
WHERE product_id='prod-tpl-vls-ai-ipc' AND tenant_id='000000' AND JSON_SEARCH(tsl_json,'one','deploy_smart_service',NULL,'$.services[*].identifier') IS NULL;

UPDATE iot_thing_model SET tsl_json=JSON_ARRAY_APPEND(tsl_json,'$.properties',JSON_OBJECT('identifier','smart_service_sku','name','smart_service_sku','dataType','STRING','accessMode','rw'))
WHERE product_id='prod-tpl-vls-ai-ipc' AND tenant_id='000000' AND JSON_SEARCH(tsl_json,'one','smart_service_sku',NULL,'$.properties[*].identifier') IS NULL;

UPDATE iot_thing_model SET tsl_json=JSON_ARRAY_APPEND(tsl_json,'$.properties',JSON_OBJECT('identifier','smart_service_roi','name','smart_service_roi','dataType','JSON','accessMode','rw'))
WHERE product_id='prod-tpl-vls-ai-ipc' AND tenant_id='000000' AND JSON_SEARCH(tsl_json,'one','smart_service_roi',NULL,'$.properties[*].identifier') IS NULL;
