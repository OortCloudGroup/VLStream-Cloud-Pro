-- Pro Universal Main-to-Sub Device Tree, Northbound AppKey Pool, and "Other Devices" Menu (V2_0_0_008)
-- Uses menu_id 930106 (within Pro range 930000-930199) and respects vls_default_member_menu_sync.

CREATE TABLE IF NOT EXISTS iot_northbound_app (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    app_name VARCHAR(128) NOT NULL,
    app_key VARCHAR(64) NOT NULL,
    app_secret_enc VARCHAR(512) NOT NULL,
    webhook_url VARCHAR(512) NULL,
    subscribed_product_ids_json TEXT NULL,
    description VARCHAR(512) NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    last_used_at DATETIME NULL,
    revision INT NOT NULL DEFAULT 1,
    del_flag CHAR(1) NOT NULL DEFAULT '0',
    create_by VARCHAR(64) NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_iot_nb_app_key (app_key),
    KEY idx_iot_nb_app_tenant (tenant_id, del_flag, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- "其他设备" menu directly under Video Aggregation (parent_id = 920000, order_num = 20, right before 设备模型 930100)
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time)
SELECT 930106, '其他设备', 920000, 20, '/other-devices', 'VideoAggregation/OtherDevices', 1, 0, 'C', '0', '0', 'vls:iot:device:list', '其他设备', 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_id = 930106 OR perms = 'vls:iot:device:list');

-- Grant "其他设备" to active tenant-scoped roles that already hold VLStream device or device-model list access
INSERT INTO sys_role_menu (role_id, tenant_id, menu_id)
SELECT DISTINCT r.role_id, r.tenant_id, m.menu_id
FROM sys_role r
JOIN sys_role_menu old_grant ON old_grant.role_id = r.role_id AND old_grant.tenant_id = r.tenant_id
JOIN sys_menu old_page ON old_page.menu_id = old_grant.menu_id AND old_page.perms IN ('vls:menu:vlstream:device', 'vls:iot:product:list')
JOIN sys_menu m ON m.menu_id = 930106
WHERE r.status = '0' AND r.del_flag = '0'
  AND r.tenant_id IS NOT NULL AND TRIM(r.tenant_id) <> ''
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_menu existing
      WHERE existing.role_id = r.role_id AND existing.menu_id = m.menu_id
  );
