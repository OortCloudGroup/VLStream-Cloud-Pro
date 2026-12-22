-- Pro Product-to-Sub-Model Blueprint Association (V2_0_0_013)

CREATE TABLE IF NOT EXISTS iot_product_sub_model (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    parent_product_id VARCHAR(36) NOT NULL,
    sub_product_id VARCHAR(36) NOT NULL,
    display_alias VARCHAR(128) NULL,
    sort_order INT NOT NULL DEFAULT 0,
    create_by VARCHAR(64) NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_iot_psm_pair (tenant_id, parent_product_id, sub_product_id),
    KEY idx_iot_psm_parent (tenant_id, parent_product_id, sort_order),
    KEY idx_iot_psm_sub (tenant_id, sub_product_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
