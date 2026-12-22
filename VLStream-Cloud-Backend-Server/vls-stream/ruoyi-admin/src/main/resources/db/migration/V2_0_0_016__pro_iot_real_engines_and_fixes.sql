-- Pro IoT real file upload/validation records table for device model File channel.
CREATE TABLE IF NOT EXISTS `iot_device_file_record` (
  `id` VARCHAR(64) NOT NULL,
  `tenant_id` VARCHAR(64) NOT NULL,
  `product_id` VARCHAR(64) NOT NULL,
  `device_id` VARCHAR(64) NULL DEFAULT NULL,
  `file_name` VARCHAR(255) NOT NULL,
  `content_type` VARCHAR(128) NULL DEFAULT NULL,
  `size_bytes` BIGINT NOT NULL DEFAULT 0,
  `sha256` VARCHAR(64) NOT NULL,
  `storage_backend` VARCHAR(32) NOT NULL DEFAULT 'OSS',
  `object_key` VARCHAR(512) NULL DEFAULT NULL,
  `validate_only` TINYINT(1) NOT NULL DEFAULT 0,
  `status` VARCHAR(32) NOT NULL DEFAULT 'STORED',
  `error_message` VARCHAR(512) NULL DEFAULT NULL,
  `create_by` VARCHAR(64) NULL DEFAULT NULL,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `del_flag` CHAR(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  INDEX `idx_iot_file_tenant_product` (`tenant_id`, `product_id`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='IoT device model file upload and validation records';
