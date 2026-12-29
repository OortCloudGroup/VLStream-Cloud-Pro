-- Pro sync of Standard V1_2_0_097__llm_review_scope_settings.sql
-- Kept in V2_0_0_021 because Pro already committed and applied V1_2_0_097__camera_gateway_and_scene_schedule.sql.

SET @col_exists = (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'vls_llm_review_scope' AND COLUMN_NAME = 'provider_id'
);
SET @ddl = IF(@col_exists = 0 AND EXISTS(SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'vls_llm_review_scope'),
  'ALTER TABLE `vls_llm_review_scope` ADD COLUMN `provider_id` BIGINT NULL COMMENT ''Explicit provider, null inherits review policy''',
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists = (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'vls_llm_review_scope' AND COLUMN_NAME = 'prompt_template'
);
SET @ddl = IF(@col_exists = 0 AND EXISTS(SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'vls_llm_review_scope'),
  'ALTER TABLE `vls_llm_review_scope` ADD COLUMN `prompt_template` TEXT NULL COMMENT ''Additional observation criteria for this scope''',
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
