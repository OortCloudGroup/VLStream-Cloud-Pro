CREATE TABLE IF NOT EXISTS iot_bim_layout (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    template_id VARCHAR(64) NOT NULL,
    style_preset VARCHAR(32) NOT NULL DEFAULT 'day',
    pins_json LONGTEXT NULL,
    revision INT NOT NULL DEFAULT 1,
    create_by VARCHAR(64) NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_by VARCHAR(64) NULL,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_iot_bim_layout_tenant_tpl (tenant_id, template_id),
    KEY idx_iot_bim_layout_tenant (tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
