-- VLStream-Cloud: AI 视频抽帧/数据集一键微调会话 + 双模自动标注与自动归档扩展

CREATE TABLE IF NOT EXISTS `vls_finetune_session` (
  `id` BIGINT NOT NULL COMMENT '主键ID',
  `tenant_id` VARCHAR(64) NOT NULL DEFAULT '000000' COMMENT '租户ID',
  `actor_id` BIGINT DEFAULT NULL COMMENT '发起人ID',
  `session_name` VARCHAR(128) NOT NULL COMMENT '微调会话名称',
  `source_type` VARCHAR(24) NOT NULL COMMENT '样本来源: LIVE / RECORDING / DATASET',
  `protocol` VARCHAR(32) DEFAULT NULL COMMENT '摄像头协议',
  `device_row_id` VARCHAR(64) DEFAULT NULL COMMENT '设备行ID',
  `channel_id` VARCHAR(64) DEFAULT NULL COMMENT '通道ID',
  `stream_url` VARCHAR(512) DEFAULT NULL COMMENT '采集流地址(内部引用)',
  `recording_start` DATETIME DEFAULT NULL COMMENT '录像开始时间',
  `recording_end` DATETIME DEFAULT NULL COMMENT '录像结束时间',
  `source_dataset_id` BIGINT DEFAULT NULL COMMENT '工作数据集ID',
  `merge_base_dataset_id` BIGINT DEFAULT NULL COMMENT '可选合并基座数据集ID',
  `algorithm_id` BIGINT NOT NULL COMMENT '目标算法ID',
  `base_model_id` BIGINT DEFAULT NULL COMMENT '基座模型版本ID',
  `target_version` VARCHAR(64) NOT NULL COMMENT '自动递增目标版本号',
  `node_id` BIGINT DEFAULT NULL COMMENT '训练GPU节点ID',
  `epochs` INT NOT NULL DEFAULT 30 COMMENT '微调轮数',
  `batch_size` INT NOT NULL DEFAULT 16 COMMENT '批大小',
  `img_size` INT NOT NULL DEFAULT 640 COMMENT '输入尺寸',
  `frame_count` INT NOT NULL DEFAULT 20 COMMENT '计划采集帧数',
  `interval_sec` DOUBLE NOT NULL DEFAULT 2.0 COMMENT '抽帧间隔秒数',
  `auto_label_mode` VARCHAR(24) NOT NULL DEFAULT 'LOCAL_VLM' COMMENT '自动标注引擎: LOCAL_VLM / LOCAL_ONNX / CLOUD_LLM / NONE',
  `accept_threshold` DECIMAL(5, 4) NOT NULL DEFAULT 0.7500 COMMENT '自动确认置信阈值',
  `status` VARCHAR(32) NOT NULL DEFAULT 'CREATED' COMMENT '状态: CREATED / CAPTURING / LABELING / READY_FOR_REVIEW / TRAINING / COMPLETED / FAILED',
  `progress` INT NOT NULL DEFAULT 0 COMMENT '进度百分比 0-100',
  `captured_count` INT NOT NULL DEFAULT 0 COMMENT '已采集帧数',
  `labeled_count` INT NOT NULL DEFAULT 0 COMMENT '已预标注帧数',
  `training_id` BIGINT DEFAULT NULL COMMENT '关联训练任务ID',
  `published_model_id` BIGINT DEFAULT NULL COMMENT '微调产出模型ID',
  `logs_json` LONGTEXT COMMENT '执行日志JSON数组',
  `error_message` VARCHAR(1000) DEFAULT NULL COMMENT '失败原因',
  `is_deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_finetune_tenant_status` (`tenant_id`, `is_deleted`, `status`),
  KEY `idx_finetune_algo` (`tenant_id`, `algorithm_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='视频流与数据集一键微调会话';

-- 幂等扩展字段（沿用仓库 PREPARE/EXECUTE 约定，避免 DELIMITER 存储过程在不同 Flyway 版本解析差异）
SET @col_exists = (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'vls_smart_annotation_task' AND COLUMN_NAME = 'auto_label_engine'
);
SET @ddl = IF(@col_exists = 0 AND EXISTS(SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'vls_smart_annotation_task'),
  'ALTER TABLE `vls_smart_annotation_task` ADD COLUMN `auto_label_engine` VARCHAR(32) DEFAULT NULL COMMENT ''自动标注引擎: compute/llm/local_vlm/local_onnx''',
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists = (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'vls_smart_annotation_task' AND COLUMN_NAME = 'accept_threshold'
);
SET @ddl = IF(@col_exists = 0 AND EXISTS(SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'vls_smart_annotation_task'),
  'ALTER TABLE `vls_smart_annotation_task` ADD COLUMN `accept_threshold` DECIMAL(5,4) DEFAULT 0.7500 COMMENT ''自动确认阈值''',
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists = (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'vls_smart_annotation_task' AND COLUMN_NAME = 'review_threshold'
);
SET @ddl = IF(@col_exists = 0 AND EXISTS(SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'vls_smart_annotation_task'),
  'ALTER TABLE `vls_smart_annotation_task` ADD COLUMN `review_threshold` DECIMAL(5,4) DEFAULT 0.2500 COMMENT ''人工复核下限阈值''',
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists = (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'vls_algorithm_model' AND COLUMN_NAME = 'auto_convert_formats'
);
SET @ddl = IF(@col_exists = 0 AND EXISTS(SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'vls_algorithm_model'),
  'ALTER TABLE `vls_algorithm_model` ADD COLUMN `auto_convert_formats` VARCHAR(64) DEFAULT ''onnx,om'' COMMENT ''自动转换目标格式''',
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists = (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'vls_algorithm_model' AND COLUMN_NAME = 'auto_archived'
);
SET @ddl = IF(@col_exists = 0 AND EXISTS(SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'vls_algorithm_model'),
  'ALTER TABLE `vls_algorithm_model` ADD COLUMN `auto_archived` TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''是否自动归档入库''',
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
