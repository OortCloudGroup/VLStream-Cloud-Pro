-- Pro sync of Standard V1_2_0_098__cloud_device_visual_review.sql
-- Kept in V2_0_0_022 because Pro already committed and applied V1_2_0_098__ai_finetune_and_autolabel_loop.sql.
-- NULL keeps existing camera/algorithm bindings on the original YOLO-only path.

SET @col_exists = (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'vls_cloud_device_binding' AND COLUMN_NAME = 'review_provider_id'
);
SET @ddl = IF(@col_exists = 0 AND EXISTS(SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'vls_cloud_device_binding'),
  'ALTER TABLE `vls_cloud_device_binding` ADD COLUMN `review_provider_id` BIGINT NULL COMMENT ''Explicit second-stage provider for this binding''',
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists = (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'vls_cloud_device_binding' AND COLUMN_NAME = 'review_prompt'
);
SET @ddl = IF(@col_exists = 0 AND EXISTS(SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'vls_cloud_device_binding'),
  'ALTER TABLE `vls_cloud_device_binding` ADD COLUMN `review_prompt` TEXT NULL COMMENT ''Additional criteria for this camera and algorithm''',
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists = (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'vls_cloud_device_event' AND COLUMN_NAME = 'review_task_id'
);
SET @ddl = IF(@col_exists = 0 AND EXISTS(SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'vls_cloud_device_event'),
  'ALTER TABLE `vls_cloud_device_event` ADD COLUMN `review_task_id` BIGINT NULL COMMENT ''Original second-stage task, retained after publication''',
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists = (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'vls_cloud_device_event' AND COLUMN_NAME = 'review_pending'
);
SET @ddl = IF(@col_exists = 0 AND EXISTS(SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'vls_cloud_device_event'),
  'ALTER TABLE `vls_cloud_device_event` ADD COLUMN `review_pending` TINYINT NOT NULL DEFAULT 0 COMMENT ''Formal event withheld until confirmation''',
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
