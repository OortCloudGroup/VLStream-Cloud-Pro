-- Only products carry reusable installation hints. Credentials belong to a single endpoint.
ALTER TABLE iot_product ADD COLUMN category VARCHAR(64) NULL;
ALTER TABLE iot_product ADD COLUMN serial_params VARCHAR(128) NULL;
CREATE INDEX idx_iot_library ON iot_product (is_template, del_flag, tenant_id, category, protocol_type);

ALTER TABLE iot_gateway_endpoint ADD COLUMN snmp_version VARCHAR(4) NULL;
ALTER TABLE iot_gateway_endpoint ADD COLUMN snmp_community TEXT NULL COMMENT 'Encrypted community for SNMP v1/v2c';
