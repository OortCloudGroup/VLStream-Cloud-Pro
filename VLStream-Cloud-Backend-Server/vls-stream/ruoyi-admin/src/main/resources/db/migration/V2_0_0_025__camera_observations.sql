-- Device instance IDs isolate deleted / re-enrolled hardware. Times are UTC epoch milliseconds.
CREATE TABLE IF NOT EXISTS iot_camera_observation (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    camera_id VARCHAR(36) NOT NULL,
    target_id VARCHAR(36) NOT NULL,
    kind VARCHAR(12) NOT NULL,
    rule_id VARCHAR(128) NOT NULL DEFAULT '',
    record_id VARCHAR(128) NOT NULL,
    observation_id VARCHAR(128) NULL,
    sampled_ms BIGINT NOT NULL,
    started_ms BIGINT NULL,
    received_ms BIGINT NOT NULL,
    sound_type VARCHAR(64) NULL,
    alarm_rule VARCHAR(36) NULL,
    fingerprint CHAR(64) NOT NULL,
    data_json TEXT NOT NULL,
    UNIQUE KEY uq_obs_record (tenant_id, camera_id, target_id, kind, rule_id, record_id),
    KEY ix_obs_time (tenant_id, camera_id, target_id, kind, sampled_ms, id),
    KEY ix_obs_link (tenant_id, camera_id, target_id, kind, observation_id),
    KEY ix_obs_alarm (tenant_id, camera_id, target_id, alarm_rule, sound_type, received_ms),
    KEY ix_obs_flow (tenant_id, camera_id, target_id, kind, rule_id, sampled_ms)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE IF NOT EXISTS iot_camera_receipt (
    tenant_id VARCHAR(64) NOT NULL,
    camera_id VARCHAR(36) NOT NULL,
    message_id CHAR(36) NOT NULL,
    request_hash CHAR(64) NOT NULL,
    reply_json TEXT NOT NULL,
    PRIMARY KEY (tenant_id, camera_id, message_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE IF NOT EXISTS iot_camera_audio_settings (
    tenant_id VARCHAR(64) NOT NULL,
    camera_id VARCHAR(36) NOT NULL,
    target_id VARCHAR(36) NOT NULL,
    revision INT NOT NULL,
    settings_json TEXT NOT NULL,
    PRIMARY KEY (tenant_id, camera_id, target_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
