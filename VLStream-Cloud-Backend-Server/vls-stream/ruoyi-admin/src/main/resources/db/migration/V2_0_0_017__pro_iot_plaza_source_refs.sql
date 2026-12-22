ALTER TABLE iot_product MODIFY COLUMN source_template_id VARCHAR(70) NULL;
ALTER TABLE iot_product ADD COLUMN source_deployment_uid VARCHAR(64) NULL;
ALTER TABLE iot_product ADD COLUMN source_deployment_version VARCHAR(64) NULL;
ALTER TABLE iot_protocol_codec ADD COLUMN source_parser_uid VARCHAR(64) NULL;
ALTER TABLE iot_protocol_codec ADD COLUMN source_parser_version VARCHAR(64) NULL;
