-- Batch 2 P1 enhancements: typed non-numeric triggers, route delivery logs, and OpenAPI product subscriptions (V2_0_0_018)

ALTER TABLE iot_rule_trigger ADD COLUMN threshold_value VARCHAR(255) NULL DEFAULT NULL;

ALTER TABLE iot_open_api_app ADD COLUMN subscribed_product_ids_json TEXT NULL;

CREATE TABLE IF NOT EXISTS iot_route_delivery_log (
  id VARCHAR(64) NOT NULL,
  tenant_id VARCHAR(64) NOT NULL,
  product_id VARCHAR(64) NOT NULL,
  route_id VARCHAR(64) NOT NULL,
  route_type VARCHAR(32) NOT NULL,
  device_id VARCHAR(64) NULL DEFAULT NULL,
  event_type VARCHAR(64) NOT NULL DEFAULT 'TELEMETRY',
  target_summary VARCHAR(255) NULL DEFAULT NULL,
  payload_json MEDIUMTEXT NULL,
  status VARCHAR(32) NOT NULL,
  http_status INT NULL DEFAULT NULL,
  error_message VARCHAR(512) NULL DEFAULT NULL,
  delivered_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  INDEX idx_iot_route_log_tp (tenant_id, product_id, delivered_at),
  INDEX idx_iot_route_log_route (tenant_id, route_id, delivered_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='IoT outbound route delivery audit log for retry and diagnostics';
